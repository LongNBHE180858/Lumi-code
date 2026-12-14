package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseExamAnswerResponseDTO {

    private Long attemptId;
    private Long questionId;
    private Long optionId;
    private Long rowVersion;
    private Instant lastSavedAt;
    private Instant deadlineAt;
    private Instant serverTime;
}
