package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseListItemDTO {

    private Long courseId;
    private String title;
    private String thumbnailUrl;
    private Instant thumbnailExpiresAt;
    private String bookSeries;

    @JsonProperty("isSystemCourse")
    private boolean systemCourse;

    private String authorDisplayName;
    private Long subjectId;
    private String subjectName;
    private Long gradeId;
    private Integer gradeLevel;
    private String gradeName;
    private Long enrollmentId;
    private String enrollmentStatus;
    private String accessStatus;
    private Instant enrolledAt;
    private Instant expiresAt;
    private long completedLessons;
    private long totalLessons;
    private BigDecimal progressPercent;
    private String learningStatus;
    private Long lastAccessedLessonId;
    private String lastAccessedLessonTitle;
    private boolean canLearn;
}
