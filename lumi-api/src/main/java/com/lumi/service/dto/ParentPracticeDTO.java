package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

public final class ParentPracticeDTO {

    private ParentPracticeDTO() {}

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class TagOption {

        private Long nodeId;
        private String title;
        private Integer gradeLevel;
        private Integer semester;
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
        private Integer orderIndex;
        private Boolean isCorrect;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class BankQuestionItem {

        private Long id;
        private String content;
        private Integer difficulty;
        private String difficultyTier;
        private List<TagOption> tags;
        private List<OptionView> options;
        private List<Long> groupQuestionIds;
        private int similarCount;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class BankQuestionPage {

        private List<BankQuestionItem> items;
        private Long nextCursor;
        private boolean hasMore;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ManualOptionInput {

        @NotBlank
        @Size(max = 2000)
        private String content;

        private boolean correct;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ManualQuestionInput {

        @NotBlank
        @Size(max = 5000)
        private String content;

        @Min(1)
        @Max(5)
        private Integer difficulty;

        @Size(max = 3000)
        private String explanation;

        @Valid
        @NotNull
        @Size(min = 2, max = 6)
        private List<ManualOptionInput> options;

        @Valid
        private List<ManualQuestionInput> similarQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class UploadedImageResponse {

        private String storageUrl;
        private String previewUrl;
        private String fileName;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreatePracticeRequest {

        @NotNull
        private Long studentId;

        @NotNull
        private Long subjectId;

        @NotBlank
        @Size(max = 255)
        private String title;

        private String focusType;

        @Min(5)
        @Max(180)
        private Integer durationMinutes;

        private Instant closesAt;

        @NotEmpty(message = "Vui lòng chọn ít nhất 1 đơn vị kiến thức cho bài tập.")
        private List<Long> knowledgeNodeIds;

        private List<Long> bankQuestionIds;

        @Valid
        private List<ManualQuestionInput> manualQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class PracticeSummary {

        private Long examId;
        private String title;
        private Long subjectId;
        private String focusType;
        private int questionCount;
        private Integer durationMinutes;
        private Instant createdAt;
        private Instant closesAt;
        private String parentName;
        private String studentName;
        private List<TagOption> tags;
        private int attemptCount;
        private BigDecimal latestScore;
        private BigDecimal bestScore;
        private Instant latestSubmittedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class PracticeQuestionView {

        private Long questionId;
        private Integer orderIndex;
        private String content;
        private Integer difficulty;
        private String explanation;
        private List<OptionView> options;
        private Long selectedOptionId;
        private Boolean isCorrect;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class PracticeDetailResponse {

        private PracticeSummary summary;
        private boolean hasAttempt;
        private boolean revealAnswers;
        private List<PracticeQuestionView> questions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class EditManualQuestionView {

        private String text;
        private UploadedImageResponse image;
        private Integer difficulty;
        private String explanation;
        private List<ManualOptionInput> options;
        private List<EditManualQuestionView> similarQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class EditPracticeResponse {

        private Long examId;
        private Long studentId;
        private Long subjectId;
        private String title;
        private String focusType;
        private Integer durationMinutes;
        private Instant closesAt;
        private boolean locked;
        private List<TagOption> tags;
        private List<BankQuestionItem> bankQuestions;
        private List<EditManualQuestionView> manualQuestions;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnswerInput {

        @NotNull
        private Long questionId;

        private Long optionId;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SubmitPracticeRequest {

        @Valid
        @NotNull
        private List<AnswerInput> answers;
    }
}
