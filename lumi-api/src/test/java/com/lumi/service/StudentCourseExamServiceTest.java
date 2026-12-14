package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.service.dto.StudentCourseExamAnswerRequestDTO;
import com.lumi.service.dto.StudentCourseExamSubmitRequestDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO.*;
import com.lumi.service.impl.CourseExamSubmissionService;
import com.lumi.service.impl.StudentCourseExamServiceImpl;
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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(MockitoExtension.class)
class StudentCourseExamServiceTest {

    @Mock
    StudentCourseService learningService;

    @Mock
    UserRepository users;

    @Mock
    CourseRepository courses;

    @Mock
    ExamRepository exams;

    @Mock
    ExamAttemptRepository attempts;

    @Mock
    ExamQuestionRepository examQuestions;

    @Mock
    QuestionOptionRepository options;

    @Mock
    ExamAnswerRepository answers;

    @Mock
    QuestionRepository questionRepository;

    StudentCourseExamServiceImpl service;
    CourseExamSubmissionService submissionService;
    User student;
    Course course;
    Chapter chapter;
    Lesson lesson;
    Exam exam;
    Question question;
    StudentCourseLearningResponseDTO learning;
    List<ExamAttempt> savedAttempts;
    final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() {
        student = new User();
        student.setId(10L);
        student.setLogin("student");
        student.setActivated(true);
        student.setAuthorities(Set.of(new Authority().name("ROLE_STUDENT")));
        course = new Course().id(20L).status(RecordStatus.ACTIVE);
        chapter = new Chapter().id(21L).course(course);
        lesson = new Lesson().id(22L).chapter(chapter).status(RecordStatus.ACTIVE);
        exam = new Exam()
            .id(30L)
            .course(course)
            .title("Kiểm tra Toán")
            .assessmentType("EXAM")
            .status(RecordStatus.ACTIVE)
            .isDeleted(false)
            .durationMinutes(15)
            .passScore(BigDecimal.valueOf(60))
            .maxAttempts(2)
            .version(1L)
            .securityConfig("{}")
            .resultReleaseMode("ON_SUBMIT")
            .answerReleaseMode("ON_SUBMIT");
        question = new Question().id(40L).content("1 + 1 = ?").type("MCQ").isDeleted(false).explanation("Giải thích bí mật");
        learning = StudentCourseLearningResponseDTO.builder()
            .courseId(20L)
            .chapters(
                List.of(
                    ChapterItem.builder()
                        .id(21L)
                        .lessons(List.of(LessonItem.builder().id(22L).build()))
                        .build()
                )
            )
            .build();
        savedAttempts = new ArrayList<>();
        lenient()
            .when(answers.findByAttemptIdIn(anyList()))
            .thenAnswer(call -> {
                List<Long> ids = call.getArgument(0);
                return ids
                    .stream()
                    .flatMap(id -> answers.findByAttemptId(id).stream())
                    .toList();
            });
        submissionService = spy(new CourseExamSubmissionService(attempts, answers, mapper));
        service = new StudentCourseExamServiceImpl(
            learningService,
            users,
            courses,
            exams,
            attempts,
            examQuestions,
            options,
            answers,
            questionRepository,
            mapper,
            submissionService
        );
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        lenient().when(users.findOneWithAuthoritiesByLogin("student")).thenReturn(Optional.of(student));
        lenient().when(users.findForPurchaseAccess(10L)).thenReturn(Optional.of(student));
        lenient().when(courses.findForBuilderUpdate(20L)).thenReturn(Optional.of(course));
        lenient().when(learningService.getLearning(20L)).thenReturn(learning);
        lenient().when(exams.findById(30L)).thenReturn(Optional.of(exam));
        lenient().when(exams.findByIdForUpdate(30L)).thenReturn(Optional.of(exam));
        lenient()
            .when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(30L, 10L))
            .thenAnswer(call -> List.copyOf(savedAttempts));
        lenient().when(examQuestions.countByExamId(30L)).thenReturn(1L);
        lenient()
            .when(examQuestions.findByExamIdOrderByOrderIndexAsc(30L))
            .thenReturn(List.of(new ExamQuestion().question(question).score(BigDecimal.ONE).orderIndex(0)));
        lenient()
            .when(options.findByQuestionIdOrderByOrderIndexAsc(40L))
            .thenReturn(
                List.of(
                    new QuestionOption().id(41L).question(question).content("2").isCorrect(true),
                    new QuestionOption().id(42L).question(question).content("3").isCorrect(false)
                )
            );
        lenient()
            .when(attempts.saveAndFlush(any()))
            .thenAnswer(call -> {
                ExamAttempt attempt = call.getArgument(0);
                if (attempt.getId() == null) {
                    attempt.setId(50L + savedAttempts.size());
                    savedAttempts.add(attempt);
                }
                return attempt;
            });
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void overviewDoesNotCreateAttemptOrExposeQuestions() {
        var response = service.getOverview(20L, 30L);
        assertThat(response.isCanStart()).isTrue();
        assertThat(response.isCanResume()).isFalse();
        assertThat(response.getRemainingAttempts()).isNull();
        assertThat(response.getMaxAttempts()).isNull();
        assertThat(mapper.writeValueAsString(response)).doesNotContain("Giải thích bí mật", "correctOptionId", "1 + 1");
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void startsWithDeadlineAndServerOnlyAnswerSnapshot() {
        var response = service.startAttempt(20L, 30L);
        assertThat(response.getDeadlineAt()).isEqualTo(response.getStartedAt().plusSeconds(900));
        assertThat(response.getRowVersion()).isZero();
        assertThat(response.getRemainingAttempts()).isNull();
        assertThat(response.getQuestions()).hasSize(1);
        assertThat(savedAttempts.getFirst().getPresentationSnapshot()).contains("correctOptionId", "Giải thích bí mật");
        assertThat(mapper.writeValueAsString(response)).doesNotContain("correctOptionId", "Giải thích bí mật", "isCorrect");
        InOrder locks = inOrder(users, courses, exams, attempts);
        locks.verify(users).findForPurchaseAccess(10L);
        locks.verify(courses).findForBuilderUpdate(20L);
        locks.verify(exams).findByIdForUpdate(30L);
        locks.verify(attempts).findByExamIdAndStudentIdOrderByStartTimeDesc(30L, 10L);
    }

    @Test
    void repeatedStartResumesSameSnapshotEvenIfExamChanges() {
        var first = service.startAttempt(20L, 30L);
        question.setContent("Câu hỏi bị sửa");
        exam.setDurationMinutes(99);
        exam.setTitle("Tên mới");
        exam.setMaxAttempts(1);
        when(answers.findByAttemptId(first.getAttemptId())).thenReturn(
            List.of(new ExamAnswer().question(question).option(new QuestionOption().id(42L)).isCorrect(false))
        );
        var second = service.startAttempt(20L, 30L);
        assertThat(second.getAttemptId()).isEqualTo(first.getAttemptId());
        assertThat(second.getDeadlineAt()).isEqualTo(first.getDeadlineAt());
        assertThat(second.getDurationMinutes()).isEqualTo(15);
        assertThat(second.getTitle()).isEqualTo("Kiểm tra Toán");
        assertThat(second.getQuestions().getFirst().getContent()).isEqualTo("1 + 1 = ?");
        assertThat(second.getSavedAnswers().getFirst().getOptionId()).isEqualTo(42L);
        verify(attempts, times(1)).saveAndFlush(any());
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.isCanResume()).isTrue();
        assertThat(overview.isCanStart()).isFalse();
    }

