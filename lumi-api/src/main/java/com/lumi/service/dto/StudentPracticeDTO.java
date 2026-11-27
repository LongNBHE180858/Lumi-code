package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.*;

public final class StudentPracticeDTO {

    private StudentPracticeDTO() {}

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class Overview {

        private Long examId;
        private String title;
        private Integer durationMinutes;
        private BigDecimal passScore;
        private int questionCount;
        private Integer maxAttempts;
        private int usedAttempts;
        private Long inProgressAttemptId;
        private AttemptSummary lastAttempt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AttemptSummary {

        private Long attemptId;
        private BigDecimal score;
        private Boolean passed;
        private String status;
        private Instant submittedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AttemptView {

        private Long attemptId;
        private Long examId;
        private String title;
        private Integer durationMinutes;
        private BigDecimal passScore;
        private Instant deadlineAt;
        private List<QuestionView> questions;
        private List<AnswerItem> savedAnswers;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class QuestionView {

        private Long id;
        private String content;
        private BigDecimal score;
        private List<OptionView> options;
        private boolean hasSimilarQuestion;
        private AnswerFeedback checkedAnswer;
        private List<QuestionView> similarQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AnswerFeedback {

        private Long selectedOptionId;
        private Long correctOptionId;
        private boolean isCorrect;
        private String explanation;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class OptionView {

        private Long id;
        private String content;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnswerItem {

        @NotNull
        private Long questionId;

        private Long optionId;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveDraftRequest {

        @NotNull
        private List<@Valid AnswerItem> answers;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveDraftResponse {

        private int savedCount;
        private Instant lastSavedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CheckQuestionRequest {

        @NotNull
        private Long optionId;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class CheckQuestionResponse {

        private Long questionId;
        private Long selectedOptionId;
        private Long correctOptionId;
        private boolean isCorrect;
        private String explanation;
        private boolean hasSimilarQuestion;
        private List<QuestionView> similarQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SubmitRequest {

        private List<@Valid AnswerItem> answers;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class ResultView {

        private Long attemptId;
        private Long examId;
        private String title;
        private String status;
        private BigDecimal score;
        private BigDecimal passScore;
        private Boolean passed;
        private int totalQuestions;
        private int correctCount;
        private Instant submittedAt;
        private List<QuestionFeedback> feedback;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class QuestionFeedback {

        private Long questionId;
        private String content;
        private BigDecimal score;
        private List<OptionView> options;
        private Long selectedOptionId;
        private Long correctOptionId;
        private boolean isCorrect;
        private String explanation;
    }
}
