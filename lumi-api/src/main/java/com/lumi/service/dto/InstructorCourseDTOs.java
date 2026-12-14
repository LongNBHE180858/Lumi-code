package com.lumi.service.dto;

import com.lumi.domain.enumeration.AccessDurationUnit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Request DTOs intentionally exclude ownership, lifecycle and storage URLs. */
public final class InstructorCourseDTOs {

    private InstructorCourseDTOs() {}

    public record CreateDraft(@Size(max = 255) String title, Boolean isSystemCourse) {
        public CreateDraft(String title) {
            this(title, false);
        }
    }

    public record WithdrawReview(@NotNull @Min(0) Long version) {}

    public record PublishSystemCourse(@NotNull @Min(0) Long version) {}

    public record ManageCourse(
        Long id,
        Long version,
        String title,
        SubjectDTO subject,
        GradeDTO grade,
        Integer semester,
        String bookSeries,
        com.lumi.domain.enumeration.RecordStatus status,
        BigDecimal price,
        Integer accessDurationValue,
        String accessDurationUnit,
        Instant updatedAt,
        String thumbnailUrl,
        long chapterCount,
        long lessonCount,
        long videoCount,
        long totalDurationSeconds,
        double totalDurationHours,
        Boolean isSystemCourse
    ) {
        public ManageCourse(
            Long id,
            Long version,
            String title,
            SubjectDTO subject,
            GradeDTO grade,
            String bookSeries,
            com.lumi.domain.enumeration.RecordStatus status,
            BigDecimal price,
            Integer accessDurationValue,
            String accessDurationUnit,
            Instant updatedAt,
            String thumbnailUrl,
            long chapterCount,
            long lessonCount,
            long videoCount,
            long totalDurationSeconds,
            double totalDurationHours,
            Boolean isSystemCourse
        ) {
            this(
                id,
                version,
                title,
                subject,
                grade,
                null,
                bookSeries,
                status,
                price,
                accessDurationValue,
                accessDurationUnit,
                updatedAt,
                thumbnailUrl,
                chapterCount,
                lessonCount,
                videoCount,
                totalDurationSeconds,
                totalDurationHours,
                isSystemCourse
            );
        }

        public ManageCourse(
            Long id,
            Long version,
            String title,
            SubjectDTO subject,
            GradeDTO grade,
            String bookSeries,
            com.lumi.domain.enumeration.RecordStatus status,
            BigDecimal price,
            Integer accessDurationValue,
            String accessDurationUnit,
            Instant updatedAt,
            String thumbnailUrl,
            long chapterCount,
            long lessonCount,
            long videoCount,
            long totalDurationSeconds,
            double totalDurationHours
        ) {
            this(
                id,
                version,
                title,
                subject,
                grade,
                null,
                bookSeries,
                status,
                price,
                accessDurationValue,
                accessDurationUnit,
                updatedAt,
                thumbnailUrl,
                chapterCount,
                lessonCount,
                videoCount,
                totalDurationSeconds,
                totalDurationHours,
                false
            );
        }
    }

    public record BasicInfo(
        @NotNull @Min(0) Long version,
        @NotBlank @Size(max = 255) String title,
        Long subjectId,
        Long gradeId,
        Integer semester,
        @Size(max = 100) String bookSeries,
        @Size(max = 1000) String shortDescription,
        @Size(max = 5000) String description,
        @Size(max = 1000) String targetAudience,
        @Size(max = 1000) String prerequisites,
        List<@NotBlank String> learningObjectives
    ) {
        public BasicInfo(
            Long version,
            String title,
            Long subjectId,
            Long gradeId,
            String bookSeries,
            String shortDescription,
            String description,
            String targetAudience,
            String prerequisites,
            List<String> learningObjectives
        ) {
            this(
                version,
                title,
                subjectId,
                gradeId,
                null,
                bookSeries,
                shortDescription,
                description,
                targetAudience,
                prerequisites,
                learningObjectives
            );
        }
    }