    @Test
    void closeTimeCapsDeadlineAndZeroDurationUsesExplicitCloseTime() {
        Instant closes = Instant.now().plusSeconds(60);
        exam.setClosesAt(closes);
        exam.setDurationMinutes(0);
        assertThat(service.startAttempt(20L, 30L).getDeadlineAt()).isEqualTo(closes);
    }

    @Test
    void missingDurationAndClosingTimeBlocksWithoutInventedDefault() {
        exam.setDurationMinutes(0);
        assertThat(service.getOverview(20L, 30L).getBlockReason()).contains("thời lượng");
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void expiredAttemptKeepsDeadlineButUnlimitedRetakeCreatesNewAttempt() {
        var first = service.startAttempt(20L, 30L);
        exam.setMaxAttempts(1);
        Instant expired = Instant.now().minusSeconds(1);
        savedAttempts.getFirst().setDeadlineAt(expired);
        assertThat(service.getOverview(20L, 30L).isCanResume()).isFalse();
        var next = service.startAttempt(20L, 30L);
        assertThat(next.getAttemptId()).isNotEqualTo(first.getAttemptId());
        assertThat(savedAttempts.getFirst().getId()).isEqualTo(first.getAttemptId());
        assertThat(savedAttempts.getFirst().getDeadlineAt()).isEqualTo(expired);
    }

    @Test
    void expiredAttemptCountsAsUsedAndRetakesRemainUnlimited() {
        service.startAttempt(20L, 30L);
        savedAttempts.getFirst().setDeadlineAt(Instant.now().minusSeconds(1));
        var second = service.startAttempt(20L, 30L);
        assertThat(second.getAttemptId()).isEqualTo(51L);
        assertThat(second.getRemainingAttempts()).isNull();
    }

    @Test
    void otherLiveExamBlocksCourseAttempt() {
        when(attempts.existsOtherActiveExamAttempt(eq(10L), eq(30L), any())).thenReturn(true);
        assertThat(service.getOverview(20L, 30L).getBlockReason()).contains("khác");
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void missingOrExpiredEntitlementStopsBeforeReadingExam() {
        when(learningService.getLearning(20L)).thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.FORBIDDEN);
        verify(exams, never()).findByIdForUpdate(any());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsAnotherCourseClassAndPracticeExams() {
        exam.setCourse(new Course().id(99L));
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
        exam.setCourse(course);
        exam.setStudyClass(new StudyClass().id(80L));
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
        exam.setStudyClass(null);
        exam.setAssessmentType("PRACTICE");
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsDeletedHiddenAndOtherStudentAssignedExams() {
        exam.setIsDeleted(true);
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
        exam.setIsDeleted(false);
        exam.setStatus(RecordStatus.DRAFT);
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
        exam.setStatus(RecordStatus.ACTIVE);
        var other = new User();
        other.setId(99L);
        exam.setAssignedStudent(other);
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
    }

    @Test
    void acceptsLessonAndChapterExamsOnlyInPublishedCurriculum() {
        exam.setAssessmentType("LESSON_QUIZ");
        exam.setLesson(lesson);
        exam.setChapter(chapter);
        assertThat(service.getOverview(20L, 30L).isCanStart()).isTrue();
        learning.setChapters(List.of());
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
        exam.setAssessmentType("CHAPTER_QUIZ");
        exam.setLesson(null);
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.NOT_FOUND);
    }

    @Test
    void openingAndClosingWindowsAreEnforced() {
        exam.setOpensAt(Instant.now().plusSeconds(60));
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        exam.setOpensAt(null);
        exam.setClosesAt(Instant.now().minusSeconds(1));
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void emptyOrInvalidQuestionConfigurationDoesNotConsumeAttempt() {
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(30L)).thenReturn(List.of());
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void answerNotPresentedInSnapshotCannotBeReturnedOnResume() {
        service.startAttempt(20L, 30L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(new ExamAnswer().question(new Question().id(99L))));
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
    }

    @Test
    void missingSnapshotDoesNotFallBackToCurrentExam() {
        service.startAttempt(20L, 30L);
        savedAttempts.getFirst().setPresentationSnapshot(null);
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        verify(attempts, times(1)).saveAndFlush(any());
    }

    @Test
    void inactiveOrWrongRoleUsersAreRejected() {
        student.setActivated(false);
        assertStatus(() -> service.getOverview(20L, 30L), HttpStatus.FORBIDDEN);
        student.setActivated(true);
        student.setAuthorities(Set.of(new Authority().name("ROLE_PARENT")));
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.FORBIDDEN);
    }

    @Test
    void invalidIdsAreRejectedBeforeLoadingResources() {
        assertStatus(() -> service.getOverview(0L, 30L), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.startAttempt(20L, -1L), HttpStatus.BAD_REQUEST);
        verifyNoInteractions(learningService, exams);
    }

    @Test
    void savesOnlyChangedAnswerWithoutGradingOrLoadingWholeCourse() {
        ExamAttempt attempt = prepareAnswer();
        Instant originalDeadline = attempt.getDeadlineAt();
        clearInvocations(learningService, courses, exams, examQuestions, answers);
        var response = service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L));
        assertThat(response.getAttemptId()).isEqualTo(50L);
        assertThat(response.getQuestionId()).isEqualTo(40L);
        assertThat(response.getOptionId()).isEqualTo(41L);
        assertThat(response.getRowVersion()).isEqualTo(1L);
        assertThat(response.getLastSavedAt()).isEqualTo(attempt.getLastSavedAt());
        assertThat(response.getDeadlineAt()).isEqualTo(originalDeadline);
        assertThat(mapper.writeValueAsString(response)).doesNotContain("correctOptionId", "isCorrect", "explanation", "score");
        ArgumentCaptor<ExamAnswer> row = ArgumentCaptor.forClass(ExamAnswer.class);
        verify(answers).save(row.capture());
        assertThat(row.getValue().getIsCorrect()).isNull();
        assertThat(row.getValue().getScore()).isNull();
        assertThat(row.getValue().getAttempt()).isSameAs(attempt);
        assertThat(row.getValue().getQuestion().getId()).isEqualTo(40L);
        assertThat(row.getValue().getRowVersion()).isZero();
        verify(learningService).validateLearningAccess(20L);
        verify(learningService, never()).getLearning(any());
        verify(courses, never()).findForBuilderUpdate(any());
        verify(exams, never()).findByIdForUpdate(any());
        verify(examQuestions, never()).findByExamIdOrderByOrderIndexAsc(any());
        verify(answers, never()).findByAttemptId(any());
        verify(answers).findByAttemptIdAndQuestionId(50L, 40L);
    }

