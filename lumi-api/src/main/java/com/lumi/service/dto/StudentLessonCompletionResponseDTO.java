package com.lumi.service.dto;

import java.time.Instant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentLessonCompletionResponseDTO {

    private Long lessonId;
    private String status;
    private Instant completedAt;
    private Long rowVersion;
    private StudentCourseProgressDTO progress;
}