    public record ChapterInput(
        @NotNull @Min(0) Long version,
        @NotBlank @Size(max = 255) String title,
        Long knowledgeNodeId,
        List<Long> knowledgeNodeIds
    ) {
        public ChapterInput(Long version, String title) {
            this(version, title, null, null);
        }

        public ChapterInput(Long version, String title, Long knowledgeNodeId) {
            this(version, title, knowledgeNodeId, null);
        }
    }

    /** VND, one-time payment; zero means free. Duration uses calendar units. */
    public record Pricing(
        @NotNull @Min(0) Long version,
        @NotNull @DecimalMin("0") @Digits(integer = 19, fraction = 0) BigDecimal price,
        @NotNull @Min(1) Integer accessDurationValue,
        @NotNull AccessDurationUnit accessDurationUnit
    ) {}

    public record LessonInput(
        @NotNull @Min(0) Long version,
        @NotBlank @Size(max = 255) String title,
        String description,
        @NotNull Boolean isPreview,
        Long knowledgeNodeId,
        List<Long> knowledgeNodeIds
    ) {
        public LessonInput(Long version, String title, String description, Boolean isPreview) {
            this(version, title, description, isPreview, null, null);
        }

        public LessonInput(Long version, String title, String description, Boolean isPreview, Long knowledgeNodeId) {
            this(version, title, description, isPreview, knowledgeNodeId, null);
        }
    }

    public record SgkLessonOption(Long knowledgeNodeId, String title, Integer orderIndex) {}

    public record SgkChapterOption(Long knowledgeNodeId, String title, Integer semester, List<SgkLessonOption> lessons) {}

    public record ChapterOrder(@NotNull Long id, @NotNull List<@NotNull Long> lessonIds) {}

    public record MoveLesson(@NotNull @Min(0) Long version, @NotNull Long chapterId, @NotBlank @Size(max = 255) String title) {}

    public record VideoDuration(@NotNull @Min(0) Long version, @NotNull @Min(0) Integer durationSeconds) {}

    public record CurriculumOrder(@NotNull @Min(0) Long version, @NotNull List<@NotNull @Valid ChapterOrder> chapters) {}

    public record MaterialInput(@NotNull @Min(0) Long version, @Size(max = 255) String displayName) {}

    public record MaterialSummaryInput(@NotNull @Min(0) Long version, String summary) {}

    public record MaterialOrder(@NotNull @Min(0) Long version, @NotNull List<@NotNull Long> materialIds) {}

    public record LessonNode(LessonDTO lesson, List<CourseMaterialDTO> materials) {}

    public record ChapterNode(ChapterDTO chapter, List<LessonNode> lessons) {}

    public record SubmitReview(
        @NotNull @Min(0) Long version,
        @Size(max = 5000) String note,
        @NotNull @AssertTrue Boolean confirmedRights
    ) {}

    public record ReviewCheck(String code, String tab, String label, boolean required, boolean complete) {}

    public record ReviewSummary(
        Long id,
        String status,
        Long courseVersion,
        String submissionNote,
        Instant rightsConfirmedAt,
        Instant submittedAt,
        Instant reviewedAt,
        String reviewerFeedback
    ) {}

    public record ReviewState(
        Long version,
        boolean canSubmit,
        List<ReviewCheck> checks,
        ReviewSummary request,
        String taxVerificationStatus,
        String taxRejectionReason
    ) {
        public ReviewState(Long version, boolean canSubmit, List<ReviewCheck> checks, ReviewSummary request) {
            this(version, canSubmit, checks, request, null, null);
        }
    }

    public record Builder(
        CourseDTO course,
        List<ChapterNode> chapters,
        int totalLessons,
        int totalMaterials,
        int totalVideos,
        ReviewState review
    ) {
        public Builder(CourseDTO course, List<ChapterNode> chapters, int totalLessons, int totalMaterials, int totalVideos) {
            this(course, chapters, totalLessons, totalMaterials, totalVideos, null);
        }
    }
}
