package com.lumi.service.ai.exam;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.List;

/** Dữ liệu trao đổi giữa các bước tạo đề bằng AI. */
public final class ExamAiModels {

    private ExamAiModels() {}

    public static final String PASSED = "PASSED";
    public static final String FAILED = "FAILED";

    public enum SourceKind {
        THEORY,
        EXAMPLE,
        REFERENCE,
    }

    /** kind lấy từ loại đoạn của sách; không do AI tự khai. */
    public record Segment(int number, String label, Integer page, Long chunkId, String text, SourceKind kind) {
        public Segment(int number, String label, Integer page, Long chunkId, String text) {
            this(number, label, page, chunkId, text, SourceKind.REFERENCE);
        }
    }

    public record Source(Long documentId, String title, String version, List<String> unitKeys, List<Segment> segments) {
        public Segment segment(Integer number) {
            return number == null
                ? null
                : segments
                      .stream()
                      .filter(item -> item.number() == number)
                      .findFirst()
                      .orElse(null);
        }
    }

    /** Thứ tự trường cũng là thứ tự model viết: lời giải phải có trước khi chốt đáp án. */
    @JsonPropertyOrder({ "difficulty", "sourceNumber", "content", "explanation", "options", "correctIndex" })
    public record GeneratedQuestion(
        String content,
        List<String> options,
        Integer correctIndex,
        String explanation,
        Integer difficulty,
        Integer sourceNumber
    ) {}

    @JsonPropertyOrder({ "supported", "questions" })
    public record GeneratedBatch(boolean supported, List<GeneratedQuestion> questions) {}

    /** Câu gửi cho bước giải lại: cố ý không có đáp án đúng và lời giải. */
    public record Unsolved(int number, String content, List<String> options, String sourceText) {}

    @JsonPropertyOrder({ "number", "reason", "grounded", "exactlyOneCorrect", "answerIndex" })
    public record Solution(Integer number, String reason, Integer answerIndex, boolean exactlyOneCorrect, boolean grounded) {}

    public record SolutionBatch(List<Solution> solutions) {}

    /** ungrounded: nguồn không đủ căn cứ nên câu bị loại. */
    public record CheckResult(boolean passed, String message, boolean ungrounded) {
        public CheckResult(boolean passed, String message) {
            this(passed, message, false);
        }
    }

    public record CheckedQuestion(GeneratedQuestion question, Segment segment, CheckResult check) {}

    /** quote chỉ còn ở câu tạo trước đây; câu mới dùng thẳng đoạn nguồn trong text. */
    public record SourceRef(Integer number, String label, Integer page, Long chunkId, String quote, String text, SourceKind kind) {}

    /** Log kiểm đủ 5 trường: Log ID, Content ID, Check Type, Result, Executed Time. */
    public record CheckLog(String logId, Long contentId, String checkType, String result, Instant executedAt) {}

    /** Lưu trong ai_generated_contents.content của từng câu. */
    public record QuestionRecord(SourceRef source, String checkStatus, String checkMessage, List<CheckLog> checks) {}

    /** Lưu trong ai_generated_contents.content của cả đề; uploadSegments chỉ có khi nguồn là file tải lên. */
    public record BatchRecord(int usedOperations, List<Segment> uploadSegments) {}
}
