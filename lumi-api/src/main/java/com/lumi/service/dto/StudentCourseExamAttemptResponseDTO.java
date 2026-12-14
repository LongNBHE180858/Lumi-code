package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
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
public class StudentCourseExamAttemptResponseDTO {

    private Long courseId;
    private Long examId;
    private Long examVersion;
    private Long attemptId;
    private String title;
    private String status;
    private Integer durationMinutes;
    private BigDecimal passScore;
    private Instant startedAt;
    private Instant deadlineAt;
    private Instant serverTime;
    private Long rowVersion;
    private Integer remainingAttempts;
    private List<QuestionItem> questions;
    private List<AnswerItem> savedAnswers;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionItem {

        private Long id;
        private String content;
        private BigDecimal score;
        private List<OptionItem> options;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OptionItem {

        private Long id;
        private String content;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnswerItem {

        private Long questionId;
        private Long optionId;
    }
}
