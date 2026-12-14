package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ClassroomExamServiceTest {

    @Mock
    StudyClassRepository classes;

    @Mock
    ClassMemberRepository members;

    @Mock
    ClassMaterialRepository materials;

    @Mock
    UserRepository users;

    @Mock
    ExamRepository exams;

    @Mock
    ExamQuestionRepository examQuestions;

    @Mock
    QuestionRepository questions;

    @Mock
    QuestionOptionRepository options;

    @Mock
    ExamAttemptRepository attempts;

    @Mock
    ExamAnswerRepository answers;

    @Mock
    QuestionBankRepository questionBanks;

    @Mock
    QuestionKnowledgeLinkRepository questionKnowledgeLinks;

    @Mock
    MonitoringConsentService monitoringConsent;

    ClassroomExamService service;
    User teacher;
    User student;
    StudyClass studyClass;
    ClassMaterial lesson;
    Exam exam;

    @BeforeEach
    void setUp() {
        teacher = new User();
        teacher.setId(10L);
        teacher.setLogin("teacher");
        teacher.setActivated(true);
        student = new User();
        student.setId(11L);
        student.setLogin("student");
        student.setActivated(true);
        studyClass = new StudyClass().id(20L).instructor(teacher).isDeleted(false).status(com.lumi.domain.enumeration.RecordStatus.ACTIVE);
        lesson = new ClassMaterial().id(30L).studyClass(studyClass).status("PUBLISHED");
        exam = new Exam()
            .id(40L)
            .studyClass(studyClass)
            .classMaterial(lesson)
            .status(RecordStatus.ACTIVE)
            .title("Kiểm tra bài 1")
            .durationMinutes(15)
            .passScore(BigDecimal.valueOf(50))
            .maxAttempts(3)
            .resultReleaseMode("IMMEDIATE")
            .answerReleaseMode("AFTER_SUBMIT")
            .isDeleted(false);
        service = new ClassroomExamService(
            classes,
            members,
            materials,
            users,
            exams,
            examQuestions,
            questions,
            options,
            attempts,
            answers,
            questionBanks,
            questionKnowledgeLinks,
            new ExamAccessCodeService("test-access-code-key"),
            monitoringConsent
        );
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("teacher", "unused"));
        lenient().when(users.findOneByLogin("teacher")).thenReturn(Optional.of(teacher));
        lenient().when(users.findOneByLogin("student")).thenReturn(Optional.of(student));
        lenient().when(users.findForPurchaseAccess(11L)).thenReturn(Optional.of(student));
        lenient().when(classes.findById(20L)).thenReturn(Optional.of(studyClass));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void cannotCreateExamForLessonInAnotherClass() {
        ClassMaterial foreign = new ClassMaterial().id(31L).studyClass(new StudyClass().id(99L));
        when(materials.findById(31L)).thenReturn(Optional.of(foreign));
        var input = new ClassExamDTO.SaveExam(
            31L,
            "Đề",
            15,
            BigDecimal.valueOf(50),
            null,
            List.of(
                new ClassExamDTO.QuestionInput(
                    "Câu hỏi",
                    "Giải thích",
                    BigDecimal.ONE,
                    List.of(new ClassExamDTO.OptionInput("A"), new ClassExamDTO.OptionInput("B")),
                    0
                )
            )
        );

        assertThatThrownBy(() -> service.createExam(20L, input)).isInstanceOf(ResponseStatusException.class);
        verify(exams, never()).save(any());
    }

    @Test
    void startsAndResumesWithoutMonitoringWhenConsentIsMissing() {
        actAsStudent();
        exam.setAssessmentType("EXAM");
        when(exams.findByIdForUpdate(40L)).thenReturn(Optional.of(exam));
        when(attempts.save(any(ExamAttempt.class))).thenAnswer(invocation -> invocation.<ExamAttempt>getArgument(0).id(50L));

        var started = service.startAttempt(20L, 40L);
        assertThat(started.attemptId()).isEqualTo(50L);
        assertThat(started.monitoringEnabled()).isFalse();

        var saved = org.mockito.ArgumentCaptor.forClass(ExamAttempt.class);
        verify(attempts).save(saved.capture());
        assertThat(saved.getValue().getMonitoringStatus()).isEqualTo(ExamAttempt.MONITORING_DISABLED);
        when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(40L, 11L)).thenReturn(List.of(saved.getValue()));
        when(monitoringConsent.mayMonitor(11L)).thenReturn(true);

        assertThat(service.startAttempt(20L, 40L).monitoringEnabled()).isFalse();
    }

    void refusesStartingClassExamWhileCourseExamIsActive() {
        actAsStudent();
        when(exams.findByIdForUpdate(40L)).thenReturn(Optional.of(exam));
        when(attempts.existsOtherActiveExamAttempt(eq(11L), eq(40L), any())).thenReturn(true);
        assertThatThrownBy(() -> service.startAttempt(20L, 40L))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("bài kiểm tra khác");
        verify(users).findForPurchaseAccess(11L);
        verify(attempts, never()).save(any());
    }

    @Test
    void studentAttemptDoesNotExposeCorrectOption() {
        actAsStudent();
        exam.setAssessmentType("EXAM");
        when(monitoringConsent.mayMonitor(11L)).thenReturn(true);
        when(exams.findByIdForUpdate(40L)).thenReturn(Optional.of(exam));
        when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(40L, 11L)).thenReturn(List.of());
        when(attempts.save(any(ExamAttempt.class))).thenAnswer(invocation -> {
            ExamAttempt attempt = invocation.getArgument(0);
            attempt.setId(50L);
            return attempt;
        });
        Question question = new Question().id(60L).content("2 + 2 = ?");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(40L)).thenReturn(
            List.of(new ExamQuestion().question(question).score(BigDecimal.ONE).orderIndex(0))
        );
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(
            List.of(new QuestionOption().id(70L).content("4").isCorrect(true), new QuestionOption().id(71L).content("5").isCorrect(false))
        );

        var attempt = service.startAttempt(20L, 40L);

        assertThat(attempt.attemptId()).isEqualTo(50L);
        assertThat(attempt.monitoringEnabled()).isTrue();
        assertThat(attempt.questions()).hasSize(1);
        assertThat(attempt.questions().getFirst().options()).extracting(ClassExamDTO.Option::content).containsExactly("4", "5");
        assertThat(attempt.questions().getFirst().options().getFirst().toString()).doesNotContain("correct");
    }

    @Test
    void gradesSubmissionAndRecordsPerQuestionFeedback() {
        actAsStudent();
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        ExamAttempt attempt = new ExamAttempt()
            .id(50L)
            .exam(exam)
            .student(student)
            .status("IN_PROGRESS")
            .deadlineAt(Instant.now().plusSeconds(900));
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        Question question = new Question().id(60L).content("2 + 2 = ?").explanation("Hai cộng hai bằng bốn");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(40L)).thenReturn(
            List.of(new ExamQuestion().question(question).score(BigDecimal.valueOf(2)).orderIndex(0))
        );
        QuestionOption correct = new QuestionOption().id(70L).question(question).content("4").isCorrect(true);
        QuestionOption wrong = new QuestionOption().id(71L).question(question).content("5").isCorrect(false);
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(List.of(correct, wrong));
        List<ExamAnswer> saved = new ArrayList<>();
        when(answers.saveAll(any())).thenAnswer(invocation -> {
            List<ExamAnswer> graded = invocation.getArgument(0);
            saved.addAll(graded);
            return graded;
        });
        when(answers.findByAttemptId(50L)).thenAnswer(invocation -> saved);

        var result = service.submit(20L, 40L, 50L, new ClassExamDTO.SubmitExam(List.of(new ClassExamDTO.AnswerInput(60L, 71L))));

        assertThat(result.score()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.feedback()).hasSize(1);
        assertThat(result.feedback().getFirst().correct()).isEqualTo("4");
        assertThat(result.feedback().getFirst().options()).containsExactly("4", "5");
        assertThat(result.feedback().getFirst().isCorrect()).isFalse();
        assertThat(saved.getFirst().getIsCorrect()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo("SUBMITTED");
    }

    @Test
    void submitWithoutAnswersGradesTheSavedDraftAndReusesItsRow() {
        actAsStudent();
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        ExamAttempt attempt = new ExamAttempt()
            .id(50L)
            .exam(exam)
            .student(student)
            .status("IN_PROGRESS")
            .deadlineAt(Instant.now().plusSeconds(900));
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        Question question = new Question().id(60L).content("2 + 2 = ?");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(40L)).thenReturn(
            List.of(new ExamQuestion().question(question).score(BigDecimal.valueOf(2)).orderIndex(0))
        );
        QuestionOption correct = new QuestionOption().id(70L).question(question).content("4").isCorrect(true);
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(List.of(correct));
        ExamAnswer draft = new ExamAnswer().id(80L).attempt(attempt).question(question).option(correct).rowVersion(0L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(draft));

        ClassExamDTO.Result result = service.submit(20L, 40L, 50L, null);

        assertThat(result.score()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(draft.getIsCorrect()).isTrue();
        assertThat(draft.getScore()).isEqualByComparingTo(BigDecimal.valueOf(2));
        verify(answers).saveAll(
            argThat(rows -> {
                List<ExamAnswer> graded = new ArrayList<>();
                rows.forEach(graded::add);
                return graded.size() == 1 && graded.getFirst() == draft;
            })
        );
    }

    @Test
    void expiredSubmissionUsesSavedAnswersAndHidesUnreleasedResult() {
        actAsStudent();
        exam.setResultReleaseMode("AFTER_CLOSE");
        exam.setAnswerReleaseMode("NEVER");
        exam.setClosesAt(Instant.now().plusSeconds(3600));
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        ExamAttempt attempt = new ExamAttempt()
            .id(50L)
            .exam(exam)
            .student(student)
            .status("IN_PROGRESS")
            .deadlineAt(Instant.now().minusSeconds(1));
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        Question question = new Question().id(60L).content("2 + 2 = ?");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(40L)).thenReturn(
            List.of(new ExamQuestion().question(question).score(BigDecimal.ONE).orderIndex(0))
        );
        QuestionOption correct = new QuestionOption().id(70L).question(question).content("4").isCorrect(true);
        ExamAnswer draft = new ExamAnswer().id(80L).attempt(attempt).question(question).option(correct).rowVersion(0L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(draft));
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(List.of(correct));

        ClassExamDTO.Result result = service.submit(
            20L,
            40L,
            50L,
            new ClassExamDTO.SubmitExam(List.of(new ClassExamDTO.AnswerInput(60L, null)))
        );

        assertThat(attempt.getStatus()).isEqualTo("AUTO_SUBMITTED");
        assertThat(attempt.getScore()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(result.score()).isNull();
        assertThat(result.passed()).isNull();
        assertThat(result.feedback()).isEmpty();
        verify(answers, times(1)).findByAttemptId(50L);
    }

    @Test
    void cannotReplaceQuestionsAfterStudentStartedExam() {
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        when(attempts.existsByExamId(40L)).thenReturn(true);
        var replacement = new ClassExamDTO.QuestionInput(
            "Câu mới",
            "",
            BigDecimal.ONE,
            List.of(new ClassExamDTO.OptionInput("A"), new ClassExamDTO.OptionInput("B")),
            0
        );
        var input = new ClassExamDTO.UpdateExam(
            "Đề",
            15,
            BigDecimal.valueOf(50),
            null,
            "ACTIVE",
            List.of(replacement),
            "EXAM",
            3,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            Instant.now(),
            Instant.now().plusSeconds(3600)
        );

        assertThatThrownBy(() -> service.updateExam(20L, 40L, input)).isInstanceOf(ResponseStatusException.class);
        verify(examQuestions, never()).deleteAll(any());
    }

    @Test
    void changesOnlyStatusForLegacyExamWithoutOpeningDates() {
        exam.setVersion(1L);
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        when(exams.save(exam)).thenReturn(exam);

        var result = service.updateStatus(20L, 40L, new ClassExamDTO.UpdateStatus("ARCHIVED"));

        assertThat(result.status()).isEqualTo("ARCHIVED");
        assertThat(exam.getOpensAt()).isNull();
        assertThat(exam.getClosesAt()).isNull();
        assertThat(exam.getVersion()).isEqualTo(2L);
    }

    @Test
    void matrixExamPersistsOpeningAndClosingTimes() {
        Instant opensAt = Instant.now().plusSeconds(60);
        Instant closesAt = opensAt.plusSeconds(3600);
        when(questionBanks.findById(5L)).thenReturn(Optional.of(new QuestionBank().id(5L).instructor(teacher)));
        when(questions.findById(60L)).thenReturn(Optional.of(new Question().id(60L).isDeleted(false).bank(new QuestionBank().id(5L))));
        when(exams.saveAndFlush(any(Exam.class))).thenAnswer(invocation -> {
            Exam saved = invocation.getArgument(0);
            saved.setId(40L);
            return saved;
        });
        var input = new ClassExamDTO.CreateFromMatrixRequest(
            "Đề ma trận",
            15,
            BigDecimal.valueOf(50),
            null,
            null,
            5L,
            List.of(60L),
            BigDecimal.ONE,
            "EXAM",
            1,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            opensAt,
            closesAt
        );

        var result = service.createExamFromMatrix(20L, input);

        assertThat(result.opensAt()).isEqualTo(opensAt);
        assertThat(result.closesAt()).isEqualTo(closesAt);
        assertThat(result.maxAttempts()).isEqualTo(1);
    }

    @Test
    void matrixExamAllowsUnlimitedAttempts() {
        Instant opensAt = Instant.now().plusSeconds(60);
        Instant closesAt = opensAt.plusSeconds(3600);
        when(questionBanks.findById(5L)).thenReturn(Optional.of(new QuestionBank().id(5L).instructor(teacher)));
        when(questions.findById(60L)).thenReturn(Optional.of(new Question().id(60L).isDeleted(false).bank(new QuestionBank().id(5L))));
        when(exams.saveAndFlush(any(Exam.class))).thenAnswer(invocation -> {
            Exam saved = invocation.getArgument(0);
            saved.setId(40L);
            return saved;
        });
        var input = new ClassExamDTO.CreateFromMatrixRequest(
            "Đề không giới hạn lượt",
            15,
            BigDecimal.valueOf(50),
            null,
            null,
            5L,
            List.of(60L),
            BigDecimal.ONE,
            "EXAM",
            null,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            opensAt,
            closesAt
        );

        var result = service.createExamFromMatrix(20L, input);

        assertThat(result.maxAttempts()).isNull();
    }

    @Test
    void listsAnUnfinishedLastAttemptAsResumable() {
        actAsStudent();
        exam.setMaxAttempts(1);
        ExamAttempt unfinished = new ExamAttempt()
            .id(50L)
            .exam(exam)
            .student(student)
            .status("IN_PROGRESS")
            .deadlineAt(Instant.now().plusSeconds(600));
        when(exams.findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(20L)).thenReturn(List.of(exam));
        when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(40L, 11L)).thenReturn(List.of(unfinished));

        var result = service.studentExams(20L).getFirst();

        assertThat(result.status()).isEqualTo("AVAILABLE");
        assertThat(result.inProgressAttemptId()).isEqualTo(50L);
        assertThat(result.remainingAttempts()).isZero();
    }

    @Test
    void draftExamCannotBypassApprovalThroughStatusOrUpdate() {
        exam.setStatus(RecordStatus.DRAFT);
        when(exams.findById(40L)).thenReturn(Optional.of(exam));
        assertThatThrownBy(() -> service.updateStatus(20L, 40L, new ClassExamDTO.UpdateStatus("ACTIVE"))).hasMessageContaining("nháp");
        var update = new ClassExamDTO.UpdateExam(
            "Đề",
            15,
            BigDecimal.valueOf(50),
            null,
            "ACTIVE",
            null,
            "EXAM",
            1,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            Instant.now(),
            Instant.now().plusSeconds(600)
        );
        assertThatThrownBy(() -> service.updateExam(20L, 40L, update)).hasMessageContaining("nháp");
        assertThat(exam.getStatus()).isEqualTo(RecordStatus.DRAFT);
        verify(exams, never()).save(any());
    }

    @Test
    void draftExamIsHiddenFromStudentsAndProgress() {
        exam.setStatus(RecordStatus.DRAFT);
        lenient().when(exams.findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(20L)).thenReturn(List.of(exam));
        assertThat(service.progress(20L).totalExams()).isZero();

        actAsStudent();
        when(exams.findByIdForUpdate(40L)).thenReturn(Optional.of(exam));
        assertThat(service.studentExams(20L)).isEmpty();
        assertThatThrownBy(() -> service.startAttempt(20L, 40L)).isInstanceOf(ResponseStatusException.class);
        verify(attempts, never()).save(any());
    }

    private void actAsStudent() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        when(members.findByStudyClassIdAndStudentId(20L, 11L)).thenReturn(
            Optional.of(new ClassMember().studyClass(studyClass).student(student).status("ACTIVE"))
        );
    }
}