    @Test
    void changingAnswerUpdatesOneRowAndResumeReturnsLatestAnswerAndVersion() {
        prepareAnswer();
        ExamAnswer saved = new ExamAnswer()
            .id(80L)
            .attempt(savedAttempts.getFirst())
            .question(question)
            .option(new QuestionOption().id(42L).question(question))
            .rowVersion(3L);
        when(answers.findByAttemptIdAndQuestionId(50L, 40L)).thenReturn(List.of(saved));
        service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L));
        assertThat(saved.getId()).isEqualTo(80L);
        assertThat(saved.getOption().getId()).isEqualTo(41L);
        assertThat(saved.getRowVersion()).isEqualTo(4L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(saved));
        var resumed = service.startAttempt(20L, 30L);
        assertThat(resumed.getRowVersion()).isEqualTo(1L);
        assertThat(resumed.getSavedAnswers().getFirst().getOptionId()).isEqualTo(41L);
        assertThat(savedAttempts).hasSize(1);
    }

    @Test
    void staleRequestOrReplayCannotOverwriteLatestChoice() {
        ExamAttempt attempt = prepareAnswer();
        service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L));
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(42L, 0L)), HttpStatus.CONFLICT);
        assertThat(attempt.getRowVersion()).isEqualTo(1L);
        verify(answers, times(1)).save(any());
    }

    @Test
    void nextMatchingVersionCanChangeChoice() {
        ExamAttempt attempt = prepareAnswer();
        ExamAnswer saved = new ExamAnswer().id(80L).attempt(attempt).question(question).rowVersion(0L);
        when(answers.findByAttemptIdAndQuestionId(50L, 40L)).thenReturn(List.of(saved));
        service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L));
        var second = service.saveAnswer(20L, 30L, 50L, answerRequest(42L, 1L));
        assertThat(second.getRowVersion()).isEqualTo(2L);
        assertThat(saved.getOption().getId()).isEqualTo(42L);
        verify(answers, times(2)).save(saved);
    }

    @Test
    void nullOptionClearsSelectionWithoutDeletingAnswer() {
        ExamAttempt attempt = prepareAnswer();
        ExamAnswer saved = new ExamAnswer()
            .id(80L)
            .attempt(attempt)
            .question(question)
            .rowVersion(1L)
            .option(new QuestionOption().id(41L).question(question));
        when(answers.findByAttemptIdAndQuestionId(50L, 40L)).thenReturn(List.of(saved));
        var response = service.saveAnswer(20L, 30L, 50L, answerRequest(null, 0L));
        assertThat(response.getOptionId()).isNull();
        assertThat(saved.getOption()).isNull();
        assertThat(mapper.writeValueAsString(response)).contains("\"optionId\":null");
        verify(options, never()).findById(any());
        verify(answers).save(saved);
    }

    @Test
    void onlyOwnerAndMatchingExamCanLockAndSaveAttempt() {
        prepareAnswer();
        when(attempts.findForAnswerUpdate(50L, 30L, 10L)).thenReturn(Optional.empty());
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.NOT_FOUND);
        verify(answers, never()).save(any());
    }

    @Test
    void revokedLearningAccessStopsSavingBeforeAttemptLock() {
        prepareAnswer();
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(learningService).validateLearningAccess(20L);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.FORBIDDEN);
        verify(attempts, never()).findForAnswerUpdate(any(), any(), any());
        verify(answers, never()).save(any());
    }

    @Test
    void submittedOrLockedAttemptCannotBeEdited() {
        ExamAttempt attempt = prepareAnswer();
        for (String status : List.of("SUBMITTED", "AUTO_SUBMITTED", "LOCKED", "EXPIRED")) {
            attempt.setStatus(status);
            assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        }
        verify(answers, never()).save(any());
    }

    @Test
    void deadlineDoesNotAllowAnswerGracePeriodOrResetTime() {
        ExamAttempt attempt = prepareAnswer();
        Instant deadline = Instant.now().minusMillis(1);
        attempt.setDeadlineAt(deadline);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        assertThat(attempt.getDeadlineAt()).isEqualTo(deadline);
        assertThat(attempt.getRowVersion()).isZero();
        verify(answers, never()).save(any());
    }

    @Test
    void deadlineIsCheckedAgainAfterDatabaseWait() {
        ExamAttempt attempt = prepareAnswer();
        when(options.findById(41L)).thenAnswer(call -> {
            attempt.setDeadlineAt(Instant.now().minusSeconds(1));
            return Optional.of(new QuestionOption().id(41L).question(question));
        });
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        verify(answers, never()).save(any());
    }

    @Test
    void closedOrHiddenExamCannotAcceptAnswers() {
        prepareAnswer();
        exam.setClosesAt(Instant.now().minusSeconds(1));
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        exam.setClosesAt(null);
        exam.setStatus(RecordStatus.HIDDEN);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.NOT_FOUND);
        verify(answers, never()).save(any());
    }

    @Test
    void questionMustBeInSnapshotEvenWhenAddedToCurrentExam() {
        prepareAnswer();
        StudentCourseExamAnswerRequestDTO request = answerRequest(41L, 0L);
        request.setQuestionId(99L);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, request), HttpStatus.BAD_REQUEST);
        verify(answers, never()).save(any());
    }

    @Test
    void optionFromAnotherQuestionIsRejectedBeforeReadingIt() {
        prepareAnswer();
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(999L, 0L)), HttpStatus.BAD_REQUEST);
        verify(options, never()).findById(999L);
        verify(answers, never()).save(any());
    }

    @Test
    void snapshotQuestionStillWorksWhenLiveContentChanges() {
        prepareAnswer();
        question.setContent("Nội dung đã sửa");
        exam.setDurationMinutes(99);
        assertThat(service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)).getRowVersion()).isEqualTo(1L);
    }

    @Test
    void deletedOrReassignedOptionDoesNotProduceInvalidForeignKey() {
        prepareAnswer();
        when(options.findById(41L)).thenReturn(Optional.empty());
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        when(options.findById(41L)).thenReturn(Optional.of(new QuestionOption().id(41L).question(new Question().id(99L))));
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        verify(answers, never()).save(any());
    }

    @Test
    void corruptOrMissingSnapshotCannotSaveAgainstLiveExam() {
        ExamAttempt attempt = prepareAnswer();
        attempt.setPresentationSnapshot("{}");
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        verify(answers, never()).save(any());
    }

    @Test
    void duplicateStoredAnswersAreRejectedRatherThanChosenArbitrarily() {
        prepareAnswer();
        when(answers.findByAttemptIdAndQuestionId(50L, 40L)).thenReturn(List.of(new ExamAnswer(), new ExamAnswer()));
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        verify(answers, never()).save(any());
    }

    @Test
    void invalidRequestAndVersionOverflowAreRejected() {
        assertStatus(() -> service.saveAnswer(20L, 30L, 0L, answerRequest(41L, 0L)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, -1L)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, Long.MAX_VALUE)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, null), HttpStatus.BAD_REQUEST);
        ExamAttempt attempt = prepareAnswer();
        attempt.setRowVersion(Long.MAX_VALUE);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(41L, 0L)), HttpStatus.CONFLICT);
        verify(answers, never()).save(any());
    }

    @Test
    void submissionGradesSnapshotAndLocksFurtherAnswerChanges() {
        ExamAttempt attempt = prepareSubmission(41L);
        clearInvocations(options, examQuestions);
        var result = service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(result.getStatus()).isEqualTo("SUBMITTED");
        assertThat(result.getRowVersion()).isEqualTo(1L);
        assertThat(result.getSubmittedAt()).isNotNull();
        assertThat(attempt.getScore()).isEqualByComparingTo("100.00");
        assertThat(attempt.getEndTime()).isEqualTo(attempt.getSubmittedAt());
        assertThat(mapper.writeValueAsString(result)).doesNotContain("score", "passed", "correctOptionId", "explanation");
        verifyNoInteractions(options, examQuestions);
        assertStatus(() -> service.saveAnswer(20L, 30L, 50L, answerRequest(42L, 1L)), HttpStatus.CONFLICT);
    }

    @Test
    void weightedScoreUsesFrozenPointsAndCorrectOptionInsteadOfEditedExam() {
        Question second = new Question().id(60L).content("3 + 3 = ?").type("MCQ");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(30L)).thenReturn(
            List.of(
                new ExamQuestion().question(question).score(BigDecimal.valueOf(3)).orderIndex(0),
                new ExamQuestion().question(second).score(BigDecimal.ONE).orderIndex(1)
            )
        );
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(
            List.of(new QuestionOption().id(61L).content("5").isCorrect(false), new QuestionOption().id(62L).content("6").isCorrect(true))
        );
        ExamAttempt attempt = prepareAnswer();
        ExamAnswer correct = savedAnswer(question, 41L);
        ExamAnswer incorrect = savedAnswer(second, 61L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(correct, incorrect));
        exam.setPassScore(BigDecimal.valueOf(100));
        question.setExplanation("Đã sửa");
        correct.getOption().setIsCorrect(false);
        clearInvocations(options, examQuestions);
        service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(attempt.getScore()).isEqualByComparingTo("75.00");
        assertThat(correct.getIsCorrect()).isTrue();
        assertThat(correct.getScore()).isEqualByComparingTo("3");
        assertThat(incorrect.getIsCorrect()).isFalse();
        assertThat(incorrect.getScore()).isEqualByComparingTo("0");
        assertThat(correct.getRowVersion()).isEqualTo(1L);
        verifyNoInteractions(options, examQuestions);
    }

    @Test
    void unansweredAndClearedChoicesScoreZeroWithoutCreatingRows() {
        ExamAttempt attempt = prepareAnswer();
        service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(attempt.getScore()).isEqualByComparingTo("0");
        verify(answers).saveAll(List.of());
        verify(questionRepository, never()).findById(any());
    }

    @Test
    void repeatedSubmitReturnsOriginalReceiptWithoutRegrading() {
        ExamAttempt attempt = prepareSubmission(41L);
        var first = service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        clearInvocations(answers, attempts, submissionService);
        attempt.setDeadlineAt(Instant.now().minusSeconds(60));
        var repeated = service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(repeated.getStatus()).isEqualTo(first.getStatus());
        assertThat(repeated.getSubmittedAt()).isEqualTo(first.getSubmittedAt());
        assertThat(repeated.getRowVersion()).isEqualTo(first.getRowVersion());
        verify(answers, never()).saveAll(any());
        verify(attempts, never()).saveAndFlush(any());
        verify(submissionService, never()).gradeLockedAttempt(any(), any());
    }

    @Test
    void staleSubmitCannotFinishWhileNewerAnswersHaveBeenSaved() {
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setRowVersion(1L);
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        assertThat(attempt.getStatus()).isEqualTo("IN_PROGRESS");
        verify(answers, never()).saveAll(any());
    }

    @Test
    void lateSubmitWithinThirtySecondsGradesOnlyAlreadySavedAnswers() {
        ExamAttempt attempt = prepareSubmission(42L);
        Instant deadline = Instant.now().minusSeconds(20);
        attempt.setDeadlineAt(deadline);
        var result = service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(result.getStatus()).isEqualTo("AUTO_SUBMITTED");
        assertThat(attempt.getEndTime()).isEqualTo(deadline);
        assertThat(attempt.getScore()).isEqualByComparingTo("0");
        assertThat(attempt.getDeadlineAt()).isEqualTo(deadline);
    }

    @Test
    void lateManualSubmitAfterThirtySecondsIsRejectedButBackgroundCanFinalize() {
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setDeadlineAt(Instant.now().minusSeconds(31));
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        verify(answers, never()).saveAll(any());
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        submissionService.autoSubmitExpired(50L);
        assertThat(attempt.getStatus()).isEqualTo("AUTO_SUBMITTED");
        assertThat(attempt.getScore()).isEqualByComparingTo("100");
    }

    @Test
    void timeoutFinalizesWithoutStudentSessionAndIsIdempotentWithManualSubmit() {
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setDeadlineAt(Instant.now().minusSeconds(1));
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        SecurityContextHolder.clearContext();
        submissionService.autoSubmitExpired(50L);
        Instant submittedAt = attempt.getSubmittedAt();
        submissionService.autoSubmitExpired(50L);
        verify(answers, times(1)).saveAll(any());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        var response = service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        assertThat(response.getStatus()).isEqualTo("AUTO_SUBMITTED");
        assertThat(response.getSubmittedAt()).isEqualTo(submittedAt);
        verify(answers, times(1)).saveAll(any());
    }

    @Test
    void timeoutSkipsClassPracticeAndAttemptsBeforeDeadline() {
        ExamAttempt attempt = prepareSubmission(41L);
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        submissionService.autoSubmitExpired(50L);
        attempt.setDeadlineAt(Instant.now().minusSeconds(1));
        exam.setStudyClass(new StudyClass().id(90L));
        submissionService.autoSubmitExpired(50L);
        exam.setStudyClass(null);
        exam.setAssessmentType("PRACTICE");
        submissionService.autoSubmitExpired(50L);
        verify(answers, never()).saveAll(any());
    }

    @Test
    void timeoutStillClosesFrozenAttemptAfterCourseExamIsHidden() {
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setDeadlineAt(Instant.now().minusSeconds(1));
        exam.setStatus(RecordStatus.HIDDEN);
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        submissionService.autoSubmitExpired(50L);
        assertThat(attempt.getStatus()).isEqualTo("AUTO_SUBMITTED");
    }

    @Test
    void submissionChecksOwnerAndLearningAccess() {
        prepareSubmission(41L);
        when(attempts.findForAnswerUpdate(50L, 30L, 10L)).thenReturn(Optional.empty());
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.NOT_FOUND);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(learningService).validateLearningAccess(20L);
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.FORBIDDEN);
        verify(answers, never()).saveAll(any());
    }

    @Test
    void invalidSnapshotOrAnswerOwnershipPreventsPartialGrading() {
        ExamAttempt attempt = prepareSubmission(41L);
        String snapshot = attempt.getPresentationSnapshot();
        attempt.setPresentationSnapshot("{}");
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        attempt.setPresentationSnapshot(snapshot);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(savedAnswer(new Question().id(99L), 41L)));
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        assertThat(attempt.getStatus()).isEqualTo("IN_PROGRESS");
        verify(answers, never()).saveAll(any());
    }

    @Test
    void submissionRejectsDuplicateAnswersAndLockedAttempt() {
        ExamAttempt attempt = prepareSubmission(41L);
        when(answers.findByAttemptId(50L)).thenReturn(List.of(savedAnswer(question, 41L), savedAnswer(question, 42L)));
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        attempt.setStatus("LOCKED");
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(0L)), HttpStatus.CONFLICT);
        verify(answers, never()).saveAll(any());
    }

    @Test
    void submissionValidatesRequestAndRejectsVersionOverflow() {
        assertStatus(() -> service.submitAttempt(20L, 30L, 0L, submitRequest(0L)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, null), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(-1L)), HttpStatus.BAD_REQUEST);
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setRowVersion(Long.MAX_VALUE);
        assertStatus(() -> service.submitAttempt(20L, 30L, 50L, submitRequest(Long.MAX_VALUE)), HttpStatus.CONFLICT);
        verify(answers, never()).saveAll(any());
    }

    @Test
    void resultReturnsOriginalScaleAndFrozenFeedbackWithoutReadingLiveQuestions() {
        Question second = new Question().id(60L).content("3 + 3 = ?").type("MCQ");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(30L)).thenReturn(
            List.of(
                new ExamQuestion().question(question).score(BigDecimal.valueOf(8)).orderIndex(0),
                new ExamQuestion().question(second).score(BigDecimal.valueOf(2)).orderIndex(1)
            )
        );
        when(options.findByQuestionIdOrderByOrderIndexAsc(60L)).thenReturn(
            List.of(new QuestionOption().id(61L).content("5").isCorrect(false), new QuestionOption().id(62L).content("6").isCorrect(true))
        );
        ExamAttempt attempt = prepareResult(41L);
        question.setContent("Nội dung mới");
        exam.setPassScore(BigDecimal.valueOf(100));
        exam.setTitle("Tên mới");
        clearInvocations(questionRepository, options, examQuestions, answers, attempts);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.getEarnedScore()).isEqualByComparingTo("8");
        assertThat(result.getTotalScore()).isEqualByComparingTo("10");
        assertThat(result.getScorePercent()).isEqualByComparingTo("80");
        assertThat(result.getPassPercent()).isEqualByComparingTo("60");
        assertThat(result.getPassed()).isTrue();
        assertThat(result.getTitle()).isEqualTo("Kiểm tra Toán");
        assertThat(result.isResultAvailable()).isTrue();
        assertThat(result.isAnswersAvailable()).isTrue();
        assertThat(result.getTotalQuestions()).isEqualTo(2);
        var first = result.getFeedback().getFirst();
        assertThat(first.getContent()).isEqualTo("1 + 1 = ?");
        assertThat(first.getMaxScore()).isEqualByComparingTo("8");
        assertThat(first.getEarnedScore()).isEqualByComparingTo("8");
        assertThat(first.getIsCorrect()).isTrue();
        assertThat(first.getCorrectOptionId()).isEqualTo(41L);
        assertThat(first.getExplanation()).isEqualTo("Giải thích bí mật");
        assertThat(result.getFeedback().get(1).getEarnedScore()).isEqualByComparingTo("0");
        assertThat(result.getFeedback().get(1).getSelectedOptionId()).isNull();
        assertThat(result.getSubmittedAt()).isEqualTo(attempt.getSubmittedAt());
        verifyNoInteractions(questionRepository, options, examQuestions);
        verify(answers, never()).saveAll(any());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void oldAfterCloseSettingPublishesImmediatelyForSelfStudy() {
        exam.setResultReleaseMode("AFTER_CLOSE");
        exam.setClosesAt(Instant.now().plusSeconds(3600));
        ExamAttempt attempt = prepareResult(41L);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.isResultAvailable()).isTrue();
        assertThat(result.isAnswersAvailable()).isTrue();
        assertThat(result.getScorePercent()).isEqualByComparingTo("100");
        assertThat(result.getResultAvailableAt()).isEqualTo(attempt.getSubmittedAt());
        assertThat(result.getFeedback()).hasSize(1);
    }

    @Test
    void oldDelayedAnswersSettingPublishesImmediatelyForSelfStudy() {
        exam.setAnswerReleaseMode("AFTER_CLOSE");
        exam.setClosesAt(Instant.now().plusSeconds(3600));
        prepareResult(41L);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.isAnswersAvailable()).isTrue();
        assertThat(result.getFeedback().getFirst().getCorrectOptionId()).isEqualTo(41L);
    }

    @Test
    void oldNeverReleaseSettingDoesNotHideSelfStudySolutions() {
        exam.setAnswerReleaseMode("NEVER");
        prepareResult(41L);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.isResultAvailable()).isTrue();
        assertThat(result.isAnswersAvailable()).isTrue();
        assertThat(result.getFeedback().getFirst().getExplanation()).isEqualTo("Giải thích bí mật");
    }

    @Test
    void selfStudyReleasePolicyOverridesOldReleaseDatesWithoutChangingScores() {
        exam.setClosesAt(Instant.now().plusSeconds(3600));
        exam.setResultReleaseMode("AFTER_CLOSE");
        exam.setAnswerReleaseMode("AFTER_CLOSE");
        ExamAttempt attempt = prepareResult(41L);
        Instant originalClosed = Instant.now().minusSeconds(1);
        ObjectNode frozen = (ObjectNode) mapper.readTree(attempt.getPresentationSnapshot());
        frozen.put("closesAt", originalClosed.toString());
        attempt.setPresentationSnapshot(mapper.writeValueAsString(frozen));
        exam.setClosesAt(Instant.now().plusSeconds(7200));
        exam.setAnswerReleaseMode("NEVER");
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.isResultAvailable()).isTrue();
        assertThat(result.isAnswersAvailable()).isTrue();
        assertThat(result.getResultAvailableAt()).isEqualTo(attempt.getSubmittedAt());
        assertThat(result.getFeedback()).hasSize(1);
    }

    @Test
    void zeroScoreAndFailureAreShownForClearedAnswer() {
        prepareResult(null);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.getEarnedScore()).isEqualByComparingTo("0");
        assertThat(result.getPassed()).isFalse();
        assertThat(result.getFeedback().getFirst().getSelectedOptionId()).isNull();
    }

    @Test
    void resultSupportsClassModeAliasesUsedByExistingCode() {
        exam.setResultReleaseMode("IMMEDIATE");
        exam.setAnswerReleaseMode("AFTER_SUBMIT");
        prepareResult(41L);
        var result = service.getResult(20L, 30L, 50L);
        assertThat(result.isResultAvailable()).isTrue();
        assertThat(result.isAnswersAvailable()).isTrue();
    }

    @Test
    void legacyOnSubmitSnapshotWithoutClosingTimeStillWorks() {
        ExamAttempt attempt = prepareResult(41L);
        ObjectNode old = (ObjectNode) mapper.readTree(attempt.getPresentationSnapshot());
        old.put("schemaVersion", 1);
        old.remove("closesAt");
        attempt.setPresentationSnapshot(mapper.writeValueAsString(old));
        assertThat(service.getResult(20L, 30L, 50L).getScorePercent()).isEqualByComparingTo("100");
    }

    @Test
    void legacyAfterCloseSnapshotDoesNotNeedClosingTimeUnderNewPolicy() {
        ExamAttempt attempt = prepareResult(41L);
        ObjectNode old = (ObjectNode) mapper.readTree(attempt.getPresentationSnapshot());
        old.put("schemaVersion", 1);
        old.put("answerReleaseMode", "AFTER_CLOSE");
        old.remove("closesAt");
        attempt.setPresentationSnapshot(mapper.writeValueAsString(old));
        assertThat(service.getResult(20L, 30L, 50L).isAnswersAvailable()).isTrue();
    }

    @Test
    void onlyOwnerOfCompletedAttemptCanReadResult() {
        prepareAnswer();
        assertStatus(() -> service.getResult(20L, 30L, 50L), HttpStatus.CONFLICT);
        when(attempts.findByIdAndExamIdAndStudentId(50L, 30L, 10L)).thenReturn(Optional.empty());
        assertStatus(() -> service.getResult(20L, 30L, 50L), HttpStatus.NOT_FOUND);
    }

    @Test
    void resultRequiresCurrentLearningEntitlementAndExamScope() {
        prepareResult(41L);
        exam.setCourse(new Course().id(99L));
        assertStatus(() -> service.getResult(20L, 30L, 50L), HttpStatus.NOT_FOUND);
        exam.setCourse(course);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(learningService).validateLearningAccess(20L);
        assertStatus(() -> service.getResult(20L, 30L, 50L), HttpStatus.FORBIDDEN);
    }

    @Test
    void automaticSubmissionResultIsReadWithoutRegrading() {
        ExamAttempt attempt = prepareSubmission(41L);
        attempt.setDeadlineAt(Instant.now().minusSeconds(1));
        when(attempts.findByIdForUpdate(50L)).thenReturn(Optional.of(attempt));
        submissionService.autoSubmitExpired(50L);
        clearInvocations(answers, attempts);
        assertThat(service.getResult(20L, 30L, 50L).getStatus()).isEqualTo("AUTO_SUBMITTED");
        verify(answers, never()).saveAll(any());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void resultRejectsCorruptScoreButOverridesObsoleteReleasePolicy() {
        ExamAttempt attempt = prepareResult(41L);
        attempt.setScore(BigDecimal.valueOf(90));
        assertStatus(() -> service.getResult(20L, 30L, 50L), HttpStatus.CONFLICT);
        attempt.setScore(BigDecimal.valueOf(100));
        ObjectNode snapshot = (ObjectNode) mapper.readTree(attempt.getPresentationSnapshot());
        snapshot.put("resultReleaseMode", "UNKNOWN");
        attempt.setPresentationSnapshot(mapper.writeValueAsString(snapshot));
        assertThat(service.getResult(20L, 30L, 50L).isResultAvailable()).isTrue();
    }

    @Test
    void resultValidatesIdsAndSelfStudyPolicyDoesNotRequireClosingTime() {
        assertStatus(() -> service.getResult(20L, 30L, 0L), HttpStatus.BAD_REQUEST);
        exam.setResultReleaseMode("AFTER_CLOSE");
        assertThat(service.getOverview(20L, 30L).isCanStart()).isTrue();
        service.startAttempt(20L, 30L);
        assertThat(savedAttempts.getFirst().getPresentationSnapshot()).contains("ON_SUBMIT");
    }

    @Test
    void previousPassedStateBlocksRetakeEvenWhenLegacyLatestScoreIsLower() {
        exam.setMaxAttempts(1);
        ExamAttempt first = completeHistoryAttempt(8, 10, 60, 100);
        ExamAttempt latest = completeHistoryAttempt(5, 10, 60, 10);
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.isCanStart()).isFalse();
        assertThat(overview.getBlockReason()).contains("đã đạt");
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        assertThat(overview.getMaxAttempts()).isNull();
        assertThat(overview.getRemainingAttempts()).isNull();
        assertThat(overview.getUsedAttempts()).isEqualTo(2);
        assertThat(overview.isHasPassed()).isTrue();
        assertThat(overview.getCompletedAttempts()).isEqualTo(2);
        assertThat(overview.getBestAttempt().getAttemptId()).isEqualTo(first.getId());
        assertThat(overview.getBestAttempt().getEarnedScore()).isEqualByComparingTo("8");
        var result = service.getResult(20L, 30L, latest.getId());
        assertThat(result.getPassed()).isFalse();
        assertThat(result.isHasPassed()).isTrue();
        assertThat(result.getLatestAttempt().getAttemptId()).isEqualTo(latest.getId());
        assertThat(result.getBestAttempt().getScorePercent()).isEqualByComparingTo("80");
    }

    @Test
    void highestScoreUsesPercentageRatherThanRawPointsAcrossScales() {
        ExamAttempt first = completeHistoryAttempt(8, 10, 60, 100);
        completeHistoryAttempt(15, 20, 60, 10);
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.getBestAttempt().getAttemptId()).isEqualTo(first.getId());
        assertThat(overview.getBestAttempt().getEarnedScore()).isEqualByComparingTo("8");
        assertThat(overview.getBestAttempt().getTotalScore()).isEqualByComparingTo("10");
        assertThat(overview.getLatestAttempt().getScorePercent()).isEqualByComparingTo("75");
    }

    @Test
    void previousPassUsesItsOwnThresholdEvenWhenHighestAttemptFailsNewThreshold() {
        completeHistoryAttempt(4, 10, 30, 100);
        completeHistoryAttempt(6, 10, 80, 10);
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.isHasPassed()).isTrue();
        assertThat(overview.getBestAttempt().isPassed()).isFalse();
        assertThat(overview.getBestAttempt().getPassPercent()).isEqualByComparingTo("80");
    }

    @Test
    void equalHighestPercentageChoosesLatestAttemptAndUnfinishedAttemptIsNotCounted() {
        completeHistoryAttempt(8, 10, 60, 100);
        ExamAttempt latest = completeHistoryAttempt(16, 20, 60, 10);
        startHistoricalAttempt();
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.getBestAttempt().getAttemptId()).isEqualTo(latest.getId());
        assertThat(overview.getCompletedAttempts()).isEqualTo(2);
        assertThat(overview.isCanResume()).isTrue();
    }

    @Test
    void summaryLoadsAnswersForOnlyBestAndLatestAttemptsInOneBatch() {
        completeHistoryAttempt(7, 10, 60, 100);
        ExamAttempt best = completeHistoryAttempt(9, 10, 60, 50);
        ExamAttempt latest = completeHistoryAttempt(5, 10, 60, 10);
        clearInvocations(answers);
        var overview = service.getOverview(20L, 30L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> ids = ArgumentCaptor.forClass(List.class);
        verify(answers, times(1)).findByAttemptIdIn(ids.capture());
        assertThat(ids.getValue()).containsExactlyInAnyOrder(best.getId(), latest.getId());
        assertThat(overview.getCompletedAttempts()).isEqualTo(3);
    }

    @Test
    void noCompletedAttemptHasNoHighestScoreOrPassedState() {
        prepareAnswer();
        var overview = service.getOverview(20L, 30L);
        assertThat(overview.isHasPassed()).isFalse();
        assertThat(overview.getCompletedAttempts()).isZero();
        assertThat(overview.getBestAttempt()).isNull();
        assertThat(overview.getLatestAttempt()).isNull();
        verify(answers, never()).findByAttemptIdIn(anyList());
    }

    private void startHistoricalAttempt() {
        // Dựng dữ liệu cũ có lượt làm lại sau đạt, trước khi áp dụng chính sách mới.
        when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(30L, 10L)).thenReturn(List.of());
        service.startAttempt(20L, 30L);
        when(attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(30L, 10L)).thenAnswer(call -> List.copyOf(savedAttempts));
    }

    @Test
    void failedAttemptCanRetryButPassingAtThresholdBlocksNewAttempt() {
        completeHistoryAttempt(5, 10, 60, 100);
        assertThat(service.getOverview(20L, 30L).isCanStart()).isTrue();
        var retry = service.startAttempt(20L, 30L);
        assertThat(retry.getAttemptId()).isNotNull();
        savedAttempts.getLast().setDeadlineAt(Instant.now().minusSeconds(1));
        completeHistoryAttempt(6, 10, 60, 10);
        int before = savedAttempts.size();
        assertThat(service.getOverview(20L, 30L).isCanStart()).isFalse();
        assertStatus(() -> service.startAttempt(20L, 30L), HttpStatus.CONFLICT);
        assertThat(savedAttempts).hasSize(before);
    }

    private ExamAttempt completeHistoryAttempt(int earned, int total, int pass, int ageSeconds) {
        Question other = new Question().id(60L).content("Câu thứ hai").type("MCQ");
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(30L)).thenReturn(
            List.of(
                new ExamQuestion().question(question).score(BigDecimal.valueOf(earned)).orderIndex(0),
                new ExamQuestion()
                    .question(other)
                    .score(BigDecimal.valueOf(total - earned))
                    .orderIndex(1)
            )
        );
        lenient()
            .when(options.findByQuestionIdOrderByOrderIndexAsc(60L))
            .thenReturn(
                List.of(
                    new QuestionOption().id(61L).content("A").isCorrect(true),
                    new QuestionOption().id(62L).content("B").isCorrect(false)
                )
            );
        exam.setPassScore(BigDecimal.valueOf(pass));
        service.startAttempt(20L, 30L);
        ExamAttempt attempt = savedAttempts.getLast();
        ExamAnswer answer = new ExamAnswer()
            .attempt(attempt)
            .question(question)
            .option(new QuestionOption().id(41L).question(question))
            .rowVersion(0L)
            .updatedAt(Instant.now());
        lenient().when(answers.findByAttemptId(attempt.getId())).thenReturn(List.of(answer));
        when(attempts.findForAnswerUpdate(attempt.getId(), 30L, 10L)).thenReturn(Optional.of(attempt));
        lenient()
            .when(attempts.findByIdAndExamIdAndStudentId(attempt.getId(), 30L, 10L))
            .thenReturn(Optional.of(attempt));
        service.submitAttempt(20L, 30L, attempt.getId(), submitRequest(0L));
        Instant start = Instant.now().minusSeconds(ageSeconds);
        attempt.setStartTime(start);
        attempt.setSubmittedAt(start.plusSeconds(1));
        attempt.setEndTime(start.plusSeconds(1));
        attempt.setDeadlineAt(start.plusSeconds(900));
        return attempt;
    }

    private ExamAttempt prepareResult(Long optionId) {
        ExamAttempt attempt = prepareSubmission(optionId);
        service.submitAttempt(20L, 30L, 50L, submitRequest(0L));
        return attempt;
    }

    private ExamAttempt prepareSubmission(Long optionId) {
        ExamAttempt attempt = prepareAnswer();
        lenient()
            .when(answers.findByAttemptId(50L))
            .thenReturn(List.of(savedAnswer(question, optionId)));
        return attempt;
    }

    private ExamAnswer savedAnswer(Question question, Long optionId) {
        return new ExamAnswer()
            .attempt(savedAttempts.getFirst())
            .question(question)
            .option(optionId == null ? null : new QuestionOption().id(optionId).question(question))
            .rowVersion(0L)
            .updatedAt(Instant.now());
    }

    private StudentCourseExamSubmitRequestDTO submitRequest(Long version) {
        return StudentCourseExamSubmitRequestDTO.builder().rowVersion(version).build();
    }

    private ExamAttempt prepareAnswer() {
        service.startAttempt(20L, 30L);
        ExamAttempt attempt = savedAttempts.getFirst();
        lenient()
            .when(attempts.findByIdAndExamIdAndStudentId(50L, 30L, 10L))
            .thenReturn(Optional.of(attempt));
        lenient()
            .when(attempts.findForAnswerUpdate(50L, 30L, 10L))
            .thenReturn(Optional.of(attempt));
        lenient().when(questionRepository.findById(40L)).thenReturn(Optional.of(question));
        lenient()
            .when(options.findById(41L))
            .thenReturn(Optional.of(new QuestionOption().id(41L).question(question)));
        lenient()
            .when(options.findById(42L))
            .thenReturn(Optional.of(new QuestionOption().id(42L).question(question)));
        return attempt;
    }

    private StudentCourseExamAnswerRequestDTO answerRequest(Long optionId, Long version) {
        return StudentCourseExamAnswerRequestDTO.builder().questionId(40L).optionId(optionId).rowVersion(version).build();
    }

    private void assertStatus(Runnable action, HttpStatus status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, exception ->
            assertThat(exception.getStatusCode()).isEqualTo(status)
        );
    }
}
