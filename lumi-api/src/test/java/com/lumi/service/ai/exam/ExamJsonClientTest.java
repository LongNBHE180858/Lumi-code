package com.lumi.service.ai.exam;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.lumi.service.ai.AiChatException;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiCommonProperties;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

class ExamJsonClientTest {

    private static final Instant START = Instant.parse("2026-11-29T10:00:00Z");
    private static final String VALID = """
    {"solutions":[{"number":1,"reason":"Tính $\\\\frac{6}{2}=3$","grounded":true,"answerIndex":2,"exactlyOneCorrect":true}]}
    """;
    private final ChatModel model = mock(ChatModel.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(START);
    private ExamJsonClient client;

    @BeforeEach
    void setUp() {
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("test-model").build());
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenAnswer(call -> now.get());
        client = new ExamJsonClient(ChatClient.builder(model).build(), clock);
    }

    @Test
    void malformedJsonRetriesOnceAndKeepsLatexAndProviderSchema() {
        List<Prompt> calls = new ArrayList<>();
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            calls.add(call.getArgument(0));
            now.set(now.get().plusSeconds(10));
            return response(calls.size() == 1 ? "{\"solutions\":[{\"number\":1,}]}" : VALID);
        });

        var result = request();

        assertThat(result.solutions().getFirst().reason()).contains("\\frac{6}{2}");
        assertThat(calls).hasSize(2);
        OpenAiChatOptions first = (OpenAiChatOptions) calls.getFirst().getOptions();
        OpenAiChatOptions second = (OpenAiChatOptions) calls.getLast().getOptions();
        assertThat(first.getOutputSchema()).contains("solutions", "answerIndex", "exactlyOneCorrect");
        assertThat(first.getMaxRetries()).isZero();
        assertThat(first.getTimeout()).isEqualTo(Duration.ofSeconds(60));
        assertThat(second.getTimeout()).isEqualTo(Duration.ofSeconds(50));
        assertThat(calls.getLast().getSystemMessage().getText()).contains("Phản hồi trước");
    }

    @Test
    void repeatedMalformedJsonFailsAfterExactlyTwoCalls() {
        when(model.call(any(Prompt.class))).thenReturn(response("{bad}"));
        assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, failure -> {
            assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
            assertThat(failure.getReason()).contains("sai định dạng");
        });
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void missingPrimitiveFieldCannotSilentlyBecomeFalse() {
        when(model.call(any(Prompt.class))).thenReturn(
            response("{\"solutions\":[{\"number\":1,\"reason\":\"ok\",\"answerIndex\":2}]}"),
            response(VALID)
        );
        assertThat(request().solutions().getFirst().exactlyOneCorrect()).isTrue();
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void nullCollectionAndTrailingGarbageAreRetried() {
        when(model.call(any(Prompt.class))).thenReturn(response("{\"solutions\":null}"), response(VALID + " garbage"));
        assertThatThrownBy(this::request).isInstanceOf(AiChatException.class);
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void onlyWholeCodeFenceIsRemoved() {
        when(model.call(any(Prompt.class))).thenReturn(response("```json\n" + VALID + "```"));
        assertThat(request().solutions()).hasSize(1);
        verify(model).call(any(Prompt.class));
    }

    @Test
    void providerErrorsAreNeverRetriedOrExposed() {
        for (int status : List.of(401, 403, 429, 500)) {
            reset(model);
            when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("test-model").build());
            var failure = mock(com.openai.errors.OpenAIServiceException.class);
            when(failure.statusCode()).thenReturn(status);
            when(model.call(any(Prompt.class))).thenThrow(failure);
            assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error -> {
                assertThat(error.getStatusCode()).isEqualTo(status == 429 ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY);
                assertThat(error.getReason()).doesNotContain("sai định dạng");
            });
            verify(model).call(any(Prompt.class));
        }
    }

    @Test
    void transportTimeoutIsNotRetried() {
        when(model.call(any(Prompt.class))).thenThrow(new RuntimeException(new SocketTimeoutException("private details")));
        assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error -> {
            assertThat(error.getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
            assertThat(error.getReason()).doesNotContain("private details");
        });
        verify(model).call(any(Prompt.class));
    }

    @Test
    void exhaustedBudgetPreventsInitialCallAndRetry() {
        now.set(START.plusSeconds(60));
        assertThatThrownBy(this::request).isInstanceOf(AiChatException.class);
        verifyNoInteractions(model);
        now.set(START);
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            now.set(START.plusSeconds(60));
            return response("{bad}");
        });
        assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error ->
            assertThat(error.getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT)
        );
        verify(model).call(any(Prompt.class));
    }

    @Test
    void generatorUsesTheSameRecoveryPath() {
        when(model.call(any(Prompt.class))).thenReturn(response("{bad}"), response("{\"supported\":false,\"questions\":[]}"));
        Source source = new Source(1L, "Toán", "v1", List.of(), List.of(new Segment(1, "trang 1", 1, 1L, "nguồn")));
        var batch = new ExamQuestionGenerator(client).generate(source, Map.of(1, 1), List.of(), START.plusSeconds(60));
        assertThat(batch.supported()).isFalse();
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void schemaMakesTheModelReasonBeforeChoosingTheAnswer() {
        String solution = new org.springframework.ai.converter.BeanOutputConverter<>(SolutionBatch.class).getJsonSchema();
        assertThat(solution.indexOf("\"reason\"")).isPositive().isLessThan(solution.indexOf("\"answerIndex\""));
        String question = new org.springframework.ai.converter.BeanOutputConverter<>(GeneratedBatch.class).getJsonSchema();
        assertThat(question.indexOf("\"explanation\"")).isPositive().isLessThan(question.indexOf("\"options\""));
        assertThat(question.indexOf("\"options\"")).isLessThan(question.indexOf("\"correctIndex\""));
        assertThat(question).doesNotContain("sourceQuote", "sourceKind");
    }

    @Test
    void generatedQuestionIsParsed() {
        var value = new GeneratedQuestion("Tính", List.of("a", "b", "c", "d"), 0, "Giải", 1, 1);
        var mapper = JsonMapper.builder().build();
        when(model.call(any(Prompt.class))).thenReturn(
            response(mapper.writeValueAsString(new GeneratedBatch(true, List.of(value))))
        );
        var source = new Source(1L, "Toán", "v1", List.of(), List.of(new Segment(1, "trang 1", 1, 1L, "nguồn")));
        var generator = new ExamQuestionGenerator(client);
        assertThat(generator.generate(source, Map.of(1, 1), List.of(), START.plusSeconds(60)).questions()).containsExactly(value);
    }

    @Test
    void onlyUnreadableOutputIsReportedAsMalformed() {
        when(model.call(any(Prompt.class))).thenReturn(response("{bad}"));
        assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error ->
            assertThat(error.isMalformedResponse()).isTrue()
        );
        reset(model);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("test-model").build());
        when(model.call(any(Prompt.class))).thenThrow(new RuntimeException(new SocketTimeoutException()));
        assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error ->
            assertThat(error.isMalformedResponse()).isFalse()
        );
    }

    @Test
    void verifierRetriesOnlyTheFailedBatchWithoutSendingTheExpectedAnswer() {
        when(model.call(any(Prompt.class))).thenReturn(response(VALID), response("{bad}"), response("{\"solutions\":[]}"));
        List<Unsolved> questions = new ArrayList<>();
        for (int i = 1; i <= 6; i++) questions.add(new Unsolved(i, "Câu " + i, List.of("a", "b", "c", "d"), "nguồn"));
        var result = new ExamAnswerVerifier(client).verify(questions, Map.of(1, 2, 2, 0, 3, 0, 4, 0, 5, 0, 6, 0), START.plusSeconds(60));
        assertThat(result.get(1).passed()).isTrue();
        assertThat(result.get(6).passed()).isFalse();
        var prompts = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(3)).call(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getUserMessage().getText()).isEqualTo(
            prompts.getAllValues().get(2).getUserMessage().getText()
        );
        assertThat(prompts.getAllValues().get(1).getUserMessage().getText())
            .contains("CÂU 6")
            .doesNotContain("CÂU 1", "expected", "correctIndex");
    }

    @Test
    void realSdkSendsJsonSchemaAndRecoversMalformedContentOverHttp() throws Exception {
        var mapper = JsonMapper.builder().build();
        var requests = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String text = requests.size() == 1 ? "{bad}" : VALID;
            byte[] body = mapper.writeValueAsBytes(
                Map.of(
                    "id",
                    "test",
                    "object",
                    "chat.completion",
                    "created",
                    1,
                    "model",
                    "test-model",
                    "choices",
                    List.of(Map.of("index", 0, "finish_reason", "stop", "message", Map.of("role", "assistant", "content", text)))
                )
            );
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            client = localClient(server);
            assertThat(request().solutions().getFirst().answerIndex()).isEqualTo(2);
            assertThat(requests).hasSize(2);
            var format = mapper.readTree(requests.getFirst()).path("response_format");
            assertThat(format.path("type").asString()).isEqualTo("json_schema");
            assertThat(format.path("json_schema").path("schema").path("properties").has("solutions")).isTrue();
            assertThat(requests.getLast()).contains("response_format");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void realSdkDoesNotAutomaticallyRetryQuotaErrors() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body = "{\"error\":{\"message\":\"private provider details\",\"type\":\"rate_limit\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(429, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            client = localClient(server);
            assertThatThrownBy(this::request).isInstanceOfSatisfying(AiChatException.class, error -> {
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(error.getReason()).doesNotContain("private provider details");
            });
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    private ExamJsonClient localClient(HttpServer server) {
        var common = new OpenAiCommonProperties();
        common.setApiKey("test-only");
        common.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
        var chat = new OpenAiChatProperties();
        chat.setModel("test-model");
        return new ExamJsonClient(ExamJsonClient.examClient(common, chat), Clock.fixed(START, java.time.ZoneOffset.UTC));
    }

    private SolutionBatch request() {
        return client.request("system", "user", SolutionBatch.class, value -> value.solutions() != null, START.plusSeconds(60));
    }

    private ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
