package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.service.dto.StudentPracticeDTO;
import com.lumi.service.impl.StudentPracticeServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudentPracticeServiceTest {

    @Mock
    StudentCourseService studentCourseService;

    @Mock
    ExamRepository examRepository;

    @Mock
    ExamQuestionRepository examQuestionRepository;

    @Mock
    ExamAttemptRepository examAttemptRepository;

    @Mock
    ExamAnswerRepository examAnswerRepository;

    @Mock
    QuestionOptionRepository questionOptionRepository;

    @Mock
    QuestionRepository questionRepository;

    @Mock
    QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;

    @Mock
    StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;

    @Mock
    KnowledgeEdgeRepository knowledgeEdgeRepository;

    @InjectMocks
    StudentPracticeServiceImpl service;

    private User student;
    private Course course;
    private Chapter chapter;
    private Lesson lesson;
    private Exam exam;

    @BeforeEach
    void setup() {
        student = new User();
        student.setId(7L);
        student.setLogin("student1");

        course = new Course().id(1L).title("Toán 9");
        chapter = new Chapter().id(2L).course(course).title("Chương 1");
        lesson = new Lesson().id(3L).chapter(chapter).title("Bài 1");
        exam = new Exam()
            .id(50L)
            .course(course)
            .lesson(lesson)
            .title("Luyện tập 1")
            .assessmentType("PRACTICE")
            .status(RecordStatus.ACTIVE)
            .passScore(BigDecimal.valueOf(60))
            .isDeleted(false);

        lenient().when(studentCourseService.getAuthorizedStudentForPractice(1L, 3L)).thenReturn(student);
        lenient().when(examRepository.findById(50L)).thenReturn(Optional.of(exam));
        lenient().when(examAnswerRepository.findGradedLearningAnswersByStudentId(7L)).thenReturn(List.of());
        lenient().when(examAnswerRepository.findGradedAnswersByExamIdAndStudentId(50L, 7L)).thenReturn(List.of());
        lenient().when(questionKnowledgeLinkRepository.findByQuestionIdInOrderByIdAsc(anyCollection())).thenReturn(List.of());
    }

    @Test
    void getPracticeOverview_ReturnsSummaryAndLessonMastery() {
        ExamAttempt inProgress = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");
        ExamAttempt submitted = new ExamAttempt().id(99L).exam(exam).student(student).status("SUBMITTED").score(BigDecimal.valueOf(80));
        Question qEasy = new Question().id(10L).difficulty(1);
        Question qMed = new Question().id(11L).difficulty(3);
        List<ExamQuestion> eqs = List.of(new ExamQuestion().exam(exam).question(qEasy), new ExamQuestion().exam(exam).question(qMed));
        ExamAnswer a1 = new ExamAnswer()
            .attempt(submitted)
            .question(qEasy)
            .isCorrect(true)
            .updatedAt(Instant.parse("2026-11-30T08:00:00Z"));
        ExamAnswer a2 = new ExamAnswer()
            .attempt(submitted)
            .question(qMed)
            .isCorrect(false)
            .updatedAt(Instant.parse("2026-11-30T08:00:00Z"));

        when(examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(50L, 7L)).thenReturn(List.of(inProgress, submitted));
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(eqs);
        when(examAnswerRepository.findGradedAnswersByExamIdAndStudentId(50L, 7L)).thenReturn(List.of(a1, a2));

        StudentPracticeDTO.Overview overview = service.getPracticeOverview(1L, 3L, 50L);

        assertThat(overview.getExamId()).isEqualTo(50L);
        assertThat(overview.getQuestionCount()).isEqualTo(2);
        assertThat(overview.getUsedAttempts()).isEqualTo(2);
        assertThat(overview.getInProgressAttemptId()).isEqualTo(100L);
        assertThat(overview.getLastAttempt()).isNotNull();
        assertThat(overview.getLastAttempt().getPassed()).isTrue();
        // Easy 1/1 (50) + Medium 0/1 (0) over (50 + 35 = 85) => 50 / 85 * 100 = 58.82%
        assertThat(overview.getLessonMastery()).isNotNull();
        assertThat(overview.getLessonMastery().getAnsweredQuestions()).isEqualTo(2);
        assertThat(overview.getLessonMastery().getMasteryScore()).isEqualByComparingTo("58.82");
    }

    @Test
    void checkQuestion_MultipleKnowledgeNodes_UpdatesProgressAndPropagatesParent() {
        ExamAttempt attempt = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");
        Question question = new Question().id(200L).content("Câu hỏi").difficulty(1).explanation("Giải thích");
        QuestionOption wrongOpt = new QuestionOption().id(1001L).content("Sai").isCorrect(false);
        QuestionOption rightOpt = new QuestionOption().id(1002L).content("Đúng").isCorrect(true);

        when(examAttemptRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(attempt));
        when(questionRepository.findById(200L)).thenReturn(Optional.of(question));
        when(questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(200L)).thenReturn(List.of(wrongOpt, rightOpt));
        when(examAnswerRepository.findByAttemptId(100L)).thenReturn(List.of());
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(
            List.of(new ExamQuestion().exam(exam).question(question))
        );
        when(questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(200L)).thenReturn(List.of());

        KnowledgeNode child1 = new KnowledgeNode().id(11L).title("Kiến thức 1");
        KnowledgeNode child2 = new KnowledgeNode().id(12L).title("Kiến thức 2");
        KnowledgeNode parent = new KnowledgeNode().id(1L).title("Chủ đề 1");

        QuestionKnowledgeLink l1 = new QuestionKnowledgeLink().question(question).knowledgeNode(child1).weight(BigDecimal.ONE);
        QuestionKnowledgeLink l2 = new QuestionKnowledgeLink().question(question).knowledgeNode(child2).weight(BigDecimal.ONE);
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(200L)).thenReturn(List.of(l1, l2));

        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 11L)).thenReturn(Optional.empty());
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 12L)).thenReturn(Optional.empty());
        when(studentKnowledgeProgressRepository.save(any(StudentKnowledgeProgress.class))).thenAnswer(inv -> inv.getArgument(0));

        KnowledgeEdge parentEdge = new KnowledgeEdge().fromNode(parent).toNode(child1).relationType("CONTAINS");
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(11L, "CONTAINS")).thenReturn(List.of(parentEdge));
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(12L, "CONTAINS")).thenReturn(List.of());
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(1L, "CONTAINS")).thenReturn(List.of());
        when(knowledgeEdgeRepository.findAllByFromNodeIdAndRelationType(1L, "CONTAINS")).thenReturn(List.of(parentEdge));

        StudentKnowledgeProgress childProgress = new StudentKnowledgeProgress()
            .student(student)
            .knowledgeNode(child1)
            .masteryScore(BigDecimal.ZERO)
            .bayesianMasteryScore(new BigDecimal("41.67"))
            .evidenceCount(1);
        when(studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(eq(7L), anyList())).thenReturn(
            List.of(childProgress)
        );
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 1L)).thenReturn(Optional.empty());

        StudentPracticeDTO.CheckQuestionRequest req = new StudentPracticeDTO.CheckQuestionRequest(1001L);
        StudentPracticeDTO.CheckQuestionResponse resp = service.checkQuestion(1L, 3L, 50L, 100L, 200L, req);

        assertThat(resp.isCorrect()).isFalse();
        assertThat(resp.getKnowledgeNodes()).hasSize(2);
        assertThat(resp.getKnowledgeNodeId()).isEqualTo(11L);
        assertThat(resp.getMasteryScore()).isEqualByComparingTo("0.00");
        // Bayes for 0/1: (0 + 2.5) / (1 + 5) = 2.5 / 6 = 41.67%
        assertThat(resp.getBayesianMasteryScore()).isEqualByComparingTo("41.67");
        assertThat(resp.getDeficitPercentage()).isEqualByComparingTo("100.00");
        verify(studentKnowledgeProgressRepository, times(3)).save(any(StudentKnowledgeProgress.class)); // 2 children + 1 parent
    }

    @Test
    void submitPractice_GradesAttemptUpdatesKnowledgeAndBuildsResultView() {
        ExamAttempt attempt = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");
        Question question = new Question().id(200L).content("Câu 1").difficulty(1);
        ExamQuestion eq = new ExamQuestion().exam(exam).question(question).score(BigDecimal.TEN);
        QuestionOption rightOpt = new QuestionOption().id(1002L).content("Đúng").isCorrect(true);
        KnowledgeNode kn = new KnowledgeNode().id(11L).title("Kiến thức 1");
        QuestionKnowledgeLink link = new QuestionKnowledgeLink().question(question).knowledgeNode(kn).weight(BigDecimal.ONE);

        when(examAttemptRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(attempt));
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(List.of(eq));
        List<ExamAnswer> persistedAnswers = new ArrayList<>();
        when(examAnswerRepository.findByAttemptId(100L)).thenAnswer(inv -> List.copyOf(persistedAnswers));
        when(examAnswerRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<ExamAnswer> saved = inv.getArgument(0);
            persistedAnswers.clear();
            persistedAnswers.addAll(saved);
            return saved;
        });
        when(questionOptionRepository.findById(1002L)).thenReturn(Optional.of(rightOpt));
        when(questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(200L)).thenReturn(List.of(rightOpt));
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(200L)).thenReturn(List.of(link));
        StudentKnowledgeProgress[] savedProgressHolder = new StudentKnowledgeProgress[1];
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 11L)).thenAnswer(inv ->
            Optional.ofNullable(savedProgressHolder[0])
        );
        when(studentKnowledgeProgressRepository.save(any(StudentKnowledgeProgress.class))).thenAnswer(inv -> {
            savedProgressHolder[0] = inv.getArgument(0);
            return savedProgressHolder[0];
        });
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(11L, "CONTAINS")).thenReturn(List.of());

        StudentPracticeDTO.SubmitRequest req = new StudentPracticeDTO.SubmitRequest(
            List.of(new StudentPracticeDTO.AnswerItem(200L, 1002L))
        );
        StudentPracticeDTO.ResultView result = service.submitPractice(1L, 3L, 50L, 100L, req);

        assertThat(result.getStatus()).isEqualTo("SUBMITTED");
        assertThat(result.getPassed()).isTrue();
        assertThat(result.getCorrectCount()).isEqualTo(1);
        assertThat(result.getScore()).isEqualByComparingTo("100.00");
        assertThat(result.getLessonMastery()).isNotNull();
        assertThat(result.getLessonMastery().getMasteryScore()).isEqualByComparingTo("100.00");
        assertThat(result.getKnowledgeSummary()).hasSize(1);
        assertThat(result.getKnowledgeSummary().get(0).getMasteryScore()).isEqualByComparingTo("100.00");
        // Bayes for 1/1: (1 + 2.5) / (1 + 5) = 3.5 / 6 = 58.33%
        assertThat(result.getKnowledgeSummary().get(0).getBayesianMasteryScore()).isEqualByComparingTo("58.33");
    }

    @Test
    void practiceDtos_KeepIsCorrectJsonPropertyName() throws Exception {
        var jsonMapper = new tools.jackson.databind.json.JsonMapper();
        String feedbackJson = jsonMapper.writeValueAsString(StudentPracticeDTO.AnswerFeedback.builder().isCorrect(true).build());
        String checkJson = jsonMapper.writeValueAsString(StudentPracticeDTO.CheckQuestionResponse.builder().isCorrect(true).build());
        String itemJson = jsonMapper.writeValueAsString(StudentPracticeDTO.QuestionFeedback.builder().isCorrect(true).build());

        assertThat(feedbackJson).contains("\"isCorrect\":true");
        assertThat(checkJson).contains("\"isCorrect\":true");
        assertThat(itemJson).contains("\"isCorrect\":true");
    }

    @Test
    void checkQuestion_SimilarQuestion_Recovers80PercentAndNoDoublePenaltyWhenWrong() {
        ExamAttempt attempt = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");
        Question mainQ = new Question().id(200L).content("Câu chính").difficulty(1);
        Question similarQ = new Question().id(201L).content("Câu tương tự").difficulty(1).previousQuestion(mainQ);
        QuestionOption wrongOpt = new QuestionOption().id(2001L).content("Sai").isCorrect(false);
        QuestionOption rightOpt = new QuestionOption().id(2002L).content("Đúng").isCorrect(true);

        ExamAnswer wrongMainAns = new ExamAnswer()
            .attempt(attempt)
            .question(mainQ)
            .isCorrect(false)
            .updatedAt(Instant.parse("2026-11-30T09:00:00Z"));
        KnowledgeNode kn = new KnowledgeNode().id(11L).title("Phương trình bậc nhất");
        QuestionKnowledgeLink parentLink = new QuestionKnowledgeLink().question(mainQ).knowledgeNode(kn).weight(BigDecimal.ONE);

        StudentKnowledgeProgress progress = new StudentKnowledgeProgress()
            .student(student)
            .knowledgeNode(kn)
            .masteryScore(BigDecimal.ZERO)
            .evidenceCount(1);

        when(examAttemptRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(attempt));
        when(questionRepository.findById(201L)).thenReturn(Optional.of(similarQ));
        when(questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(201L)).thenReturn(List.of(wrongOpt, rightOpt));
        when(examAnswerRepository.findByAttemptId(100L)).thenReturn(List.of(wrongMainAns));
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(
            List.of(new ExamQuestion().exam(exam).question(mainQ))
        );
        when(questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(201L)).thenReturn(List.of());
        lenient().when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(201L)).thenReturn(List.of());
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(200L)).thenReturn(List.of(parentLink));
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 11L)).thenReturn(Optional.of(progress));
        when(studentKnowledgeProgressRepository.save(any(StudentKnowledgeProgress.class))).thenAnswer(inv -> inv.getArgument(0));
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(11L, "CONTAINS")).thenReturn(List.of());

        // Case 1: wrong main -> right similar => cluster credit = 0.80 => masteryScore = 80.00%
        StudentPracticeDTO.CheckQuestionResponse recovered = service.checkQuestion(
            1L,
            3L,
            50L,
            100L,
            201L,
            new StudentPracticeDTO.CheckQuestionRequest(2002L)
        );
        assertThat(recovered.isCorrect()).isTrue();
        assertThat(recovered.getMasteryScore()).isEqualByComparingTo("80.00");
        assertThat(recovered.getDeficitPercentage()).isEqualByComparingTo("20.00");
        assertThat(recovered.getKnowledgeNodes().get(0).getEvidenceCount()).isEqualTo(1);

        // Case 2: wrong main -> wrong similar => cluster credit = 0.00, evidenceCount stays 1 (no double penalty)
        when(examAnswerRepository.findByAttemptId(100L)).thenReturn(List.of(wrongMainAns));
        StudentPracticeDTO.CheckQuestionResponse notDoublePenalized = service.checkQuestion(
            1L,
            3L,
            50L,
            100L,
            201L,
            new StudentPracticeDTO.CheckQuestionRequest(2001L)
        );
        assertThat(notDoublePenalized.isCorrect()).isFalse();
        assertThat(notDoublePenalized.getMasteryScore()).isEqualByComparingTo("0.00");
        assertThat(notDoublePenalized.getKnowledgeNodes().get(0).getEvidenceCount()).isEqualTo(1);
    }

    @Test
    void checkQuestion_Tiered50_35_15_AndBayesianSmoothing_MatchesFormulaAndOverwritesOnRetry() {
        KnowledgeNode kn = new KnowledgeNode().id(11L).title("Hàm số bậc nhất");
        ExamAttempt prevAttempt = new ExamAttempt().id(90L).exam(exam).student(student).status("SUBMITTED");
        ExamAttempt currentAttempt = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");

        List<ExamAnswer> historical = new ArrayList<>();
        List<QuestionKnowledgeLink> allLinks = new ArrayList<>();

        // 10 Easy (10/10 correct), 5 Medium (5/5 correct), 4 Hard (2/4 correct before checking 5th Hard wrong -> 2/5)
        long qIdSeq = 1000L;
        for (int i = 0; i < 10; i++) {
            Question q = new Question().id(qIdSeq++).difficulty(1);
            historical.add(
                new ExamAnswer().attempt(prevAttempt).question(q).isCorrect(true).updatedAt(Instant.parse("2026-11-29T10:00:00Z"))
            );
            allLinks.add(new QuestionKnowledgeLink().question(q).knowledgeNode(kn).weight(BigDecimal.ONE));
        }
        for (int i = 0; i < 5; i++) {
            Question q = new Question().id(qIdSeq++).difficulty(3);
            historical.add(
                new ExamAnswer().attempt(prevAttempt).question(q).isCorrect(true).updatedAt(Instant.parse("2026-11-29T10:00:00Z"))
            );
            allLinks.add(new QuestionKnowledgeLink().question(q).knowledgeNode(kn).weight(BigDecimal.ONE));
        }
        for (int i = 0; i < 4; i++) {
            Question q = new Question().id(qIdSeq++).difficulty(5);
            historical.add(
                new ExamAnswer()
                    .attempt(prevAttempt)
                    .question(q)
                    .isCorrect(i < 2)
                    .updatedAt(Instant.parse("2026-11-29T10:00:00Z"))
            );
            allLinks.add(new QuestionKnowledgeLink().question(q).knowledgeNode(kn).weight(BigDecimal.ONE));
        }

        Question fifthHard = new Question().id(2000L).content("Câu khó 5").difficulty(5);
        QuestionOption wrongOpt = new QuestionOption().id(3001L).content("Sai").isCorrect(false);
        QuestionOption rightOpt = new QuestionOption().id(3002L).content("Đúng").isCorrect(true);
        QuestionKnowledgeLink fifthLink = new QuestionKnowledgeLink().question(fifthHard).knowledgeNode(kn).weight(BigDecimal.ONE);
        allLinks.add(fifthLink);

        when(examAttemptRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(currentAttempt));
        when(questionRepository.findById(2000L)).thenReturn(Optional.of(fifthHard));
        when(questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(2000L)).thenReturn(List.of(wrongOpt, rightOpt));
        when(examAnswerRepository.findByAttemptId(100L)).thenReturn(List.of());
        when(examAnswerRepository.findGradedLearningAnswersByStudentId(7L)).thenReturn(historical);
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(
            List.of(new ExamQuestion().exam(exam).question(fifthHard))
        );
        when(questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(2000L)).thenReturn(List.of());
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(2000L)).thenReturn(List.of(fifthLink));
        when(questionKnowledgeLinkRepository.findByQuestionIdInOrderByIdAsc(anyCollection())).thenReturn(allLinks);
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 11L)).thenReturn(Optional.empty());
        when(studentKnowledgeProgressRepository.save(any(StudentKnowledgeProgress.class))).thenAnswer(inv -> inv.getArgument(0));
        when(knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(11L, "CONTAINS")).thenReturn(List.of());

        // Check 5th Hard wrong -> 10/10 Easy (50) + 5/5 Medium (35) + 2/5 Hard (6) = 91.00%
        // Bayes: 50*(12.5/15) + 35*(7.5/10) + 15*(4.5/10) = 41.67 + 26.25 + 6.75 = 74.67%
        StudentPracticeDTO.CheckQuestionResponse resp = service.checkQuestion(
            1L,
            3L,
            50L,
            100L,
            2000L,
            new StudentPracticeDTO.CheckQuestionRequest(3001L)
        );
        assertThat(resp.getMasteryScore()).isEqualByComparingTo("91.00");
        assertThat(resp.getBayesianMasteryScore()).isEqualByComparingTo("74.67");
        assertThat(resp.getKnowledgeNodes().get(0).getEvidenceCount()).isEqualTo(20);
        assertThat(resp.getKnowledgeNodes().get(0).getConfidenceLevel()).isEqualTo("HIGH");

        // Now simulate retry in Attempt 101 where student answers 5th Hard correctly -> overwrites 2000L to 1.0 -> 3/5 Hard (9) -> 94.00%
        ExamAttempt retryAttempt = new ExamAttempt().id(101L).exam(exam).student(student).status("IN_PROGRESS");
        historical.add(
            new ExamAnswer().attempt(currentAttempt).question(fifthHard).isCorrect(false).updatedAt(Instant.parse("2026-11-30T10:00:00Z"))
        );
        when(examAttemptRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(retryAttempt));
        when(examAnswerRepository.findByAttemptId(101L)).thenReturn(List.of());

        StudentPracticeDTO.CheckQuestionResponse retryResp = service.checkQuestion(
            1L,
            3L,
            50L,
            101L,
            2000L,
            new StudentPracticeDTO.CheckQuestionRequest(3002L)
        );
        assertThat(retryResp.getMasteryScore()).isEqualByComparingTo("94.00");
        assertThat(retryResp.getKnowledgeNodes().get(0).getEvidenceCount()).isEqualTo(20);
    }

    @Test
    void checkQuestion_SimilarQuestion_DoesNotPenalizeWhenMainWasCorrect() {
        ExamAttempt attempt = new ExamAttempt().id(100L).exam(exam).student(student).status("IN_PROGRESS");
        Question mainQ = new Question().id(200L).content("Câu chính").difficulty(1);
        Question similarQ = new Question().id(201L).content("Câu tương tự").difficulty(1).previousQuestion(mainQ);
        QuestionOption wrongOpt = new QuestionOption().id(2001L).content("Sai").isCorrect(false);
        QuestionOption rightOpt = new QuestionOption().id(2002L).content("Đúng").isCorrect(true);

        ExamAnswer rightMainAns = new ExamAnswer().attempt(attempt).question(mainQ).isCorrect(true);
        KnowledgeNode kn = new KnowledgeNode().id(11L).title("Phương trình bậc nhất");
        QuestionKnowledgeLink parentLink = new QuestionKnowledgeLink().question(mainQ).knowledgeNode(kn).weight(BigDecimal.ONE);

        StudentKnowledgeProgress progress = new StudentKnowledgeProgress()
            .student(student)
            .knowledgeNode(kn)
            .masteryScore(BigDecimal.valueOf(100.0))
            .evidenceCount(1);

        when(examAttemptRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(attempt));
        when(questionRepository.findById(201L)).thenReturn(Optional.of(similarQ));
        when(questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(201L)).thenReturn(List.of(wrongOpt, rightOpt));
        when(examAnswerRepository.findByAttemptId(100L)).thenReturn(List.of(rightMainAns));
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(50L)).thenReturn(
            List.of(new ExamQuestion().exam(exam).question(mainQ))
        );
        when(questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(201L)).thenReturn(List.of());
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(201L)).thenReturn(List.of());
        when(questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(200L)).thenReturn(List.of(parentLink));
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(7L, 11L)).thenReturn(Optional.of(progress));

        StudentPracticeDTO.CheckQuestionResponse resp = service.checkQuestion(
            1L,
            3L,
            50L,
            100L,
            201L,
            new StudentPracticeDTO.CheckQuestionRequest(2001L)
        );

        assertThat(resp.isCorrect()).isFalse();
        assertThat(resp.getMasteryScore()).isEqualByComparingTo("100.0");
        verify(studentKnowledgeProgressRepository, never()).save(any(StudentKnowledgeProgress.class));
    }
}
