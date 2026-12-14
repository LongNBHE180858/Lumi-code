package com.lumi.service.ai;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Safe API errors: never expose a provider payload or credentials to the caller. */
public class AiChatException extends ResponseStatusException {

    private static final Logger LOG = LoggerFactory.getLogger(AiChatException.class);

    private final boolean malformedResponse;

    private AiChatException(HttpStatus status, String reason) {
        this(status, reason, false);
    }

    private AiChatException(HttpStatus status, String reason, boolean malformedResponse) {
        super(status, reason);
        this.malformedResponse = malformedResponse;
    }

    /** Dịch vụ có trả lời nhưng dữ liệu không đọc được; khác lỗi quota, quyền, mạng hoặc hết giờ. */
    public boolean isMalformedResponse() {
        return malformedResponse;
    }

    public static AiChatException invalidResponse() {
        return new AiChatException(HttpStatus.BAD_GATEWAY, "Phản hồi AI không hợp lệ. Vui lòng thử lại.");
    }

    public static AiChatException examInvalidJson() {
        return new AiChatException(HttpStatus.BAD_GATEWAY, "AI trả dữ liệu sai định dạng sau khi thử lại. Vui lòng tạo đề lại.", true);
    }

    public static AiChatException examDeadlineExceeded() {
        return new AiChatException(HttpStatus.GATEWAY_TIMEOUT, "AI mất quá nhiều thời gian. Hãy giảm số câu rồi thử lại");
    }

    /** Exam calls classify failures without exposing provider response bodies or student content. */
    public static AiChatException examProviderFailure(RuntimeException failure) {
        LOG.warn("AI exam provider call failed: type={}", failure.getClass().getSimpleName());
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 20; depth++, cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
                return new AiChatException(HttpStatus.GATEWAY_TIMEOUT, "AI chưa phản hồi kịp. Vui lòng thử lại.");
            }
            if (cause instanceof com.openai.errors.OpenAIServiceException service) {
                return switch (service.statusCode()) {
                    case 429 -> new AiChatException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Dịch vụ AI đang giới hạn lượt hoặc hết quota. Vui lòng thử lại sau."
                    );
                    case 401, 403 -> new AiChatException(
                        HttpStatus.BAD_GATEWAY,
                        "Dịch vụ AI chưa được cấp quyền hợp lệ. Vui lòng liên hệ quản trị viên."
                    );
                    default -> new AiChatException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả lỗi. Vui lòng thử lại sau.");
                };
            }
            if (cause instanceof java.io.IOException) {
                return new AiChatException(HttpStatus.BAD_GATEWAY, "Không kết nối được dịch vụ AI. Vui lòng thử lại.");
            }
        }
        return new AiChatException(HttpStatus.BAD_GATEWAY, "Không thể nhận phản hồi từ AI. Vui lòng thử lại.");
    }

    public static AiChatException providerFailure(RuntimeException failure) {
        // Client chỉ nhận thông báo chung; lỗi gốc (mã HTTP, nội dung lỗi provider) chỉ ghi ở log server
        // để chẩn đoán. API key nằm trong header request nên không xuất hiện trong exception này.
        LOG.warn("AI provider call failed: {}", failure.toString(), failure);
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 20; depth++, cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
                return new AiChatException(HttpStatus.GATEWAY_TIMEOUT, "AI chưa phản hồi kịp. Vui lòng thử lại.");
            }
        }
        return new AiChatException(HttpStatus.BAD_GATEWAY, "Không thể nhận phản hồi từ AI. Vui lòng thử lại.");
    }
}
