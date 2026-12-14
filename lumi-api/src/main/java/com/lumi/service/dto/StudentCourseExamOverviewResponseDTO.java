package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseExamOverviewResponseDTO {

    private Long courseId;
    private Long examId;
    private String title;
    private String assessmentType;
    private long questionCount;
    private Integer durationMinutes;
    private BigDecimal passScore;
    private Integer maxAttempts;
    private int usedAttempts;
    private Integer remainingAttempts;
    private Instant opensAt;
    private Instant closesAt;
    private Long inProgressAttemptId;
    private Instant deadlineAt;
    private Instant serverTime;
    private boolean canStart;
    private boolean canResume;
    private String blockReason;
    private boolean hasPassed;
    private int completedAttempts;
    private StudentCourseExamAttemptScoreDTO bestAttempt;
    private StudentCourseExamAttemptScoreDTO latestAttempt;
}
