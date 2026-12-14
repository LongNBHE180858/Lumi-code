package com.lumi.service.ai.exam;

import com.lumi.service.ai.AiChatException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAutoConfigurationUtil;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiCommonProperties;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Provider schema + strict local parsing. Only malformed output gets one additional request. */
@Service
@ConditionalOnProperty(name = "lumi.ai.exam.enabled", havingValue = "true")
public class ExamJsonClient {

    private static final Logger LOG = LoggerFactory.getLogger(ExamJsonClient.class);
    private static final String RETRY_INSTRUCTION = """
    Phản hồi trước không đọc được theo cấu trúc JSON yêu cầu. Hãy trả lại toàn bộ batch
    dưới dạng một JSON object đúng schema, không code fence, không dấu phẩy thừa.
    Escape mọi dấu gạch chéo ngược trong công thức LaTeX thành hai dấu trong chuỗi JSON.
    """;

    private final ChatClient client;
    private final Clock clock;
    private final JsonMapper mapper = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    @Autowired
    public ExamJsonClient(OpenAiCommonProperties common, OpenAiChatProperties chat) {
        this(examClient(common, chat), Clock.systemUTC());
    }

    static ChatClient examClient(OpenAiCommonProperties common, OpenAiChatProperties chat) {
        // Spring AI 2.0.2 applies maxRetries only at SDK client construction, not per request.
        // Resolve connection properties too: auto-configured model options alone omit credentials/base URL.
        var connection = OpenAiAutoConfigurationUtil.resolveCommonProperties(common, chat);
        var options = chat
            .toOptions()
            .mutate()
            .apiKey(connection.getApiKey())
            .baseUrl(connection.getBaseUrl())
            .organizationId(connection.getOrganizationId())
            .proxy(connection.getProxy())
            .maxRetries(0);
        if (connection.getCredential() != null) options.credential(connection.getCredential());
        if (connection.getCustomHeaders() != null) options.customHeaders(connection.getCustomHeaders());
        return ChatClient.builder(OpenAiChatModel.builder().options(options.build()).build()).build();
    }

    ExamJsonClient(ChatClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    public <T> T request(String system, String user, Class<T> type, Predicate<T> valid, Instant deadline) {
        String schema = new BeanOutputConverter<>(type).getJsonSchema();
        for (int attempt = 0; attempt < 2; attempt++) {
            Duration remaining = Duration.between(clock.instant(), deadline);
            if (remaining.isNegative() || remaining.isZero()) throw AiChatException.examDeadlineExceeded();
            String raw;
            try {
                raw = client
                    .prompt()
                    .system(attempt == 0 ? system : system + "\n" + RETRY_INSTRUCTION)
                    .user(user)
                    .options(OpenAiChatOptions.builder().outputSchema(schema).timeout(remaining).maxRetries(0))
                    .call()
                    .content();
            } catch (RuntimeException failure) {
                // No retry for HTTP/auth/quota/transport failures; never log the provider payload.
                throw AiChatException.examProviderFailure(failure);
            }
            if (!clock.instant().isBefore(deadline)) throw AiChatException.examDeadlineExceeded();
            try {
                T value = mapper.readValue(cleanFence(raw), type);
                if (value != null && valid.test(value)) return value;
            } catch (JacksonException ignored) {
                // Deliberately do not repair JSON tokens or log raw content / parser exceptions.
            }
            LOG.warn("AI exam output invalid: type={}, attempt={}", type.getSimpleName(), attempt + 1);
        }
        throw AiChatException.examInvalidJson();
    }

    private String cleanFence(String raw) {
        if (raw == null) return "";
        String text = raw.strip();
        if (
            (text.startsWith("```json\n") || text.startsWith("```\n") || text.startsWith("```json\r\n") || text.startsWith("```\r\n")) &&
            text.endsWith("```")
        ) {
            return text.substring(text.indexOf('\n') + 1, text.length() - 3).strip();
        }
        return text;
    }
}
