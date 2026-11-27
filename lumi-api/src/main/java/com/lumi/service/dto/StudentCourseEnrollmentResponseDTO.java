package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseEnrollmentResponseDTO {

    private Long courseId;
    private Long enrollmentId;
    private boolean created;
    private String status;
    private Instant enrolledAt;
    private Instant expiresAt;
}
