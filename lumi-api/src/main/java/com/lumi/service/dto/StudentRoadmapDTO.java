package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.*;

public final class StudentRoadmapDTO {

    private StudentRoadmapDTO() {}

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class StudentOption {

        private Long studentId;
        private String login;
        private String displayName;
        private String email;
        private String relationshipType;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class SubjectOption {

        private Long id;
        private String name;
        private String description;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class RoadmapContextResponse {

        private String viewerRole;
        private StudentOption selectedStudent;
        private List<StudentOption> linkedStudents;
        private List<SubjectOption> subjects;
        private Long defaultSubjectId;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class TreeStats {

        private BigDecimal averageMastery;
        private BigDecimal deficitPercentage;
        private int practicedTagCount;
        private int totalTagCount;
        private int masteredTagCount;
        private int totalEvidenceCount;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class KnowledgeTagItem {

        private Long nodeId;
        private String code;
        private String title;
        private String description;
        private String type;
        private Integer orderIndex;
        private BigDecimal masteryScore;
        private BigDecimal bayesianMasteryScore;
        private BigDecimal deficitPercentage;
        private int evidenceCount;
        private Integer easyCount;
        private Integer mediumCount;
        private Integer hardCount;
        private BigDecimal easyCredit;
        private BigDecimal mediumCredit;
        private BigDecimal hardCredit;
        private String confidenceLevel;
        private List<Long> prerequisiteNodeIds;
        private List<String> prerequisiteTitles;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class ChapterNode {

        private Long chapterNodeId;
        private String code;
        private String title;
        private Integer orderIndex;
        private TreeStats stats;
        private List<KnowledgeTagItem> tags;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class SemesterNode {

        private int semester;
        private String label;
        private TreeStats stats;
        private List<ChapterNode> chapters;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class GradeNode {

        private Long gradeId;
        private int gradeLevel;
        private String gradeName;
        private TreeStats stats;
        private List<SemesterNode> semesters;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class RoadmapTreeResponse {

        private StudentOption student;
        private Long subjectId;
        private String subjectName;
        private TreeStats overallStats;
        private List<GradeNode> grades;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class RelatedLessonItem {

        private Long courseId;
        private String courseTitle;
        private boolean systemCourse;
        private Long lessonId;
        private String lessonTitle;
        private boolean enrolled;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class TagDetailResponse {

        private KnowledgeTagItem tag;
        private Integer gradeLevel;
        private Integer semester;
        private String chapterTitle;
        private List<RelatedLessonItem> relatedLessons;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AiRoadmapAnalysisRequest {

        private Long studentId;

        @NotNull
        private Long subjectId;

        private Integer gradeLevel;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AnalysisTagRef {

        private Long nodeId;
        private String nodeTitle;
        private Integer gradeLevel;
        private Integer semester;
        private BigDecimal masteryScore;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class RecommendedStep {

        private Integer priority;
        private Long nodeId;
        private String nodeTitle;
        private Long gradeId;
        private Integer gradeLevel;
        private Integer semester;
        private BigDecimal currentMastery;
        private String actionType;
        private String reason;
        private Long suggestedCourseId;
        private String suggestedCourseTitle;
        private Long suggestedLessonId;
        private String suggestedLessonTitle;
        private Boolean enrolled;
        private String courseMatchType;
        private Integer relatedCourseCount;

        public boolean isEnrolled() {
            return Boolean.TRUE.equals(this.enrolled);
        }
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class AiRoadmapAnalysisResponse {

        private Long analysisId;
        private Instant generatedAt;
        private Boolean aiPowered;
        private String modelName;
        private Long subjectId;
        private Integer gradeLevel;
        private String scopeTitle;
        private String overallSummary;
        private List<String> strengths;
        private List<String> weaknesses;
        private List<AnalysisTagRef> strengthTags;
        private List<AnalysisTagRef> weaknessTags;
        private List<RecommendedStep> recommendedSteps;

        public boolean isAiPowered() {
            return Boolean.TRUE.equals(this.aiPowered);
        }
    }
}
