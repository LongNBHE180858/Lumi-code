package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lumi.domain.ClassMember;
import com.lumi.domain.Exam;
import com.lumi.domain.ExamAttempt;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.ProctorEvent;
import com.lumi.domain.StudyClass;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.ClassMemberStatus;
import com.lumi.domain.enumeration.NotificationCategory;
import com.lumi.repository.ClassMemberRepository;
import com.lumi.repository.ExamAttemptRepository;
import com.lumi.repository.ExamRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.ProctorEventRepository;
import com.lumi.repository.StudyClassRepository;
import com.lumi.repository.UserRepository;
import com.lumi.service.dto.studyClass.ClassExamDTO;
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

@ExtendWith(MockitoExtension.class)
class ClassroomProctorServiceTest {

    @Mock
    StudyClassRepository classes;

    @Mock
    ClassMemberRepository members;

    @Mock
    ExamRepository exams;

    @Mock
    ExamAttemptRepository attempts;

    @Mock
    ProctorEventRepository proctorEvents;

    @Mock
    ParentStudentLinkRepository parentLinks;

    @Mock
    UserRepository users;

    @Mock
    NotificationService notificationService;

    @Mock
    MailService mailService;

    @Mock
    ClassroomExamService examService;

    @Mock
    MonitoringConsentService monitoringConsent;

    ClassroomProctorService service;
    User teacher;
    User student;
    User parent;
    StudyClass studyClass;
    Exam exam;
    ExamAttempt attempt;

    @BeforeEach
    void setUp() {
        service = new ClassroomProctorService(
            classes,
            members,
            exams,
            attempts,
            proctorEvents,
            parentLinks,
            users,
            notificationService,
            mailService,
            examService,
            monitoringConsent
        );
        teacher = new User();
        teacher.setId(10L);
        teacher.setLogin("teacher");
        teacher.setActivated(true);

        student = new User();
        student.setId(20L);
        student.setLogin("student");
        student.setFirstName("Minh");
        student.setLastName("An");
        student.setEmail("student@example.com");
        student.setActivated(true);

        parent = new User();
        parent.setId(30L);
        parent.setLogin("parent");
        parent.setEmail("parent@example.com");
        parent.setActivated(true);

        studyClass = new StudyClass().id(100L).name("Toán 9A").instructor(teacher).isDeleted(false);
        exam = new Exam().id(200L).title("Kiểm tra giữa kỳ").studyClass(studyClass);
        attempt = new ExamAttempt()
            .id(300L)
            .exam(exam)
            .student(student)
            .status("IN_PROGRESS")
            .monitoringStatus("NORMAL")
            .startTime(Instant.now())
            .deadlineAt(Instant.now().plusSeconds(1800));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void enforcesThreeStrikeThresholdsAndNotifiesParentOnSecondOffense() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        when(users.findOneByLogin("student")).thenReturn(Optional.of(student));
        when(classes.findById(100L)).thenReturn(Optional.of(studyClass));
        when(members.findByStudyClassIdAndStudentId(100L, 20L)).thenReturn(
            Optional.of(new ClassMember().status(ClassMemberStatus.ACTIVE.name()))
        );
        when(attempts.findByIdForUpdate(300L)).thenReturn(Optional.of(attempt));
        when(monitoringConsent.mayMonitor(20L)).thenReturn(true);

        List<ProctorEvent> storedEvents = new ArrayList<>();
        when(proctorEvents.saveAndFlush(any(ProctorEvent.class))).thenAnswer(inv -> {
            ProctorEvent ev = inv.getArgument(0);
            ev.setId((long) (storedEvents.size() + 1));
            storedEvents.add(ev);
            return ev;
        });
        when(proctorEvents.findByAttemptIdOrderByOccurredAtDesc(300L)).thenAnswer(inv -> List.copyOf(storedEvents));
        var link = new ParentStudentLink().parent(parent).student(student).status("LINKED").guardianVerificationStatus("CONFIRMED");
        link.grantMonitoringConsent(Instant.now(), MonitoringConsentService.VERSION);
        when(parentLinks.findActiveParentsByStudentId(20L, "LINKED")).thenReturn(List.of(link));

        var first = service.recordViolation(100L, 200L, 300L, new ClassExamDTO.RecordViolationRequest("TAB_SWITCH", "Rời tab"));
        assertThat(first.violationCount()).isEqualTo(1);
        assertThat(first.monitoringStatus()).isEqualTo("WARNING");
        assertThat(first.locked()).isFalse();
        assertThat(first.parentNotified()).isFalse();

        storedEvents.getLast().setOccurredAt(Instant.now().minusSeconds(5));
        var second = service.recordViolation(100L, 200L, 300L, new ClassExamDTO.RecordViolationRequest("WINDOW_BLUR", "Mất focus"));
        assertThat(second.violationCount()).isEqualTo(2);
        assertThat(second.monitoringStatus()).isEqualTo("ALERT");
        assertThat(second.locked()).isFalse();
        assertThat(second.parentNotified()).isTrue();
        verify(notificationService).createAndSendNotification(
            eq(parent),
            contains("Cảnh báo vi phạm"),
            contains("2 lần vi phạm"),
            eq(NotificationCategory.CLASSROOM),
            eq("EXAM_VIOLATION_ALERT"),
            eq("/parent"),
            eq("EXAM_ATTEMPT"),
            eq(300L)
        );
        verify(mailService).sendEmail(
            eq("parent@example.com"),
            contains("Cảnh báo vi phạm"),
            contains("2 lần vi phạm"),
            eq(false),
            eq(false)
        );

        storedEvents.getLast().setOccurredAt(Instant.now().minusSeconds(5));
        var third = service.recordViolation(
            100L,
            200L,
            300L,
            new ClassExamDTO.RecordViolationRequest("FULLSCREEN_EXIT", "Thoát fullscreen")
        );
        assertThat(third.violationCount()).isEqualTo(3);
        assertThat(third.monitoringStatus()).isEqualTo("LOCKED");
        assertThat(third.locked()).isTrue();
        verify(examService).forceCompleteAttempt(attempt);
    }

