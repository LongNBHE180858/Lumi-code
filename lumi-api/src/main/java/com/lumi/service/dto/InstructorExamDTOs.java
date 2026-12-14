package com.lumi.service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class InstructorExamDTOs {

    private InstructorExamDTOs() {}

    public record OptionInput(Long id, @NotBlank @Size(max = 2000) String content, @NotNull Boolean isCorrect, Integer orderIndex) {}

    public record OptionDTO(Long id, String content, Boolean isCorrect, Integer orderIndex) {}

    public record QuestionInput(
        Long id,
        @NotBlank String content,
        String type,
        Object difficulty,
        String explanation,
        @DecimalMin("0.0") BigDecimal score,
        Integer orderIndex,
        @NotEmpty List<@Valid OptionInput> options,
        List<QuestionInput> similarQuestions,
        Long knowledgeNodeId,
        List<Long> knowledgeNodeIds
    ) {
        public QuestionInput(
            Long id,
            String content,
            String type,
            Object difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionInput> options
        ) {
            this(id, content, type, difficulty, explanation, score, orderIndex, options, null, null, null);
        }

        public QuestionInput(
            Long id,
            String content,
            String type,
            Object difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionInput> options,
            List<QuestionInput> similarQuestions
        ) {
            this(id, content, type, difficulty, explanation, score, orderIndex, options, similarQuestions, null, null);
        }

        public QuestionInput(
            Long id,
            String content,
            String type,
            Object difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionInput> options,
            List<QuestionInput> similarQuestions,
            Long knowledgeNodeId
        ) {
            this(id, content, type, difficulty, explanation, score, orderIndex, options, similarQuestions, knowledgeNodeId, null);
        }

        public Integer getNumericDifficulty() {
            if (difficulty == null) return 3;
            if (difficulty instanceof Number n) {
                int val = n.intValue();
                return val >= 1 && val <= 5 ? val : 3;
            }
            String s = difficulty.toString().trim().toUpperCase();
            return switch (s) {
                case "EASY" -> 1;
                case "HARD" -> 5;
                case "1" -> 1;
                case "2" -> 2;
                case "3" -> 3;
                case "4" -> 4;
                case "5" -> 5;
                default -> 3;
            };
        }
    }

    public record QuestionDetailDTO(
        Long id,
        String content,
        String type,
        Integer difficulty,
        String explanation,
        BigDecimal score,
        Integer orderIndex,
        List<OptionDTO> options,
        List<QuestionDetailDTO> similarQuestions,
        Long knowledgeNodeId,
        String knowledgeNodeTitle,
        List<Long> knowledgeNodeIds,
        List<KnowledgeLinkRef> knowledgeNodes
    ) {
        public QuestionDetailDTO(
            Long id,
            String content,
            String type,
            Integer difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionDTO> options
        ) {
            this(id, content, type, difficulty, explanation, score, orderIndex, options, List.of(), null, null, List.of(), List.of());
        }

        public QuestionDetailDTO(
            Long id,
            String content,
            String type,
            Integer difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionDTO> options,
            List<QuestionDetailDTO> similarQuestions
        ) {
            this(
                id,
                content,
                type,
                difficulty,
                explanation,
                score,
                orderIndex,
                options,
                similarQuestions,
                null,
                null,
                List.of(),
                List.of()
            );
        }

        public QuestionDetailDTO(
            Long id,
            String content,
            String type,
            Integer difficulty,
            String explanation,
            BigDecimal score,
            Integer orderIndex,
            List<OptionDTO> options,
            List<QuestionDetailDTO> similarQuestions,
            Long knowledgeNodeId,
            String knowledgeNodeTitle
        ) {
            this(
                id,
                content,
                type,
                difficulty,
                explanation,
                score,
                orderIndex,
                options,
                similarQuestions,
                knowledgeNodeId,
                knowledgeNodeTitle,
                knowledgeNodeId != null ? List.of(knowledgeNodeId) : List.of(),
                knowledgeNodeId != null ? List.of(new KnowledgeLinkRef(knowledgeNodeId, knowledgeNodeTitle)) : List.of()
            );
        }
    }

    public record CreateExamInput(
        @NotBlank @Size(max = 255) String title,
        @Min(0) Integer durationMinutes,
        @DecimalMin("0.0") BigDecimal passScore,
        Integer maxAttempts,
        Boolean shuffleQuestions,
        BigDecimal videoTriggerSeconds
    ) {}

    public record UpdateExamInput(
        @NotBlank @Size(max = 255) String title,
        @Min(0) Integer durationMinutes,
        @DecimalMin("0.0") BigDecimal passScore,
        Integer maxAttempts,
        Boolean shuffleQuestions,
        BigDecimal videoTriggerSeconds
    ) {}

    public record ExamSummaryDTO(
        Long id,
        String title,
        String assessmentType,
        Integer durationMinutes,
        BigDecimal passScore,
        Integer maxAttempts,
        Boolean shuffleQuestions,
        BigDecimal videoTriggerSeconds,
        Long courseId,
        Long chapterId,
        Long lessonId,
        int totalQuestions,
        BigDecimal totalScore,
        Instant createdAt
    ) {}

    public record ExamDetailDTO(
        Long id,
        String title,
        String assessmentType,
        Integer durationMinutes,
        BigDecimal passScore,
        Integer maxAttempts,
        Boolean shuffleQuestions,
        BigDecimal videoTriggerSeconds,
        Long courseId,
        Long chapterId,
        Long lessonId,
        List<QuestionDetailDTO> questions,
        Instant createdAt
    ) {}
}
