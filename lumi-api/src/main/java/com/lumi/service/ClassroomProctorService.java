package com.lumi.service;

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
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ClassroomProctorService {

    private static final Logger LOG = LoggerFactory.getLogger(ClassroomProctorService.class);
    private static final Set<String> ALLOWED_VIOLATIONS = Set.of(
        "TAB_SWITCH",
        "WINDOW_BLUR",
        "FULLSCREEN_EXIT",
        "FORBIDDEN_SHORTCUT",
        "CONTEXT_MENU"
    );
    private static final Set<String> ALLOWED_REVIEW_STATUSES = Set.of("CONFIRMED", "DISMISSED", "PENDING");
    private static final Duration ONLINE_WINDOW = Duration.ofSeconds(30);

    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ExamRepository exams;
    private final ExamAttemptRepository attempts;
    private final ProctorEventRepository proctorEvents;
    private final ParentStudentLinkRepository parentLinks;
    private final UserRepository users;
    private final NotificationService notificationService;
    private final MailService mailService;
    private final ClassroomExamService examService;
    private final MonitoringConsentService monitoringConsent;

    public ClassroomProctorService(
        StudyClassRepository classes,
        ClassMemberRepository members,
        ExamRepository exams,
        ExamAttemptRepository attempts,
        ProctorEventRepository proctorEvents,
        ParentStudentLinkRepository parentLinks,
        UserRepository users,
        NotificationService notificationService,
        MailService mailService,
        ClassroomExamService examService,
        MonitoringConsentService monitoringConsent
    ) {
        this.classes = classes;
        this.members = members;
        this.exams = exams;
        this.attempts = attempts;
        this.proctorEvents = proctorEvents;
        this.parentLinks = parentLinks;
        this.users = users;
        this.notificationService = notificationService;
        this.mailService = mailService;
        this.examService = examService;
        this.monitoringConsent = monitoringConsent;
    }

    public ClassExamDTO.ViolationResponse recordViolation(
        Long classId,
        Long examId,
        Long attemptId,
        ClassExamDTO.RecordViolationRequest input
    ) {
        User student = currentUser();
        StudyClass studyClass = requireJoinedClass(classId, student);
        ExamAttempt attempt = requireStudentAttempt(classId, examId, attemptId, student);
        if ("PRACTICE".equals(attempt.getExam().getAssessmentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài luyện tập không áp dụng giám sát thi");
        }
        if (!supportsMonitoring(attempt) || !monitoringConsent.mayMonitor(student.getId())) {
            return new ClassExamDTO.ViolationResponse(0, ExamAttempt.MONITORING_DISABLED, false, false, "Giám sát đã tắt.");
        }
        if ("IN_PROGRESS".equals(attempt.getStatus()) && "LOCKED".equals(attempt.getMonitoringStatus())) {
            examService.forceCompleteAttempt(attempt);
        }
        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            int count = activeViolationCount(attemptId);
            return new ClassExamDTO.ViolationResponse(
                count,
                attempt.getMonitoringStatus(),
                "LOCKED".equals(attempt.getMonitoringStatus()),
                false,
                "Lượt làm bài đã kết thúc."
            );
        }

        String normalizedType = input.violationType().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_VIOLATIONS.contains(normalizedType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại vi phạm không hợp lệ");
        }

        Instant now = Instant.now();
        if (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt())) {
            examService.forceCompleteAttempt(attempt);
            return new ClassExamDTO.ViolationResponse(
                activeViolationCount(attemptId),
                attempt.getMonitoringStatus(),
                false,
                false,
                "Đã hết thời gian làm bài."
            );
        }
        if (
            proctorEvents
                .findByAttemptIdOrderByOccurredAtDesc(attemptId)
                .stream()
                .anyMatch(event -> event.getOccurredAt() != null && event.getOccurredAt().isAfter(now.minusSeconds(2)))
        ) {
            return new ClassExamDTO.ViolationResponse(
                activeViolationCount(attemptId),
                attempt.getMonitoringStatus(),
                false,
                false,
                "Hệ thống đã ghi nhận sự kiện này."
            );
        }
        ProctorEvent event = new ProctorEvent()
            .attempt(attempt)
            .violationType(normalizedType)
            .occurredAt(now)
            .reviewStatus("PENDING")
            .reviewNote(input.detail() == null || input.detail().isBlank() ? null : input.detail().trim());
        proctorEvents.saveAndFlush(event);

        int violationCount = activeViolationCount(attemptId);
        boolean locked = false;
        boolean parentNotified = false;
        String message;

        if (violationCount >= 3) {
            attempt.setMonitoringStatus("LOCKED");
            examService.forceCompleteAttempt(attempt);
            locked = true;
            message = "Vi phạm lần " + violationCount + "/3: Hệ thống tự động khóa và nộp bài kiểm tra.";
        } else if (violationCount == 2) {
            attempt.setMonitoringStatus("ALERT");
            parentNotified = notifyParentsAboutViolation(student, studyClass, attempt.getExam(), attemptId, violationCount);
            message = parentNotified
                ? "Cảnh báo đỏ (lần 2/3): Đã ghi nhận vi phạm và gửi thông báo tới phụ huynh."
                : "Cảnh báo đỏ (lần 2/3): Đã ghi nhận vi phạm.";
        } else {
            attempt.setMonitoringStatus("WARNING");
            message = "Cảnh báo (lần 1/3): Vui lòng không rời khỏi màn hình hoặc sử dụng phím tắt bị cấm.";
        }

        attempt.setLastSavedAt(now);
        attempts.saveAndFlush(attempt);

        return new ClassExamDTO.ViolationResponse(violationCount, attempt.getMonitoringStatus(), locked, parentNotified, message);
    }

    public ClassExamDTO.HeartbeatResponse heartbeat(Long classId, Long examId, Long attemptId) {
        User student = currentUser();
        requireJoinedClass(classId, student);
        ExamAttempt attempt = requireStudentAttempt(classId, examId, attemptId, student);
        if ("PRACTICE".equals(attempt.getExam().getAssessmentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài luyện tập không áp dụng giám sát thi");
        }
        if (!supportsMonitoring(attempt) || !monitoringConsent.mayMonitor(student.getId())) {
            return new ClassExamDTO.HeartbeatResponse(attempt.getStatus(), ExamAttempt.MONITORING_DISABLED, false);
        }
        if ("IN_PROGRESS".equals(attempt.getStatus())) {
            Instant now = Instant.now();
            if (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt())) {
                examService.forceCompleteAttempt(attempt);
                return new ClassExamDTO.HeartbeatResponse(attempt.getStatus(), attempt.getMonitoringStatus(), true);
            }
            attempt.setLastSavedAt(now);
            attempts.saveAndFlush(attempt);
        }
        boolean forceSubmitted = !"IN_PROGRESS".equals(attempt.getStatus());
        return new ClassExamDTO.HeartbeatResponse(attempt.getStatus(), attempt.getMonitoringStatus(), forceSubmitted);
    }

    @Transactional(readOnly = true)
    public ClassExamDTO.ExamMonitoringView liveMonitoring(Long classId, Long examId) {
        User instructor = currentUser();
        requireOwnedClass(classId, instructor);
        Exam exam = exams
            .findById(examId)
            .filter(item -> item.getStudyClass() != null && Objects.equals(item.getStudyClass().getId(), classId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra"));

        Map<Long, Boolean> eligible = new HashMap<>();
        List<ExamAttempt> examAttempts = attempts
            .findByExamIdOrderByStartTimeDesc(examId)
            .stream()
            .filter(this::supportsMonitoring)
            .filter(attempt -> eligible.computeIfAbsent(attempt.getStudent().getId(), monitoringConsent::mayMonitor))
            .toList();
        List<Long> attemptIds = examAttempts.stream().map(ExamAttempt::getId).toList();
        Map<Long, List<ProctorEvent>> eventsByAttempt = attemptIds.isEmpty()
            ? Map.of()
            : proctorEvents
                  .findByAttemptIdInOrderByOccurredAtDesc(attemptIds)
                  .stream()
                  .collect(Collectors.groupingBy(e -> e.getAttempt().getId()));

        Instant now = Instant.now();
        List<ClassExamDTO.LiveStudentAttempt> rows = examAttempts
            .stream()
            .map(attempt -> {
                List<ProctorEvent> evs = eventsByAttempt.getOrDefault(attempt.getId(), List.of());
                int activeCount = (int) evs
                    .stream()
                    .filter(e -> !"DISMISSED".equals(e.getReviewStatus()))
                    .count();
                Instant lastActive = attempt.getLastSavedAt() != null ? attempt.getLastSavedAt() : attempt.getStartTime();
                boolean online =
                    "IN_PROGRESS".equals(attempt.getStatus()) &&
                    lastActive != null &&
                    Duration.between(lastActive, now).compareTo(ONLINE_WINDOW) <= 0;
                User student = attempt.getStudent();
                String fullName = displayName(student);
                return new ClassExamDTO.LiveStudentAttempt(
                    attempt.getId(),
                    student.getId(),
                    fullName,
                    student.getEmail(),
                    attempt.getStatus(),
                    attempt.getMonitoringStatus(),
                    attempt.getScore(),
                    attempt.getInstructorFeedback(),
                    attempt.getStartTime(),
                    lastActive,
                    online,
                    activeCount,
                    evs
                        .stream()
                        .map(e ->
                            new ClassExamDTO.ProctorEventView(
                                e.getId(),
                                e.getViolationType(),
                                e.getOccurredAt(),
                                e.getReviewStatus(),
                                e.getReviewedAt(),
                                e.getReviewNote()
                            )
                        )
                        .toList()
                );
            })
            .toList();

        int onlineCount = (int) rows.stream().filter(ClassExamDTO.LiveStudentAttempt::online).count();
        int flaggedCount = (int) rows
            .stream()
            .filter(r -> r.violationCount() > 0)
            .count();
        int lockedCount = (int) rows
            .stream()
            .filter(r -> "LOCKED".equals(r.monitoringStatus()))
            .count();

        return new ClassExamDTO.ExamMonitoringView(
            exam.getId(),
            exam.getTitle(),
            rows.size(),
            onlineCount,
            flaggedCount,
            lockedCount,
            rows
        );
    }

    public ClassExamDTO.ProctorEventView reviewViolation(
        Long classId,
        Long examId,
        Long eventId,
        ClassExamDTO.ReviewViolationRequest input
    ) {
        User instructor = currentUser();
        requireOwnedClass(classId, instructor);
        ProctorEvent event = proctorEvents
            .findById(eventId)
            .filter(
                e ->
                    e.getAttempt() != null &&
                    e.getAttempt().getExam() != null &&
                    Objects.equals(e.getAttempt().getExam().getId(), examId) &&
                    e.getAttempt().getExam().getStudyClass() != null &&
                    Objects.equals(e.getAttempt().getExam().getStudyClass().getId(), classId)
            )
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện vi phạm"));

        String status = input.reviewStatus().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_REVIEW_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái duyệt vi phạm không hợp lệ");
        }
        ExamAttempt attempt = attempts
            .findByIdForUpdate(event.getAttempt().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));
        requireAttemptMonitoring(attempt);
        event.setReviewStatus(status);
        event.setReviewedAt(Instant.now());
        event.setReviewedBy(instructor);
        if (input.reviewNote() != null) {
            event.setReviewNote(input.reviewNote().isBlank() ? null : input.reviewNote().trim());
        }
        proctorEvents.saveAndFlush(event);

        int activeCount = activeViolationCount(attempt.getId());
        if (!"LOCKED".equals(attempt.getMonitoringStatus())) {
            attempt.setMonitoringStatus(activeCount >= 2 ? "ALERT" : activeCount == 1 ? "WARNING" : "NORMAL");
            attempts.saveAndFlush(attempt);
        }

        return new ClassExamDTO.ProctorEventView(
            event.getId(),
            event.getViolationType(),
            event.getOccurredAt(),
            event.getReviewStatus(),
            event.getReviewedAt(),
            event.getReviewNote()
        );
    }

    public void saveAttemptFeedback(Long classId, Long examId, Long attemptId, ClassExamDTO.AttemptFeedbackRequest input) {
        User instructor = currentUser();
        StudyClass studyClass = requireOwnedClass(classId, instructor);
        ExamAttempt attempt = attempts
            .findById(attemptId)
            .filter(
                a ->
                    a.getExam() != null &&
                    Objects.equals(a.getExam().getId(), examId) &&
                    a.getExam().getStudyClass() != null &&
                    Objects.equals(a.getExam().getStudyClass().getId(), classId)
            )
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));

        String feedback = input.feedback() == null || input.feedback().isBlank() ? null : input.feedback().trim();
        attempt.setInstructorFeedback(feedback);
        attempts.saveAndFlush(attempt);

        if (feedback != null && attempt.getStudent() != null) {
            try {
                notificationService.createAndSendNotification(
                    attempt.getStudent(),
                    "Giáo viên đã nhận xét bài kiểm tra",
                    "Giáo viên vừa gửi nhận xét cho bài \"" + attempt.getExam().getTitle() + "\" trong lớp " + studyClass.getName() + ".",
                    NotificationCategory.CLASSROOM,
                    "EXAM_FEEDBACK",
                    "/student/classes/" + classId + "/exams/" + examId + "/attempts/" + attemptId + "/result",
                    "EXAM_ATTEMPT",
                    attemptId
                );
            } catch (Exception ex) {
                LOG.warn(
                    "Không gửi được thông báo nhận xét bài kiểm tra cho học sinh {}: {}",
                    attempt.getStudent().getId(),
                    ex.getMessage()
                );
            }
        }
    }

    public ClassExamDTO.LiveStudentAttempt forceSubmitAttempt(Long classId, Long examId, Long attemptId) {
        User instructor = currentUser();
        StudyClass studyClass = requireOwnedClass(classId, instructor);
        ExamAttempt attempt = attempts
            .findByIdForUpdate(attemptId)
            .filter(
                a ->
                    a.getExam() != null &&
                    Objects.equals(a.getExam().getId(), examId) &&
                    a.getExam().getStudyClass() != null &&
                    Objects.equals(a.getExam().getStudyClass().getId(), classId)
            )
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));
        requireAttemptMonitoring(attempt);

        if ("IN_PROGRESS".equals(attempt.getStatus())) {
            examService.forceCompleteAttempt(attempt);
            attempt.setMonitoringStatus("LOCKED");
            attempts.saveAndFlush(attempt);

            if (attempt.getStudent() != null) {
                try {
                    notificationService.createAndSendNotification(
                        attempt.getStudent(),
                        "Bài kiểm tra đã được giáo viên thu ngay lập tức",
                        "Giáo viên đã kết thúc và nộp bài \"" + attempt.getExam().getTitle() + "\" trong lớp " + studyClass.getName() + ".",
                        NotificationCategory.CLASSROOM,
                        "EXAM_FORCE_SUBMITTED",
                        "/student/classes/" + classId + "/exams/" + examId + "/attempts/" + attemptId + "/result",
                        "EXAM_ATTEMPT",
                        attemptId
                    );
                } catch (Exception ex) {
                    LOG.warn("Không gửi được thông báo thu bài tới học sinh {}: {}", attempt.getStudent().getId(), ex.getMessage());
                }
            }
        }

        List<ProctorEvent> evs = proctorEvents.findByAttemptIdOrderByOccurredAtDesc(attempt.getId());
        int activeCount = (int) evs
            .stream()
            .filter(e -> !"DISMISSED".equals(e.getReviewStatus()))
            .count();
        User student = attempt.getStudent();
        return new ClassExamDTO.LiveStudentAttempt(
            attempt.getId(),
            student.getId(),
            displayName(student),
            student.getEmail(),
            attempt.getStatus(),
            attempt.getMonitoringStatus(),
            attempt.getScore(),
            attempt.getInstructorFeedback(),
            attempt.getStartTime(),
            attempt.getLastSavedAt() != null ? attempt.getLastSavedAt() : attempt.getStartTime(),
            false,
            activeCount,
            evs
                .stream()
                .map(e ->
                    new ClassExamDTO.ProctorEventView(
                        e.getId(),
                        e.getViolationType(),
                        e.getOccurredAt(),
                        e.getReviewStatus(),
                        e.getReviewedAt(),
                        e.getReviewNote()
                    )
                )
                .toList()
        );
    }

    public ClassExamDTO.MonitoringConsent updateMonitoringConsent(Long linkId, boolean grant, String version) {
        return monitoringConsent.update(currentUser(), linkId, grant, version);
    }

    @Transactional(readOnly = true)
    public ClassExamDTO.ParentMonitoringView parentMonitoringOverview() {
        User parent = currentUser();
        List<ParentStudentLink> links = parentLinks
            .findByParentIdWithStudent(parent.getId())
            .stream()
            .filter(link -> "LINKED".equals(link.getStatus()) && link.getRevokedAt() == null && link.getStudent() != null)
            .filter(
                link ->
                    link.getStudent().isActivated() &&
                    link
                        .getStudent()
                        .getAuthorities()
                        .stream()
                        .anyMatch(role -> AuthoritiesConstants.STUDENT.equals(role.getName()))
            )
            .toList();
        if (links.isEmpty()) {
            return new ClassExamDTO.ParentMonitoringView(List.of());
        }

        Map<Long, ParentStudentLink> childLinks = links
            .stream()
            .collect(
                Collectors.toMap(
                    link -> link.getStudent().getId(),
                    link -> link,
                    (first, second) ->
                        MonitoringConsentService.hasConsent(first) ||
                        (!MonitoringConsentService.hasConsent(second) && MonitoringConsentService.verifiedLink(first))
                            ? first
                            : second
                )
            );
        List<User> students = links.stream().map(ParentStudentLink::getStudent).distinct().toList();
        List<Long> studentIds = students.stream().map(User::getId).toList();
        List<ExamAttempt> allAttempts = attempts.findByStudentIdInWithExamAndClass(studentIds);
        List<Long> attemptIds = allAttempts
            .stream()
            .filter(attempt -> MonitoringConsentService.hasConsent(childLinks.get(attempt.getStudent().getId())))
            .filter(this::supportsMonitoring)
            .map(ExamAttempt::getId)
            .toList();

        Map<Long, List<ProctorEvent>> eventsByAttempt = attemptIds.isEmpty()
            ? Map.of()
            : proctorEvents
                  .findByAttemptIdInOrderByOccurredAtDesc(attemptIds)
                  .stream()
                  .collect(Collectors.groupingBy(e -> e.getAttempt().getId()));

        Map<Long, List<ExamAttempt>> attemptsByStudent = allAttempts
            .stream()
            .filter(a -> a.getStudent() != null)
            .collect(Collectors.groupingBy(a -> a.getStudent().getId()));

        List<ClassExamDTO.ParentChildOverview> children = students
            .stream()
            .map(student -> {
                var consent = monitoringConsent.status(childLinks.get(student.getId()));
                boolean canSeeMonitoring = MonitoringConsentService.hasConsent(childLinks.get(student.getId()));
                List<ExamAttempt> childAttempts = attemptsByStudent.getOrDefault(student.getId(), List.of());
                List<ClassExamDTO.ParentChildAttemptView> attemptViews = childAttempts
                    .stream()
                    .filter(
                        attempt ->
                            attempt.getExam().getStudyClass() != null &&
                            !Boolean.TRUE.equals(attempt.getExam().getStudyClass().getIsDeleted())
                    )
                    .filter(
                        attempt ->
                            canSeeMonitoring ||
                            !"IN_PROGRESS".equals(attempt.getStatus()) ||
                            "PRACTICE".equals(attempt.getExam().getAssessmentType())
                    )
                    .map(attempt -> {
                        List<ProctorEvent> evs = eventsByAttempt.getOrDefault(attempt.getId(), List.of());
                        int activeViolations = (int) evs
                            .stream()
                            .filter(e -> !"DISMISSED".equals(e.getReviewStatus()))
                            .count();
                        Exam exam = attempt.getExam();
                        StudyClass studyClass = exam != null ? exam.getStudyClass() : null;
                        boolean showMonitoring = canSeeMonitoring && supportsMonitoring(attempt);
                        return new ClassExamDTO.ParentChildAttemptView(
                            attempt.getId(),
                            studyClass != null ? studyClass.getId() : null,
                            studyClass != null ? studyClass.getName() : "Khóa học / Lớp học",
                            exam != null ? exam.getId() : null,
                            exam != null ? exam.getTitle() : "Bài kiểm tra",
                            exam != null && "PRACTICE".equals(exam.getAssessmentType()) ? "PRACTICE" : "EXAM",
                            attempt.getStatus(),
                            showMonitoring ? attempt.getMonitoringStatus() : null,
                            ClassroomExamService.isScoreReleased(attempt, exam, Instant.now()) ? attempt.getScore() : null,
                            ClassroomExamService.isScoreReleased(attempt, exam, Instant.now()) ? attempt.getInstructorFeedback() : null,
                            showMonitoring ? attempt.getStartTime() : null,
                            attempt.getSubmittedAt(),
                            activeViolations,
                            evs
                                .stream()
                                .map(e ->
                                    new ClassExamDTO.ProctorEventView(
                                        e.getId(),
                                        e.getViolationType(),
                                        e.getOccurredAt(),
                                        e.getReviewStatus(),
                                        e.getReviewedAt(),
                                        e.getReviewNote()
                                    )
                                )
                                .toList()
                        );
                    })
                    .toList();

                int totalViolations = attemptViews.stream().mapToInt(ClassExamDTO.ParentChildAttemptView::violationCount).sum();
                int lockedAttempts = (int) attemptViews
                    .stream()
                    .filter(a -> "LOCKED".equals(a.monitoringStatus()))
                    .count();
                return new ClassExamDTO.ParentChildOverview(
                    student.getId(),
                    displayName(student),
                    student.getEmail(),
                    attemptViews.size(),
                    totalViolations,
                    lockedAttempts,
                    attemptViews,
                    consent
                );
            })
            .toList();

        return new ClassExamDTO.ParentMonitoringView(children);
    }

    public ClassExamDTO.StudentRemarkResponse saveStudentRemark(Long classId, Long studentId, ClassExamDTO.StudentRemarkRequest input) {
        User instructor = currentUser();
        StudyClass studyClass = requireOwnedClass(classId, instructor);
        ClassMember member = members
            .findByStudyClassIdAndStudentId(classId, studentId)
            .filter(item -> ClassMemberStatus.ACTIVE.name().equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy học sinh trong lớp"));

        String remark = input.remark() == null || input.remark().isBlank() ? null : input.remark().trim();
        Instant now = Instant.now();
        member.setInstructorRemark(remark);
        member.setRemarkUpdatedAt(remark != null ? now : null);
        member.setUpdatedAt(now);
        members.saveAndFlush(member);

        if (remark != null && member.getStudent() != null) {
            try {
                notificationService.createAndSendNotification(
                    member.getStudent(),
                    "Giáo viên đã gửi nhận xét học tập",
                    "Giáo viên vừa cập nhật nhận xét về tiến độ học tập của bạn trong lớp " + studyClass.getName() + ".",
                    NotificationCategory.CLASSROOM,
                    "CLASS_PROGRESS_REMARK",
                    "/student/classes/" + classId,
                    "STUDY_CLASS",
                    classId
                );
            } catch (Exception ex) {
                LOG.warn("Không gửi được thông báo nhận xét tiến độ tới học sinh {}: {}", studentId, ex.getMessage());
            }
        }
        return new ClassExamDTO.StudentRemarkResponse(studentId, member.getInstructorRemark(), member.getRemarkUpdatedAt());
    }

    private boolean notifyParentsAboutViolation(User student, StudyClass studyClass, Exam exam, Long attemptId, int violationCount) {
        List<ParentStudentLink> links = parentLinks.findActiveParentsByStudentId(student.getId(), "LINKED");
        if (links.isEmpty()) {
            return false;
        }
        String studentName = displayName(student);
        String title = "Cảnh báo vi phạm bài kiểm tra của " + studentName;
        String content =
            "Học sinh " +
            studentName +
            " đã ghi nhận " +
            violationCount +
            " lần vi phạm quy chế trong bài kiểm tra \"" +
            exam.getTitle() +
            "\" (lớp " +
            studyClass.getName() +
            "). Nếu vi phạm lần 3, hệ thống sẽ tự động khóa và nộp bài.";
        boolean sent = false;
        for (ParentStudentLink link : links) {
            User parent = link.getParent();
            if (!MonitoringConsentService.hasConsent(link)) continue;
            try {
                notificationService.createAndSendNotification(
                    parent,
                    title,
                    content,
                    NotificationCategory.CLASSROOM,
                    "EXAM_VIOLATION_ALERT",
                    "/parent",
                    "EXAM_ATTEMPT",
                    attemptId
                );
                sent = true;
            } catch (Exception ex) {
                LOG.warn("Không gửi được thông báo vi phạm tới phụ huynh {}: {}", parent.getId(), ex.getMessage());
            }
            if (parent.getEmail() != null && !parent.getEmail().isBlank()) {
                try {
                    mailService.sendEmail(parent.getEmail(), "[LUMI] " + title, content, false, false);
                    sent = true;
                } catch (Exception ex) {
                    LOG.warn("Không gửi được email cảnh báo vi phạm tới {}: {}", parent.getEmail(), ex.getMessage());
                }
            }
        }
        return sent;
    }

    private int activeViolationCount(Long attemptId) {
        return (int) proctorEvents
            .findByAttemptIdOrderByOccurredAtDesc(attemptId)
            .stream()
            .filter(e -> !"DISMISSED".equals(e.getReviewStatus()))
            .count();
    }

    private User currentUser() {
        return users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .filter(User::isActivated)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private StudyClass requireOwnedClass(Long classId, User instructor) {
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        if (Boolean.TRUE.equals(studyClass.getIsDeleted()) || !Objects.equals(studyClass.getInstructor().getId(), instructor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không quản lý lớp này");
        }
        return studyClass;
    }

    private StudyClass requireJoinedClass(Long classId, User student) {
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        boolean activeMember = members
            .findByStudyClassIdAndStudentId(classId, student.getId())
            .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
            .isPresent();
        if (Boolean.TRUE.equals(studyClass.getIsDeleted()) || !activeMember) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không thuộc lớp học này");
        }
        return studyClass;
    }

    private boolean supportsMonitoring(ExamAttempt attempt) {
        return (
            attempt.getExam() != null &&
            !"PRACTICE".equals(attempt.getExam().getAssessmentType()) &&
            !ExamAttempt.MONITORING_DISABLED.equals(attempt.getMonitoringStatus())
        );
    }

    private void requireAttemptMonitoring(ExamAttempt attempt) {
        if (!supportsMonitoring(attempt) || !monitoringConsent.mayMonitor(attempt.getStudent().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Giám sát đã tắt cho lượt làm bài này.");
        }
    }

    private ExamAttempt requireStudentAttempt(Long classId, Long examId, Long attemptId, User student) {
        return attempts
            .findByIdForUpdate(attemptId)
            .filter(
                a ->
                    a.getStudent() != null &&
                    Objects.equals(a.getStudent().getId(), student.getId()) &&
                    a.getExam() != null &&
                    Objects.equals(a.getExam().getId(), examId) &&
                    a.getExam().getStudyClass() != null &&
                    Objects.equals(a.getExam().getStudyClass().getId(), classId)
            )
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));
    }

    private String displayName(User user) {
        String combined = (
            (user.getFirstName() == null ? "" : user.getFirstName()) +
            " " +
            (user.getLastName() == null ? "" : user.getLastName())
        ).trim();
        return combined.isEmpty() ? user.getLogin() : combined;
    }
}
