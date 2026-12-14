package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.service.dto.StudentPracticeDTO;
import com.lumi.service.impl.StudentCourseServiceImpl;
import com.lumi.service.impl.StudentPracticeServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class StudentPracticeExamAccessTest {

    @Mock
    UserRepository users;

    @Mock
    CourseRepository courses;

    @Mock
    CourseEnrollmentRepository enrollments;

    @Mock
    LessonRepository lessons;

    @Mock
    LessonProgressRepository progress;

    @Mock
    ChapterRepository chapters;

    @Mock
    CourseMaterialRepository materials;

    @Mock
    ExamRepository exams;

    @Mock
    ExamQuestionRepository examQuestions;

    @Mock
    ExamAttemptRepository attempts;

    @Mock
    ExamAnswerRepository answers;

    @Mock
    QuestionOptionRepository options;

    @Mock
    QuestionRepository questions;

    @Mock
    QuestionKnowledgeLinkRepository questionKnowledgeLinks;

    @Mock
    StudentKnowledgeProgressRepository studentKnowledgeProgress;

    @Mock
    KnowledgeEdgeRepository knowledgeEdges;

    @Mock
    CourseOrderRepository orders;

    @Mock
    StudentCourseService studentCourseService;

    StudentCourseServiceImpl courseService;
    StudentPracticeServiceImpl practiceService;

    Exam exam;
    Course course;
    CourseEnrollment enrollment;

    @BeforeEach
    void setUp() {
        courseService = new StudentCourseServiceImpl(
            users,
            courses,
            enrollments,
            lessons,
            progress,
            null,
            chapters,
            materials,
            orders,
            exams,
            examQuestions
        );
        practiceService = new StudentPracticeServiceImpl(
            studentCourseService,
            exams,
            examQuestions,
            attempts,
            answers,
            options,
            questions,
            questionKnowledgeLinks,
            studentKnowledgeProgress,
            knowledgeEdges
        );
        User student = new User();
        student.setId(1L);
        student.setLogin("student");
        student.setActivated(true);
        student.setAuthorities(Set.of(new Authority().name("ROLE_STUDENT")));
        course = new Course().id(2L).status(RecordStatus.ACTIVE).isDeleted(false);
        Chapter chapter = new Chapter().id(3L).course(course);
        Lesson lesson = new Lesson().id(4L).chapter(chapter).status(RecordStatus.ACTIVE);
        enrollment = new CourseEnrollment()
            .id(5L)
            .student(student)
            .course(course)
            .status("ACTIVE")
            .expiresAt(Instant.now().plusSeconds(3600));
        enrollment.setAccessSource("FREE");
        exam = new Exam().id(6L).course(course).chapter(chapter).lesson(lesson).assessmentType("LESSON_QUIZ").status(RecordStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        lenient().when(users.findOneWithAuthoritiesByLogin("student")).thenReturn(Optional.of(student));
        lenient().when(courses.findOneWithEagerRelationships(2L)).thenReturn(Optional.of(course));
        lenient().when(enrollments.findByStudentIdAndCourseId(1L, 2L)).thenReturn(Optional.of(enrollment));
        lenient().when(studentCourseService.getAuthorizedStudentForPractice(2L, 4L)).thenReturn(student);
        lenient().when(exams.findById(6L)).thenReturn(Optional.of(exam));
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void practiceOverviewCannotOpenCourseExam() {
        assertNotFound(() -> practiceService.getPracticeOverview(2L, 4L, 6L));
        verifyNoInteractions(attempts, answers, questions);
    }

    @Test
    void practiceCheckCannotRevealCourseExamAnswer() {
        assertNotFound(() -> practiceService.checkQuestion(2L, 4L, 6L, 7L, 8L, new StudentPracticeDTO.CheckQuestionRequest()));
        verifyNoInteractions(attempts, answers, questions);
    }

    @Test
    void realPublishedPracticeStillOpens() {
        exam.setAssessmentType("PRACTICE");
        assertThat(practiceService.getPracticeOverview(2L, 4L, 6L).getExamId()).isEqualTo(6L);
    }

    @Test
    void practiceCheckCannotUseUnrelatedExamQuestionId() {
        exam.setAssessmentType("PRACTICE");
        User student = new User();
        student.setId(1L);
        when(attempts.findByIdForUpdate(7L)).thenReturn(Optional.of(new ExamAttempt().id(7L).exam(exam).student(student)));
        when(questions.findById(8L)).thenReturn(Optional.of(new Question().id(8L).content("Câu hỏi của đề khác")));
        assertNotFound(() -> practiceService.checkQuestion(2L, 4L, 6L, 7L, 8L, new StudentPracticeDTO.CheckQuestionRequest()));
        verifyNoInteractions(options, answers);
    }

    @Test
    void practiceCheckStillAcceptsItsOwnQuestion() {
        Question question = new Question().id(8L);
        prepareCheck(question, question);
        assertThat(
            practiceService
                .checkQuestion(2L, 4L, 6L, 7L, 8L, StudentPracticeDTO.CheckQuestionRequest.builder().optionId(71L).build())
                .isCorrect()
        ).isTrue();
    }

    @Test
    void practiceCheckStillAcceptsSimilarQuestionOfPresentedQuestion() {
        Question original = new Question().id(9L);
        prepareCheck(new Question().id(8L).previousQuestion(original), original);
        assertThat(
            practiceService
                .checkQuestion(2L, 4L, 6L, 7L, 8L, StudentPracticeDTO.CheckQuestionRequest.builder().optionId(71L).build())
                .isCorrect()
        ).isTrue();
    }

    private void prepareCheck(Question selected, Question presented) {
        exam.setAssessmentType("PRACTICE");
        User student = new User();
        student.setId(1L);
        when(attempts.findByIdForUpdate(7L)).thenReturn(Optional.of(new ExamAttempt().id(7L).exam(exam).student(student)));
        when(questions.findById(8L)).thenReturn(Optional.of(selected));
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(6L)).thenReturn(
            List.of(new ExamQuestion().question(presented).score(BigDecimal.ONE))
        );
        when(options.findByQuestionIdOrderByOrderIndexAsc(8L)).thenReturn(List.of(new QuestionOption().id(71L).isCorrect(true)));
    }

    @Test
    void lightweightAccessValidationDoesNotLoadCourseTree() {
        assertThatCode(() -> courseService.validateLearningAccess(2L)).doesNotThrowAnyException();
        verifyNoInteractions(chapters, lessons, materials, progress, exams, examQuestions, attempts, answers);
    }

    @Test
    void lightweightAccessValidationRejectsExpiredAndRevokedEnrollment() {
        enrollment.setExpiresAt(Instant.now().minusSeconds(1));
        assertForbidden(() -> courseService.validateLearningAccess(2L));
        enrollment.setExpiresAt(Instant.now().plusSeconds(3600));
        enrollment.setStatus("REVOKED");
        assertForbidden(() -> courseService.validateLearningAccess(2L));
    }

    @Test
    void lightweightAccessValidationRequiresPaidEntitlementForPurchasedAccess() {
        enrollment.setAccessSource("PURCHASE");
        assertForbidden(() -> courseService.validateLearningAccess(2L));
        verify(orders).findByStudentIdAndCourseIdAndOrderType(1L, 2L, "COURSE");
    }

    @Test
    void lightweightAccessValidationRejectsUnpublishedCourse() {
        course.setStatus(RecordStatus.HIDDEN);
        assertForbidden(() -> courseService.validateLearningAccess(2L));
    }

    private void assertForbidden(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, exception ->
            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN)
        );
    }

    private void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, exception ->
            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND)
        );
    }
}
