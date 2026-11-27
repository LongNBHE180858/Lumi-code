package com.lumi.service.dto;

import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentLessonMediaAccessResponseDTO {

    private String url;
    private Instant expiresAt;
    private String contentRevision;
}
