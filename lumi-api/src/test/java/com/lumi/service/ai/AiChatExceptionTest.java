package com.lumi.service.ai;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

class AiChatExceptionTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(AiChatException.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attach() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
    }

    @Test
    void providerFailureLogsOriginalCauseButReturnsGenericMessage() {
        var failure = new IllegalStateException("HTTP 429 - Resource has been exhausted (e.g. check quota).");

        var exception = AiChatException.providerFailure(failure);

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(exception.getReason()).isEqualTo("Không thể nhận phản hồi từ AI. Vui lòng thử lại.").doesNotContain("429");
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("IllegalStateException").contains("HTTP 429");
            assertThat(event.getThrowableProxy()).isNotNull();
        });
    }

    @Test
    void timeoutIsStillReportedAsGatewayTimeoutAndLogged() {
        var failure = new RuntimeException("I/O error", new SocketTimeoutException("Read timed out"));

        var exception = AiChatException.providerFailure(failure);

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
        assertThat(appender.list).hasSize(1);
    }
}
