package com.lumi.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lumi.service.ai.RagAnswerService.GroundedAnswer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;

class RagAnswerServiceTest {

    private static final String QUESTION = "Phương trình bậc nhất hai ẩn là gì?";
    private static final String CONTEXT = "[NGUỒN 1] ... [KẾT THÚC NGUỒN 1]";

    private final Deque<Object> replies = new ArrayDeque<>();
    private int calls;
    private RagAnswerService service;

    @BeforeEach
    void setUp() {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(client.prompt().system(anyString()).user(anyString()).call().entity(GroundedAnswer.class)).thenAnswer(invocation -> {
            calls++;
            Object reply = replies.removeFirst();
            if (reply instanceof RuntimeException failure) {
                throw failure;
            }
            return reply;
        });
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(client);
        service = new RagAnswerService(builder);
    }

    @Test
    void consistentAnswerIsReturnedWithoutRetry() {
        replies.add(new GroundedAnswer(true, "Định nghĩa [1].", List.of(1)));

        var result = service.answer(QUESTION, CONTEXT, 3);

        assertThat(result.sourceNumbers()).containsExactly(1);
        assertThat(calls).isEqualTo(1);
    }

    @Test
    void mismatchedCitationsAreRetriedOnce() {
        replies.add(new GroundedAnswer(true, "Định nghĩa [1].", List.of(1, 2)));
        replies.add(new GroundedAnswer(true, "Định nghĩa [1] và ví dụ [2].", List.of(1, 2)));

        var result = service.answer(QUESTION, CONTEXT, 3);

        assertThat(result.answer()).isEqualTo("Định nghĩa [1] và ví dụ [2].");
        assertThat(result.sourceNumbers()).containsExactly(1, 2);
        assertThat(calls).isEqualTo(2);
    }

    @Test
    void persistentMismatchUsesCitationsVisibleInAnswer() {
        replies.add(new GroundedAnswer(true, "Định nghĩa [1].", List.of(1, 2)));
        replies.add(new GroundedAnswer(true, "Định nghĩa [2] và ví dụ [1].", List.of()));

        var result = service.answer(QUESTION, CONTEXT, 3);

        assertThat(result.supported()).isTrue();
        assertThat(result.answer()).isEqualTo("Định nghĩa [2] và ví dụ [1].");
        assertThat(result.sourceNumbers()).containsExactly(1, 2);
    }

    @Test
    void visibleCitationOutsideRetrievedSourcesFailsAfterRetry() {
        replies.add(new GroundedAnswer(true, "Định nghĩa [4].", List.of(4)));
        replies.add(new GroundedAnswer(true, "Định nghĩa [4].", List.of(4)));

        assertThatThrownBy(() -> service.answer(QUESTION, CONTEXT, 3))
            .isInstanceOfSatisfying(AiChatException.class, failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
        assertThat(calls).isEqualTo(2);
    }

    @Test
    void answerWithoutAnyCitationFailsAfterRetry() {
        replies.add(new GroundedAnswer(true, "Định nghĩa không có nguồn.", List.of(1)));
        replies.add(new GroundedAnswer(true, "Vẫn không có nguồn.", List.of(1)));

        assertThatThrownBy(() -> service.answer(QUESTION, CONTEXT, 3)).isInstanceOf(AiChatException.class);
        assertThat(calls).isEqualTo(2);
    }

    @Test
    void unsupportedAnswerOnRetryIsReturnedAsUnsupported() {
        replies.add(new GroundedAnswer(true, "Định nghĩa [1].", List.of(2)));
        replies.add(new GroundedAnswer(false, "bỏ qua", List.of(1)));

        var result = service.answer(QUESTION, CONTEXT, 3);

        assertThat(result.supported()).isFalse();
        assertThat(result.answer()).isEmpty();
        assertThat(result.sourceNumbers()).isEmpty();
    }

    @Test
    void unsupportedAnswerIsNotRetried() {
        replies.add(new GroundedAnswer(false, "", List.of()));

        var result = service.answer(QUESTION, CONTEXT, 3);

        assertThat(result.supported()).isFalse();
        assertThat(calls).isEqualTo(1);
    }

    @Test
    void providerFailureIsNotRetried() {
        replies.add(new IllegalStateException("provider down"));

        assertThatThrownBy(() -> service.answer(QUESTION, CONTEXT, 3))
            .isInstanceOfSatisfying(AiChatException.class, failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
        assertThat(calls).isEqualTo(1);
    }
}
