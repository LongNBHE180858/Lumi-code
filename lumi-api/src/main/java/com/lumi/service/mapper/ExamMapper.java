package com.lumi.service.mapper;

import com.lumi.domain.*;
import com.lumi.repository.ExamQuestionRepository;
import com.lumi.repository.QuestionKnowledgeLinkRepository;
import com.lumi.repository.QuestionOptionRepository;
import com.lumi.repository.QuestionRepository;
import com.lumi.service.dto.InstructorExamDTOs.*;
import com.lumi.service.dto.KnowledgeLinkRef;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ExamMapper {

    private final ExamQuestionRepository examQuestions;
    private final QuestionOptionRepository questionOptions;
    private final QuestionRepository questions;
    private final QuestionKnowledgeLinkRepository questionKnowledgeLinks;

    public ExamMapper(
        ExamQuestionRepository examQuestions,
        QuestionOptionRepository questionOptions,
        QuestionRepository questions,
        QuestionKnowledgeLinkRepository questionKnowledgeLinks
    ) {
        this.examQuestions = examQuestions;
        this.questionOptions = questionOptions;
        this.questions = questions;
        this.questionKnowledgeLinks = questionKnowledgeLinks;
    }

    public ExamSummaryDTO toSummaryDto(Exam exam) {
        List<ExamQuestion> eqList = examQuestions.findByExamIdOrderByOrderIndexAsc(exam.getId());
        return toSummaryDto(exam, eqList);
    }

    public ExamSummaryDTO toSummaryDto(Exam exam, List<ExamQuestion> eqList) {
        BigDecimal totalScore =
            eqList != null ? eqList.stream().map(ExamQuestion::getScore).reduce(BigDecimal.ZERO, BigDecimal::add) : BigDecimal.ZERO;
        int questionCount = eqList != null ? eqList.size() : 0;

        return new ExamSummaryDTO(
            exam.getId(),
            exam.getTitle(),
            exam.getAssessmentType(),
            exam.getDurationMinutes(),
            exam.getPassScore(),
            exam.getMaxAttempts(),
            exam.getShuffleQuestions(),
            exam.getVideoTriggerSeconds(),
            exam.getCourse() != null ? exam.getCourse().getId() : null,
            exam.getChapter() != null ? exam.getChapter().getId() : null,
            exam.getLesson() != null ? exam.getLesson().getId() : null,
            questionCount,
            totalScore,
            exam.getCreatedAt()
        );
    }

    public ExamDetailDTO toDetailDto(Exam exam) {
        List<ExamQuestion> eqList = examQuestions.findByExamIdOrderByOrderIndexAsc(exam.getId());
        List<QuestionDetailDTO> questionDTOs = new ArrayList<>();

        for (ExamQuestion eq : eqList) {
            Question q = eq.getQuestion();
            List<QuestionOption> options = questionOptions.findByQuestionIdOrderByOrderIndexAsc(q.getId());
            List<OptionDTO> optDTOs = options
                .stream()
                .map(o -> new OptionDTO(o.getId(), o.getContent(), o.getIsCorrect(), o.getOrderIndex()))
                .toList();

            List<QuestionDetailDTO> similarDTOs = new ArrayList<>();
            if (questions != null) {
                List<Question> similarQuestions = questions.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(q.getId());
                for (Question sq : similarQuestions) {
                    List<QuestionOption> sqOptions = questionOptions.findByQuestionIdOrderByOrderIndexAsc(sq.getId());
                    List<OptionDTO> sqOptDTOs = sqOptions
                        .stream()
                        .map(o -> new OptionDTO(o.getId(), o.getContent(), o.getIsCorrect(), o.getOrderIndex()))
                        .toList();
                    QuestionKnowledgeInfo sqInfo = toKnowledgeInfo(sq.getId());
                    similarDTOs.add(
                        new QuestionDetailDTO(
                            sq.getId(),
                            sq.getContent(),
                            sq.getType(),
                            sq.getDifficulty(),
                            sq.getExplanation(),
                            BigDecimal.ONE,
                            0,
                            sqOptDTOs,
                            List.of(),
                            sqInfo.primaryId(),
                            sqInfo.primaryTitle(),
                            sqInfo.ids(),
                            sqInfo.refs()
                        )
                    );
                }
            }

            QuestionKnowledgeInfo qInfo = toKnowledgeInfo(q.getId());

            questionDTOs.add(
                new QuestionDetailDTO(
                    q.getId(),
                    q.getContent(),
                    q.getType(),
                    q.getDifficulty(),
                    q.getExplanation(),
                    eq.getScore(),
                    eq.getOrderIndex(),
                    optDTOs,
                    similarDTOs,
                    qInfo.primaryId(),
                    qInfo.primaryTitle(),
                    qInfo.ids(),
                    qInfo.refs()
                )
            );
        }

        return toDetailDto(exam, questionDTOs);
    }

    public ExamDetailDTO toDetailDto(Exam exam, List<QuestionDetailDTO> questions) {
        return new ExamDetailDTO(
            exam.getId(),
            exam.getTitle(),
            exam.getAssessmentType(),
            exam.getDurationMinutes(),
            exam.getPassScore(),
            exam.getMaxAttempts(),
            exam.getShuffleQuestions(),
            exam.getVideoTriggerSeconds(),
            exam.getCourse() != null ? exam.getCourse().getId() : null,
            exam.getChapter() != null ? exam.getChapter().getId() : null,
            exam.getLesson() != null ? exam.getLesson().getId() : null,
            questions,
            exam.getCreatedAt()
        );
    }

    private record QuestionKnowledgeInfo(Long primaryId, String primaryTitle, List<Long> ids, List<KnowledgeLinkRef> refs) {}

    private QuestionKnowledgeInfo toKnowledgeInfo(Long questionId) {
        List<QuestionKnowledgeLink> links = questionKnowledgeLinks.findByQuestionIdOrderByIdAsc(questionId);
        if (links == null || links.isEmpty()) {
            return new QuestionKnowledgeInfo(null, null, List.of(), List.of());
        }
        Map<Long, KnowledgeLinkRef> unique = new LinkedHashMap<>();
        for (QuestionKnowledgeLink link : links) {
            if (link.getKnowledgeNode() != null && link.getKnowledgeNode().getId() != null) {
                unique.putIfAbsent(
                    link.getKnowledgeNode().getId(),
                    new KnowledgeLinkRef(link.getKnowledgeNode().getId(), link.getKnowledgeNode().getTitle())
                );
            }
        }
        if (unique.isEmpty()) {
            return new QuestionKnowledgeInfo(null, null, List.of(), List.of());
        }
        List<KnowledgeLinkRef> refs = List.copyOf(unique.values());
        List<Long> ids = refs.stream().map(KnowledgeLinkRef::id).toList();
        return new QuestionKnowledgeInfo(refs.get(0).id(), refs.get(0).title(), ids, refs);
    }
}
