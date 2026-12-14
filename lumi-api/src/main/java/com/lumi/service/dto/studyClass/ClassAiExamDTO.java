package com.lumi.service.dto.studyClass;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ClassAiExamDTO {

    private ClassAiExamDTO() {}

    public record SourceUnit(
        String unitKey,
        String chapterTitle,
        String title,
        Integer chapterNumber,
        Integer lessonNumber,
        boolean available
    ) {}

    public record SourceBook(
        Long documentId,
        String title,
        String subjectName,
        Integer gradeLevel,
        boolean fullyReviewed,
        List<SourceUnit> units
    ) {}

    public record Sources(List<SourceBook> books, int remainingToday, int maxQuestions) {}

    /** Độ khó: 1 nhận biết, 2 thông hiểu, 3 vận dụng, 4 vận dụng cao. */
    public record BlueprintRow(@NotNull @Min(1) @Max(4) Integer difficulty, @NotNull @Min(1) @Max(30) Integer count) {}

    /** sourceType: BOOK dùng documentId và unitKeys; UPLOAD dùng file gửi kèm. */
    public record GenerateRequest(
        @NotBlank @Pattern(regexp = "BOOK|UPLOAD") String sourceType,
        Long documentId,
        @Size(max = 5) List<@NotBlank String> unitKeys,
        @NotNull @Min(1) Integer totalQuestions,
        @NotEmpty @Size(max = 4) List<@Valid @NotNull BlueprintRow> blueprint,
        @NotBlank @Size(max = 255) String title,
        @NotNull @Min(5) @Max(180) Integer durationMinutes,
        @NotNull @DecimalMin("50") @DecimalMax("100") BigDecimal passScore,
        Long assignedStudentId,
        Long materialId,
        @NotBlank @Pattern(regexp = "EXAM|PRACTICE") String assessmentType,
        @Min(1) @Max(10) Integer maxAttempt,
        @NotBlank @Pattern(regexp = "IMMEDIATE|AFTER_CLOSE") String resultReleaseMode,
        @NotBlank @Pattern(regexp = "AFTER_SUBMIT|AFTER_CLOSE|NEVER") String answerReleaseMode,
        boolean shuffleQuestions,
        @NotNull Instant openAt,
        @NotNull Instant closesAt
    ) {}

    public record EditQuestion(
        @NotBlank @Size(max = 4000) String content,
        @NotNull @Size(min = 4, max = 4) List<@NotBlank @Size(max = 1000) String> options,
        @NotNull @Min(0) @Max(3) Integer correctIndex,
        @NotBlank @Size(max = 8000) String explanation
    ) {}

    /** Để trống thì giữ lịch đã đặt khi tạo đề. */
    public record ApproveRequest(Instant openAt, Instant closesAt) {}

    /** checkStatus: PASSED hoặc FAILED; PENDING chỉ còn ở câu sửa trước đây. teacherEdited: lần kiểm cuối là do giáo viên sửa. */
    public record ReviewQuestion(
        Long questionId,
        String content,
        List<String> options,
        int correctIndex,
        String explanation,
        Integer difficulty,
        String sourceLabel,
        String sourceQuote,
        String sourceKind,
        String checkStatus,
        String checkMessage,
        boolean teacherEdited,
        boolean confirmed
    ) {}

    public record Review(
        ClassExamDTO.Summary summary,
        List<BlueprintRow> blueprint,
        List<ReviewQuestion> questions,
        int remainingOperations,
        boolean readyToApprove,
        int totalRequired,
        List<BlueprintRow> missing
    ) {}
}
