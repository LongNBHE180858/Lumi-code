package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import lombok.*;

/** Current course progress shared by the learning workspace and lesson completion. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseProgressDTO {

    private long completedLessons;
    private long totalLessons;
    private BigDecimal progressPercent;
    private String learningStatus;
    private boolean emptyContent;
}