    @Test
    void stopsMonitoringAfterConsentIsRevokedWithoutEndingTheAttempt() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student", "unused"));
        when(users.findOneByLogin("student")).thenReturn(Optional.of(student));
        when(classes.findById(100L)).thenReturn(Optional.of(studyClass));
        when(members.findByStudyClassIdAndStudentId(100L, 20L)).thenReturn(
            Optional.of(new ClassMember().status(ClassMemberStatus.ACTIVE.name()))
        );
        when(attempts.findByIdForUpdate(300L)).thenReturn(Optional.of(attempt));

        var heartbeat = service.heartbeat(100L, 200L, 300L);
        assertThat(heartbeat.status()).isEqualTo("IN_PROGRESS");
        assertThat(heartbeat.monitoringStatus()).isEqualTo(ExamAttempt.MONITORING_DISABLED);
        assertThat(heartbeat.forceSubmitted()).isFalse();
        var event = service.recordViolation(100L, 200L, 300L, new ClassExamDTO.RecordViolationRequest("TAB_SWITCH", null));
        assertThat(event.monitoringStatus()).isEqualTo(ExamAttempt.MONITORING_DISABLED);
        assertThat(event.locked()).isFalse();
        verifyNoInteractions(proctorEvents, examService, notificationService);
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void parentSeesLinkedChildButCannotSeeUnreleasedScore() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("parent", "unused"));
        student.setAuthorities(java.util.Set.of(new com.lumi.domain.Authority().name("ROLE_STUDENT")));
        when(users.findOneByLogin("parent")).thenReturn(Optional.of(parent));
        when(parentLinks.findByParentIdWithStudent(30L)).thenReturn(
            List.of(new ParentStudentLink().parent(parent).student(student).status("LINKED"))
        );
        exam.setResultReleaseMode("AFTER_CLOSE");
        exam.setClosesAt(Instant.now().plusSeconds(60));
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(Instant.now());
        attempt.setScore(java.math.BigDecimal.valueOf(80));
        attempt.setInstructorFeedback("Nhận xét riêng");
        when(attempts.findByStudentIdInWithExamAndClass(List.of(20L))).thenReturn(List.of(attempt));
        var result = service.parentMonitoringOverview().children().getFirst().attempts().getFirst();
        assertThat(result.score()).isNull();
        assertThat(result.instructorFeedback()).isNull();
        assertThat(result.monitoringStatus()).isNull();
        assertThat(result.startTime()).isNull();
        assertThat(result.events()).isEmpty();

        exam.setClosesAt(Instant.now().minusSeconds(1));
        var published = service.parentMonitoringOverview().children().getFirst().attempts().getFirst();
        assertThat(published.score()).isEqualByComparingTo("80");
        assertThat(published.instructorFeedback()).isEqualTo("Nhận xét riêng");
    }

    @Test
    void instructorLiveMonitoringAndFeedbackWork() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("teacher", "unused"));
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(teacher));
        when(classes.findById(100L)).thenReturn(Optional.of(studyClass));
        when(exams.findById(200L)).thenReturn(Optional.of(exam));
        when(monitoringConsent.mayMonitor(20L)).thenReturn(true);
        attempt.setLastSavedAt(Instant.now());
        when(attempts.findByExamIdOrderByStartTimeDesc(200L)).thenReturn(List.of(attempt));
        ProctorEvent ev = new ProctorEvent()
            .id(1L)
            .attempt(attempt)
            .violationType("TAB_SWITCH")
            .occurredAt(Instant.now())
            .reviewStatus("PENDING");
        when(proctorEvents.findByAttemptIdInOrderByOccurredAtDesc(List.of(300L))).thenReturn(List.of(ev));

        var view = service.liveMonitoring(100L, 200L);
        assertThat(view.totalAttempts()).isEqualTo(1);
        assertThat(view.onlineCount()).isEqualTo(1);
        assertThat(view.flaggedCount()).isEqualTo(1);
        assertThat(view.attempts().getFirst().studentName()).isEqualTo("Minh An");

        when(attempts.findById(300L)).thenReturn(Optional.of(attempt));
        service.saveAttemptFeedback(100L, 200L, 300L, new ClassExamDTO.AttemptFeedbackRequest("Làm tốt phần đại số!"));
        assertThat(attempt.getInstructorFeedback()).isEqualTo("Làm tốt phần đại số!");
        verify(notificationService).createAndSendNotification(
            eq(student),
            contains("nhận xét bài kiểm tra"),
            contains("Kiểm tra giữa kỳ"),
            eq(NotificationCategory.CLASSROOM),
            eq("EXAM_FEEDBACK"),
            eq("/student/classes/100/exams/200/attempts/300/result"),
            eq("EXAM_ATTEMPT"),
            eq(300L)
        );
    }
}
