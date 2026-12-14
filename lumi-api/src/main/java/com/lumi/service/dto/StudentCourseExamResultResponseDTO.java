package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.lumi.service.dto.StudentCourseExamAttemptResponseDTO.OptionItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseExamResultResponseDTO {

    private Long courseId;
    private Long examId;
    private Long attemptId;
    private String title;
    private String status;
    private Instant submittedAt;
    private int totalQuestions;
    private BigDecimal earnedScore;
    private BigDecimal totalScore;
    private BigDecimal scorePercent;
    private BigDecimal passPercent;
    private Boolean passed;
    private boolean resultAvailable;
    private boolean answersAvailable;
    private Instant resultAvailableAt;
    private Instant answersAvailableAt;
    private Instant serverTime;
    private List<QuestionFeedback> feedback;
    private boolean hasPassed;
    private int completedAttempts;
    private StudentCourseExamAttemptScoreDTO bestAttempt;
    private StudentCourseExamAttemptScoreDTO latestAttempt;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionFeedback {

        private Long questionId;
        private String content;
        private BigDecimal maxScore;
        private BigDecimal earnedScore;
        private List<OptionItem> options;
        private Long selectedOptionId;
        private Long correctOptionId;

        @JsonProperty("isCorrect")
        private Boolean isCorrect;

        private String explanation;
    }
}
