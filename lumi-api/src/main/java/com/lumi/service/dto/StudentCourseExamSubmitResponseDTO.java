package com.lumi.service.dto;

import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentCourseExamSubmitResponseDTO {

    private Long attemptId;
    private Long examId;
    private String status;
    private Long rowVersion;
    private Instant submittedAt;
    private Instant deadlineAt;
    private Instant serverTime;
}
