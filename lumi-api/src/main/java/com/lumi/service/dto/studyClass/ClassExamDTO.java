package com.lumi.service.dto.studyClass;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ClassExamDTO {

    private ClassExamDTO() {}

    public record OptionInput(@NotBlank String content) {}

    public record QuestionInput(
        @NotBlank String content,
        String explanation,
        @NotNull @DecimalMin("0.01") BigDecimal points,
        @NotEmpty @Size(min = 2, max = 6) List<@Valid OptionInput> options,
        @NotNull @Min(0) Integer correctIndex
    ) {}

    public record SaveExam(
        @NotNull Long materialId,
        @NotBlank @Size(max = 255) String title,
        @NotNull @Min(1) @Max(180) Integer durationMinutes,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal passScore,
        Long assignedStudentId,
        @NotEmpty @Size(max = 30) List<@Valid QuestionInput> questions
    ) {}

    public record UpdateExam(
        @NotBlank @Size(max = 255) String title,
        @NotNull @Min(1) @Max(180) Integer durationMinutes,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal passScore,
        Long assignedStudentId,
        @NotBlank String status,
        List<@Valid QuestionInput> questions,

        @NotBlank @Size(max = 255) String assessmentType,
        Integer maxAttempt,
        @NotBlank String resultReleaseMode,
        @NotBlank String answerReleaseMode,
        Boolean shuffleQuestions,
        @NotNull Instant openAt,
        @NotNull Instant closesAt,
        Boolean requiresAccessCode
    ) {
        public UpdateExam(
            String title,
            Integer durationMinutes,
            BigDecimal passScore,
            Long assignedStudentId,
            String status,
            List<QuestionInput> questions,
            String assessmentType,
            Integer maxAttempt,
            String resultReleaseMode,
            String answerReleaseMode,
            Boolean shuffleQuestions,
            Instant openAt,
            Instant closesAt
        ) {
            this(
                title,
                durationMinutes,
                passScore,
                assignedStudentId,
                status,
                questions,
                assessmentType,
                maxAttempt,
                resultReleaseMode,
                answerReleaseMode,
                shuffleQuestions,
                openAt,
                closesAt,
                null
            );
        }
    }

    public record UpdateStatus(@NotBlank String status) {}

    public record UpdateAccessCodeRequest(boolean requiresAccessCode, Boolean regenerate) {}

    public record StartAttemptRequest(@Size(max = 20) String accessCode) {}

    public record Editor(Summary summary, List<QuestionInput> questions) {}

    public record Summary(
        Long id,
        Long materialId,
        String title,
        Integer durationMinutes,
        BigDecimal passScore,
        String status,
        int questionCount,
        Long assignedStudentId,

        String assessmentType,
        Integer maxAttempts,
        String resultReleaseMode,
        String answerReleaseMode,
        Instant opensAt,
        Instant closesAt,
        Boolean shuffleQuestions,
        boolean requiresAccessCode,
        String accessCode
    ) {
        public Summary(
            Long id,
            Long materialId,
            String title,
            Integer durationMinutes,
            BigDecimal passScore,
            String status,
            int questionCount,
            Long assignedStudentId,
            String assessmentType,
            Integer maxAttempts,
            String resultReleaseMode,
            String answerReleaseMode,
            Instant opensAt,
            Instant closesAt,
            Boolean shuffleQuestions
        ) {
            this(
                id,
                materialId,
                title,
                durationMinutes,
                passScore,
                status,
                questionCount,
                assignedStudentId,
                assessmentType,
                maxAttempts,
                resultReleaseMode,
                answerReleaseMode,
                opensAt,
                closesAt,
                shuffleQuestions,
                false,
                null
            );
        }
    }

    // DTO danh sách đề dành riêng cho học sinh
    public record StudentExamSummary(
        Long id,
        Long materialId,
        String title,
        Integer durationMinutes,
        BigDecimal passScore,
        int questionCount,
        String assessmentType,
        Integer maxAttempts,
        int usedAttempts,
        Integer remainingAttempts,
        Instant opensAt,
        Instant closesAt,
        String status, // "AVAILABLE", "UPCOMING", "CLOSED", "COMPLETED"
        Long inProgressAttemptId,
        boolean requiresAccessCode,
        boolean assignedByParent
    ) {
        public StudentExamSummary(
            Long id,
            Long materialId,
            String title,
            Integer durationMinutes,
            BigDecimal passScore,
            int questionCount,
            String assessmentType,
            Integer maxAttempts,
            int usedAttempts,
            Integer remainingAttempts,
            Instant opensAt,
            Instant closesAt,
            String status,
            Long inProgressAttemptId
        ) {
            this(
                id,
                materialId,
                title,
                durationMinutes,
                passScore,
                questionCount,
                assessmentType,
                maxAttempts,
                usedAttempts,
                remainingAttempts,
                opensAt,
                closesAt,
                status,
                inProgressAttemptId,
                false,
                false
            );
        }
    }

    // DTO xem lượt làm bài (bổ sung savedAnswers và remainingAttempts)
    public record AttemptView(
        Long attemptId,
        Long examId,
        Instant deadlineAt,
        List<QuestionView> questions,
        List<AnswerInput> savedAnswers,
        Integer remainingAttempts,
        String assessmentType,
        boolean monitoringEnabled
    ) {}

    public record SaveDraftResult(int savedCount, Instant lastSavedAt) {}

    public record MatrixRow(String topic, Integer difficulty, @NotNull @Min(1) Integer count, BigDecimal points) {}

    public record GeneratePreviewRequest(Long bankId, List<Long> bankIds, @NotEmpty List<@Valid MatrixRow> matrix) {
        public GeneratePreviewRequest(Long bankId, List<MatrixRow> matrix) {
            this(bankId, bankId != null ? List.of(bankId) : List.of(), matrix);
        }
    }

    public record PickedQuestion(
        Long questionId,
        String content,
        Integer difficulty,
        String topic,
        BigDecimal points,
        List<String> options,
        int correctIndex,
        String explanation
    ) {}

    public record CreateFromMatrixRequest(
        @NotBlank @Size(max = 255) String title,
        @NotNull @Min(1) @Max(180) Integer durationMinutes,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal passScore,
        Long assignedStudentId,
        Long materialId,
        Long bankId,
        List<Long> bankIds,
        @NotEmpty List<Long> questionIds,
        BigDecimal pointsPerQuestion,

        @NotBlank @Size(max = 255) String assessmentType,
        Integer maxAttempt,
        @NotBlank String resultReleaseMode,
        @NotBlank String answerReleaseMode,
        Boolean shuffleQuestions,
        @NotNull Instant openAt,
        @NotNull Instant closesAt,
        Boolean requiresAccessCode
    ) {
        public CreateFromMatrixRequest(
            String title,
            Integer durationMinutes,
            BigDecimal passScore,
            Long assignedStudentId,
            Long materialId,
            Long bankId,
            List<Long> questionIds,
            BigDecimal pointsPerQuestion,
            String assessmentType,
            Integer maxAttempt,
            String resultReleaseMode,
            String answerReleaseMode,
            Boolean shuffleQuestions,
            Instant openAt,
            Instant closesAt,
            Boolean requiresAccessCode
        ) {
            this(
                title,
                durationMinutes,
                passScore,
                assignedStudentId,
                materialId,
                bankId,
                bankId != null ? List.of(bankId) : List.of(),
                questionIds,
                pointsPerQuestion,
                assessmentType,
                maxAttempt,
                resultReleaseMode,
                answerReleaseMode,
                shuffleQuestions,
                openAt,
                closesAt,
                requiresAccessCode
            );
        }

        public CreateFromMatrixRequest(
            String title,
            Integer durationMinutes,
            BigDecimal passScore,
            Long assignedStudentId,
            Long materialId,
            Long bankId,
            List<Long> questionIds,
            BigDecimal pointsPerQuestion,
            String assessmentType,
            Integer maxAttempt,
            String resultReleaseMode,
            String answerReleaseMode,
            Boolean shuffleQuestions,
            Instant openAt,
            Instant closesAt
        ) {
            this(
                title,
                durationMinutes,
                passScore,
                assignedStudentId,
                materialId,
                bankId,
                bankId != null ? List.of(bankId) : List.of(),
                questionIds,
                pointsPerQuestion,
                assessmentType,
                maxAttempt,
                resultReleaseMode,
                answerReleaseMode,
                shuffleQuestions,
                openAt,
                closesAt,
                false
            );
        }
    }

    public record Option(Long id, String content) {}

    public record QuestionView(Long id, String content, BigDecimal points, List<Option> options) {}

    public record AnswerInput(@NotNull Long questionId, Long optionId) {}

    public record Submit(@NotNull List<@Valid AnswerInput> answers) {}

    public record SubmitExam(@Size(max = 100) List<@Valid AnswerInput> answers) {}

    public record Feedback(
        Long questionId,
        String question,
        String selected,
        String correct,
        boolean isCorrect,
        String explanation,
        List<String> options,
        String topic,
        Integer difficulty
    ) {
        public Feedback(
            Long questionId,
            String question,
            String selected,
            String correct,
            boolean isCorrect,
            String explanation,
            List<String> options
        ) {
            this(questionId, question, selected, correct, isCorrect, explanation, options, null, null);
        }
    }

    public record Result(
        Long attemptId,
        String status,
        BigDecimal score,
        Boolean passed,
        Instant submittedAt,
        Instant resultAvailableAt,
        Instant answersAvailableAt,
        List<Feedback> feedback,
        String instructorFeedback
    ) {
        public Result(
            Long attemptId,
            String status,
            BigDecimal score,
            Boolean passed,
            Instant submittedAt,
            Instant resultAvailableAt,
            Instant answersAvailableAt,
            List<Feedback> feedback
        ) {
            this(attemptId, status, score, passed, submittedAt, resultAvailableAt, answersAvailableAt, feedback, null);
        }
    }

    public record RecordViolationRequest(@NotBlank @Size(max = 50) String violationType, @Size(max = 500) String detail) {}

    public record ViolationResponse(int violationCount, String monitoringStatus, boolean locked, boolean parentNotified, String message) {}

    public record ReviewViolationRequest(@NotBlank @Size(max = 20) String reviewStatus, @Size(max = 500) String reviewNote) {}

    public record AttemptFeedbackRequest(@Size(max = 2000) String feedback) {}

    public record ProctorEventView(
        Long id,
        String violationType,
        Instant occurredAt,
        String reviewStatus,
        Instant reviewedAt,
        String reviewNote
    ) {}

    public record LiveStudentAttempt(
        Long attemptId,
        Long studentId,
        String studentName,
        String studentEmail,
        String status,
        String monitoringStatus,
        BigDecimal score,
        String instructorFeedback,
        Instant startTime,
        Instant lastActiveAt,
        boolean online,
        int violationCount,
        List<ProctorEventView> events
    ) {}

    public record ExamMonitoringView(
        Long examId,
        String examTitle,
        int totalAttempts,
        int onlineCount,
        int flaggedCount,
        int lockedCount,
        List<LiveStudentAttempt> attempts
    ) {}

    public record HeartbeatResponse(String status, String monitoringStatus, boolean forceSubmitted) {}

    public record ParentChildAttemptView(
        Long attemptId,
        Long classId,
        String className,
        Long examId,
        String examTitle,
        String assessmentType,
        String status,
        String monitoringStatus,
        BigDecimal score,
        String instructorFeedback,
        Instant startTime,
        Instant submittedAt,
        int violationCount,
        List<ProctorEventView> events
    ) {}

    public record MonitoringConsent(Long linkId, boolean granted, boolean canGrant, String version, String notice) {}

    public record ParentChildOverview(
        Long studentId,
        String studentName,
        String studentEmail,
        int totalAttempts,
        int totalViolations,
        int lockedAttempts,
        List<ParentChildAttemptView> attempts,
        MonitoringConsent monitoringConsent
    ) {}

    public record ParentMonitoringView(List<ParentChildOverview> children) {}

    public record WeakTopic(String topic, int correctCount, int totalCount) {}

    public record StudentRemarkRequest(@Size(max = 2000) String remark) {}

    public record StudentRemarkResponse(Long studentId, String remark, Instant updatedAt) {}

    public record StudentProgress(
        Long studentId,
        String name,
        int completedExams,
        int totalExams,
        BigDecimal averageScore,
        List<WeakTopic> weakTopics,
        String instructorRemark,
        Instant remarkUpdatedAt
    ) {}

    public record Progress(List<StudentProgress> students, BigDecimal classAverageScore, int totalExams) {}

    public record TopicPracticeQuestion(
        Long questionId,
        String question,
        List<String> options,
        String correct,
        String explanation,
        String topic,
        Integer difficulty,
        String bankName
    ) {}

    public record AssessmentRulesConfig(
        String type,
        int defaultMaxAttempts,
        Integer maxAllowedAttempts,
        boolean allowUnlimitedAttempts,
        int defaultDurationMinutes,
        boolean requireDuration,
        int defaultPassScore,
        String defaultResultReleaseMode,
        String defaultAnswerReleaseMode,
        List<String> availableResultModes,
        List<String> availableAnswerModes
    ) {}
}
