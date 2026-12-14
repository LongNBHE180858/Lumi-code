package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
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
    public static class LessonMastery {

        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private int answeredQuestions;
        private int totalQuestions;
        private int easyCount;
        private int mediumCount;
        private int hardCount;
        private BigDecimal easyCredit;
        private BigDecimal mediumCredit;
        private BigDecimal hardCredit;
    }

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
        private LessonMastery lessonMastery;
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
        private LessonMastery lessonMastery;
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
        private Integer difficulty;
        private String difficultyTier;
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
    public static class KnowledgeNodeProgress {

        private Long knowledgeNodeId;
        private String knowledgeNodeTitle;
        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private Integer evidenceCount;
        private Integer easyCount;
        private Integer mediumCount;
        private Integer hardCount;
        private BigDecimal easyCredit;
        private BigDecimal mediumCredit;
        private BigDecimal hardCredit;
        private String confidenceLevel;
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

        @JsonProperty("isCorrect")
        private boolean isCorrect;

        private String explanation;
        private Long knowledgeNodeId;
        private String knowledgeNodeTitle;
        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private List<KnowledgeNodeProgress> knowledgeNodes;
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

        @JsonProperty("isCorrect")
        private boolean isCorrect;

        private String explanation;
        private boolean hasSimilarQuestion;
        private List<QuestionView> similarQuestions;
        private Long knowledgeNodeId;
        private String knowledgeNodeTitle;
        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private List<KnowledgeNodeProgress> knowledgeNodes;
        private LessonMastery lessonMastery;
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
        private LessonMastery lessonMastery;
        private List<KnowledgeNodeProgress> knowledgeSummary;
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
        private Integer difficulty;
        private String difficultyTier;
        private BigDecimal score;
        private List<OptionView> options;
        private Long selectedOptionId;
        private Long correctOptionId;

        @JsonProperty("isCorrect")
        private boolean isCorrect;

        private String explanation;
        private Long knowledgeNodeId;
        private String knowledgeNodeTitle;
        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private List<KnowledgeNodeProgress> knowledgeNodes;
    }
}
