package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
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
public class StudentCourseLearningResponseDTO {

    private Long courseId;
    private Long courseVersion;
    private String title;

    @JsonProperty("isSystemCourse")
    private boolean systemCourse;

    private String authorDisplayName;
    private String bookSeries;
    private String subjectName;
    private Integer gradeLevel;
    private Long enrollmentId;
    private Instant expiresAt;
    private StudentCourseProgressDTO progress;
    private Long lastAccessedLessonId;
    private Long resumeLessonId;
    private List<ChapterItem> chapters;
    private List<AssessmentItem> courseExams;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class ChapterItem {

        private Long id;
        private String title;
        private Integer orderIndex;
        private long completedLessons;
        private long totalLessons;
        private List<LessonItem> lessons;
        private List<AssessmentItem> exams;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class LessonItem {

        private Long id;
        private String title;
        private String description;
        private Integer orderIndex;
        private String status;
        private Instant completedAt;
        private List<String> availableTabs;
        private List<MaterialItem> theoryMaterials;
        private VideoItem video;
        private List<MaterialItem> supplementalMaterials;
        private List<AssessmentItem> practices;
        private List<AssessmentItem> exams;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class MaterialItem {

        private Long id;
        private String title;
        private String fileType;
        private String mimeType;
        private Integer orderIndex;
        private Long fileSizeBytes;
        private Integer pageCount;
        private boolean canSavePosition;
        private String contentRevision;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class VideoItem {

        private String title;
        private Integer durationSeconds;
        private String contentRevision;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AssessmentItem {

        private Long id;
        private String title;
        private String assessmentType;
        private long questionCount;
        private Integer durationMinutes;
        private BigDecimal passScore;
        private Integer maxAttempts;
        private Instant opensAt;
        private Instant closesAt;
    }
}
