package com.lumi.service.dto;

import java.math.BigDecimal;
import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentCourseExamAttemptScoreDTO {

    private Long attemptId;
    private BigDecimal earnedScore;
    private BigDecimal totalScore;
    private BigDecimal scorePercent;
    private BigDecimal passPercent;
    private boolean passed;
    private Instant submittedAt;
}
