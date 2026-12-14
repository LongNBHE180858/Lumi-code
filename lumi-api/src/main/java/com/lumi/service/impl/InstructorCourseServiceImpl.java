package com.lumi.service.impl;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.*;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.NotificationService;
import com.lumi.service.criteria.CourseCriteria;
import com.lumi.service.dto.InstructorCourseDTOs.*;
import com.lumi.service.mapper.*;
import com.lumi.service.query.CourseQueryService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class InstructorCourseServiceImpl {

    private final CourseRepository courses;
    private final ChapterRepository chapters;
    private final LessonRepository lessons;
    private final CourseMaterialRepository materials;
    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final CourseReviewRequestRepository reviews;
    private final CourseMapper courseMapper;
    private final CourseQueryService courseQuery;
    private final ChapterMapper chapterMapper;
    private final LessonMapper lessonMapper;
    private final CourseMaterialMapper materialMapper;
    private final EntityManager em;
    private final com.lumi.service.storage.CourseStorageCleanup cleanup;
    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final NotificationWebSocketService notificationWebSocketService;
    private final com.lumi.service.SgkCurriculumCatalog sgkCurriculumCatalog;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeNodeRepository knowledgeNodes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeEdgeRepository knowledgeEdges;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeGraphServiceImpl knowledgeGraphService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TeacherVerificationRepository teacherVerifications;

    public InstructorCourseServiceImpl(
        CourseRepository courses,
        ChapterRepository chapters,
        LessonRepository lessons,
        CourseMaterialRepository materials,
        UserRepository users,
        UserProfileRepository profiles,
        CourseReviewRequestRepository reviews,
        CourseMapper courseMapper,
        CourseQueryService courseQuery,
        ChapterMapper chapterMapper,
        LessonMapper lessonMapper,
        CourseMaterialMapper materialMapper,
        EntityManager em,
        com.lumi.service.storage.CourseStorageCleanup cleanup,
        NotificationService notificationService,
        NotificationRepository notificationRepository,
        NotificationWebSocketService notificationWebSocketService,
        com.lumi.service.SgkCurriculumCatalog sgkCurriculumCatalog
    ) {
        this.cleanup = cleanup;
        this.courses = courses;
        this.chapters = chapters;
        this.lessons = lessons;
        this.materials = materials;
        this.users = users;
        this.profiles = profiles;
        this.reviews = reviews;
        this.courseMapper = courseMapper;
        this.courseQuery = courseQuery;
        this.chapterMapper = chapterMapper;
        this.lessonMapper = lessonMapper;
        this.materialMapper = materialMapper;
        this.em = em;
        this.notificationService = notificationService;
        this.notificationRepository = notificationRepository;
        this.notificationWebSocketService = notificationWebSocketService;
        this.sgkCurriculumCatalog = sgkCurriculumCatalog;
    }

    private User currentInstructor() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new AccessDeniedException("Authentication required"));
        User user = users.findOneByLogin(login).orElseThrow(() -> new AccessDeniedException("Account not found"));
        boolean admin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        boolean reviewer = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.REVIEWER);
        boolean instructor = profiles
            .findOneByUserId(user.getId())
            .map(p -> p.getInstructorStatus() == InstructorApplicationStatus.ACTIVE)
            .orElse(false);
        if (!user.isActivated() || (!admin && !reviewer && !instructor)) throw new AccessDeniedException(
            "Active instructor or reviewer required"
        );
        return user;
    }

    @Transactional(readOnly = true)
    public Course owned(Long id) {
        User user = currentInstructor();
        Course course = courses.findById(id).orElseThrow(() -> missing("Course"));
        boolean admin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        boolean reviewer = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.REVIEWER);
        boolean isStaff = admin || reviewer;
        if (Boolean.TRUE.equals(course.getIsDeleted())) throw missing("Course");
        if (Boolean.TRUE.equals(course.getIsSystemCourse())) {
            if (!isStaff && !course.getAuthor().getId().equals(user.getId())) throw missing("Course");
        } else {
            if (!admin && !course.getAuthor().getId().equals(user.getId())) throw missing("Course");
        }
        return course;
    }

    // hàm ktra trc khi edit course
    public Course editable(Long id, Long version) {
        Course course = courses.findForBuilderUpdate(id).orElseThrow(() -> missing("Course"));
        User user = currentInstructor();
        boolean admin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        boolean reviewer = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.REVIEWER);
        boolean isStaff = admin || reviewer;
        if (Boolean.TRUE.equals(course.getIsDeleted())) throw missing("Course");
        if (Boolean.TRUE.equals(course.getIsSystemCourse())) {
            if (!isStaff && !course.getAuthor().getId().equals(user.getId())) throw missing("Course");
            if (course.getStatus() == RecordStatus.BLOCKED || course.getStatus() == RecordStatus.ARCHIVED) {
                throw conflict("Course is not editable");
            }
        } else {
            if (!course.getAuthor().getId().equals(user.getId())) throw missing("Course");
            if (
                course.getStatus() != RecordStatus.DRAFT || reviews.existsByCourseIdAndStatus(id, CourseReviewRequestStatus.PENDING)
            ) throw conflict("Course is not editable");
        }
        if (version == null || !version.equals(course.getVersion())) throw conflict("Stale course version; reload before saving");
        return course;
    }

    public Builder create(CreateDraft input) {
        User author = currentInstructor();
        String title = input == null || input.title() == null || input.title().isBlank() ? "Khóa học chưa đặt tên" : input.title().trim();
        boolean isSystemCourse = input != null && Boolean.TRUE.equals(input.isSystemCourse());
        boolean isStaff =
            SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN) ||
            SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.REVIEWER);
        if (isSystemCourse && !isStaff) {
            throw new AccessDeniedException("Only reviewers or administrators can create system courses");
        }
        Course course = new Course()
            .title(title)
            .author(author)
            .status(RecordStatus.DRAFT)
            .isSystemCourse(isSystemCourse)
            .isDeleted(false)
            .createdAt(Instant.now())
            .updatedAt(Instant.now());
        try {
            courses.saveAndFlush(course);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return builder(course);
    }

    @Transactional(readOnly = true)
    public Builder get(Long id) {
        return builder(owned(id));
    }

    @Transactional(readOnly = true)
    public Page<ManageCourse> list(CourseCriteria criteria, Pageable pageable) {
        User author = currentInstructor();
        Page<com.lumi.service.dto.CourseDTO> page = courseQuery.findForInstructor(criteria, pageable, author.getId());
        if (page.isEmpty()) return new PageImpl<>(List.of(), pageable, page.getTotalElements());
        Map<Long, CourseRepository.CurriculumStats> stats = courses
            .findCurriculumStats(page.getContent().stream().map(com.lumi.service.dto.CourseDTO::getId).toList())
            .stream()
            .collect(Collectors.toMap(CourseRepository.CurriculumStats::getCourseId, Function.identity()));
        return page.map(c -> {
            var s = stats.get(c.getId());
            long duration = s != null && s.getTotalDurationSeconds() != null ? s.getTotalDurationSeconds() : 0;
            return new ManageCourse(
                c.getId(),
                c.getVersion(),
                c.getTitle(),
                c.getSubject(),
                c.getGrade(),
                c.getSemester(),
                c.getBookSeries(),
                c.getStatus(),
                c.getPrice(),
                c.getAccessDurationValue(),
                c.getAccessDurationUnit(),
                c.getUpdatedAt(),
                c.getThumbnailUrl(),
                s != null && s.getChapterCount() != null ? s.getChapterCount() : 0,
                s != null && s.getLessonCount() != null ? s.getLessonCount() : 0,
                s != null && s.getVideoCount() != null ? s.getVideoCount() : 0,
                duration,
                duration / 3600.0,
                c.getIsSystemCourse()
            );
        });
    }

    @Transactional(readOnly = true)
    public Page<ManageCourse> listSystemCourses(CourseCriteria criteria, Pageable pageable) {
        currentInstructor();
        Page<com.lumi.service.dto.CourseDTO> page = courseQuery.findSystemCourses(criteria, pageable);
        if (page.isEmpty()) return new PageImpl<>(List.of(), pageable, page.getTotalElements());
        Map<Long, CourseRepository.CurriculumStats> stats = courses
            .findCurriculumStats(page.getContent().stream().map(com.lumi.service.dto.CourseDTO::getId).toList())
            .stream()
            .collect(Collectors.toMap(CourseRepository.CurriculumStats::getCourseId, Function.identity()));
        return page.map(c -> {
            var s = stats.get(c.getId());
            long duration = s != null && s.getTotalDurationSeconds() != null ? s.getTotalDurationSeconds() : 0;
            return new ManageCourse(
                c.getId(),
                c.getVersion(),
                c.getTitle(),
                c.getSubject(),
                c.getGrade(),
                c.getSemester(),
                c.getBookSeries(),
                c.getStatus(),
                c.getPrice(),
                c.getAccessDurationValue(),
                c.getAccessDurationUnit(),
                c.getUpdatedAt(),
                c.getThumbnailUrl(),
                s != null && s.getChapterCount() != null ? s.getChapterCount() : 0,
                s != null && s.getLessonCount() != null ? s.getLessonCount() : 0,
                s != null && s.getVideoCount() != null ? s.getVideoCount() : 0,
                duration,
                duration / 3600.0,
                c.getIsSystemCourse()
            );
        });
    }

    public Builder publishSystemCourse(Long id, Long version) {
        Course course = editable(id, version);
        if (!Boolean.TRUE.equals(course.getIsSystemCourse())) {
            throw invalid("Only system courses can be directly published");
        }
        Builder current = builder(course);
        if (!current.review().canSubmit()) {
            throw invalid("Complete all required review checklist items before publishing");
        }
        course.setStatus(RecordStatus.ACTIVE);
        Instant now = Instant.now();
        course.setUpdatedAt(now);
        courses.saveAndFlush(course);
        lessons.findByChapterCourseIdOrderByOrderIndexAscIdAsc(course.getId()).forEach(l -> {
            if (l.getStatus() != RecordStatus.ACTIVE) {
                l.setStatus(RecordStatus.ACTIVE);
                l.setUpdatedAt(now);
                lessons.save(l);
            }
        });
        return builder(course);
    }

    public Builder unpublishSystemCourse(Long id, Long version) {
        Course course = editable(id, version);
        if (!Boolean.TRUE.equals(course.getIsSystemCourse())) {
            throw invalid("Only system courses can be unpublished");
        }
        course.setStatus(RecordStatus.HIDDEN);
        course.setUpdatedAt(Instant.now());
        courses.saveAndFlush(course);
        return builder(course);
    }

    public Builder initFromCurriculum(Long id, boolean overwrite) {
        return initFromCurriculum(id, overwrite, null, true);
    }

    public Builder initFromCurriculum(Long id, boolean overwrite, Integer semester) {
        return initFromCurriculum(id, overwrite, semester, true);
    }

    public Builder initFromCurriculum(Long id, boolean overwrite, Integer semester, Boolean includeTags) {
        Course course = owned(id);
        if (!Boolean.TRUE.equals(course.getIsSystemCourse())) {
            throw invalid("Chỉ khóa học hệ thống (SGK) mới có thể khởi tạo theo khung mục lục chuẩn");
        }
        if (course.getStatus() == RecordStatus.BLOCKED || course.getStatus() == RecordStatus.ARCHIVED) {
            throw conflict("Khóa học không ở trạng thái có thể chỉnh sửa");
        }

        List<Chapter> existingChapters = chapters.findByCourseIdOrderByOrderIndexAscIdAsc(id);
        if (!existingChapters.isEmpty()) {
            if (!overwrite) {
                throw conflict("Khóa học đã có chương trình học. Hãy chọn ghi đè nếu bạn muốn tạo lại từ đầu.");
            }
            for (Chapter ch : existingChapters) {
                for (Lesson lesson : lessons.findByChapterIdOrderByOrderIndexAscIdAsc(ch.getId())) {
                    removeLesson(lesson);
                }
                chapters.delete(ch);
            }
            chapters.flush();
        }

        Integer targetSemester = semester != null && semester > 0 ? semester : course.getSemester();
        List<com.lumi.service.SgkCurriculumCatalog.SgkChapterTemplate> templates = sgkCurriculumCatalog.getCurriculum(
            course,
            targetSemester,
            includeTags
        );
        if (templates == null || templates.isEmpty()) {
            throw invalid("Không tìm thấy mục lục SGK phù hợp cho môn học và khối lớp này");
        }

        if (knowledgeGraphService != null) {
            knowledgeGraphService.ensureSgkNodesForCourse(course);
        }

        Map<String, KnowledgeNode> nodeByTitle = new HashMap<>();
        if (knowledgeNodes != null && course.getSubject() != null && course.getGrade() != null) {
            for (KnowledgeNode kn : knowledgeNodes.findAllWithSubjectAndGradeBySubjectIdAndGradeId(
                course.getSubject().getId(),
                course.getGrade().getId()
            )) {
                if (kn.getTitle() != null) {
                    nodeByTitle.putIfAbsent(kn.getTitle().trim().toLowerCase(), kn);
                }
            }
        }

        int chOrder = 0;
        for (var chTpl : templates) {
            KnowledgeNode chKn = nodeByTitle.get(chTpl.title().trim().toLowerCase());
            Chapter chapter = new Chapter().course(course).title(chTpl.title()).orderIndex(chOrder++).knowledgeNode(chKn);
            if (chKn != null) {
                chapter.setKnowledgeNodes(new LinkedHashSet<>(List.of(chKn)));
            }
            chapter = chapters.save(chapter);

            int lsOrder = 0;
            for (String lessonTitle : chTpl.lessonTitles()) {
                KnowledgeNode lsKn = nodeByTitle.get(lessonTitle.trim().toLowerCase());
                Lesson lesson = new Lesson()
                    .chapter(chapter)
                    .title(lessonTitle)
                    .knowledgeNode(lsKn)
                    .orderIndex(lsOrder++)
                    .contentType("DOCUMENT")
                    .status(RecordStatus.DRAFT)
                    .isPreview(chOrder == 1 && lsOrder == 1)
                    .updatedAt(Instant.now());
                if (lsKn != null) {
                    lesson.setKnowledgeNodes(new LinkedHashSet<>(List.of(lsKn)));
                }
                lessons.save(lesson);
            }
        }

        course.setUpdatedAt(Instant.now());
        courses.saveAndFlush(course);
        return changed(course);
    }

    public void delete(Long id, Long version) {
        Course course = editable(id, version);
        // Keep curriculum and stored objects intact for references and possible recovery.
        course.setIsDeleted(true);
        course.setUpdatedAt(Instant.now());
        courses.saveAndFlush(course);
    }

    public Builder basicInfo(Long id, BasicInfo input) {
        Course course = editable(id, input.version());
        course.setTitle(input.title().trim());
        course.setSubject(input.subjectId() == null ? null : em.find(Subject.class, input.subjectId()));
        if (input.subjectId() != null && course.getSubject() == null) throw invalid("subjectId not found");
        course.setGrade(input.gradeId() == null ? null : em.find(Grade.class, input.gradeId()));
        if (input.gradeId() != null && course.getGrade() == null) throw invalid("gradeId not found");
        course.setSemester(input.semester());
        if (
            input.bookSeries() != null && !input.bookSeries().isBlank() && !"Kết nối tri thức với cuộc sống".equals(input.bookSeries())
        ) throw invalid("Unsupported book series");
        course.setBookSeries(input.bookSeries());
        course.setShortDescription(input.shortDescription());
        course.setDescription(input.description());
        course.setTargetAudience(input.targetAudience());
        course.setPrerequisites(input.prerequisites());
        course.setLearningObjectives(input.learningObjectives() == null ? null : new ArrayList<>(input.learningObjectives()));
        return changed(course);
    }

    public Builder pricing(Long id, Pricing input) {
        Course course = editable(id, input.version());
        course.setPrice(input.price());
        course.setAccessDurationValue(input.accessDurationValue());
        course.setAccessDurationUnit(input.accessDurationUnit());
        // Never approximate calendar months/years as a fixed number of days.
        course.setValidDurationDays(input.accessDurationUnit() == AccessDurationUnit.DAY ? input.accessDurationValue() : null);
        return changed(course);
    }

    public Builder submitReview(Long id, SubmitReview input) {
        Course course = editable(id, input.version());
        if (!Boolean.TRUE.equals(input.confirmedRights())) throw invalid("Content rights must be confirmed");
        Builder current = builder(course);
        if (!current.review().canSubmit()) {
            boolean missingOnlyOrIncludesTax = current
                .review()
                .checks()
                .stream()
                .anyMatch(c -> "tax-verification".equals(c.code()) && c.required() && !c.complete());
            boolean otherRequiredMissing = current
                .review()
                .checks()
                .stream()
                .anyMatch(c -> !"tax-verification".equals(c.code()) && c.required() && !c.complete());
            if (missingOnlyOrIncludesTax && !otherRequiredMissing) {
                throw invalid(
                    "Khóa học có thu phí yêu cầu hồ sơ thuế & ngân hàng (CCCD/MST, STK) đã được Quản trị viên phê duyệt trước khi gửi duyệt."
                );
            }
            throw invalid("Complete all required review checklist items before submitting");
        }
        Instant now = Instant.now();
        course.setStatus(RecordStatus.PENDING);
        course.setUpdatedAt(now);
        courses.saveAndFlush(course);
        CourseReviewRequest request = new CourseReviewRequest();
        request.setCourse(course);
        request.setCourseVersion(course.getVersion());
        request.setStatus(CourseReviewRequestStatus.PENDING);
        request.setSubmissionNote(input.note() == null || input.note().isBlank() ? null : input.note().trim());
        request.setSubmittedBy(course.getAuthor());
        request.setSubmittedAt(now);
        request.setRightsConfirmedAt(now);
        reviews.saveAndFlush(request);

        // 1. Notify submitter (teacher)
        if (course.getAuthor() != null) {
            notificationService.createAndSendNotification(
                course.getAuthor(),
                "Đã gửi duyệt khóa học",
                "Khóa học \"" + course.getTitle() + "\" đã được gửi đến ban kiểm duyệt. Vui lòng chờ phản hồi.",
                NotificationCategory.COURSE,
                "COURSE_SUBMITTED",
                "/instructor/courses",
                "COURSE",
                course.getId()
            );
        }

        // 2. Notify content reviewers (admins)
        try {
            List<User> reviewers = em
                .createQuery("select distinct u from User u join u.authorities a where a.name = :role", User.class)
                .setParameter("role", AuthoritiesConstants.ADMIN)
                .getResultList();

            String authorName =
                course.getAuthor() != null
                    ? course.getAuthor().getFirstName() != null
                        ? (
                              course.getAuthor().getFirstName() +
                              " " +
                              (course.getAuthor().getLastName() != null ? course.getAuthor().getLastName() : "")
                          ).trim()
                        : course.getAuthor().getLogin()
                    : "Giảng viên";

            for (User reviewer : reviewers) {
                notificationService.createAndSendNotification(
                    reviewer,
                    "Yêu cầu duyệt khóa học mới",
                    "Giảng viên " + authorName + " vừa gửi duyệt khóa học \"" + course.getTitle() + "\".",
                    NotificationCategory.COURSE,
                    "COURSE_REVIEW_REQUEST",
                    "/admin/course-review/" + request.getId(),
                    "COURSE_REVIEW_REQUEST",
                    request.getId()
                );
            }
        } catch (Exception e) {
            // Notification dispatch failure should not prevent course submission
        }

        // 3. Real-time broadcast for reviewer detail, course builder, and course list
        try {
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-review/course/" + course.getId(),
                Map.of(
                    "courseId",
                    course.getId(),
                    "status",
                    "PENDING",
                    "action",
                    "SUBMIT_REVIEW",
                    "requestId",
                    request.getId(),
                    "courseVersion",
                    course.getVersion(),
                    "courseTitle",
                    course.getTitle()
                )
            );
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-reviews",
                Map.of(
                    "courseId",
                    course.getId(),
                    "status",
                    "PENDING",
                    "action",
                    "SUBMIT_REVIEW",
                    "requestId",
                    request.getId(),
                    "courseTitle",
                    course.getTitle()
                )
            );
        } catch (Exception e) {
            // Non-fatal
        }

        return builder(course);
    }

    public Builder withdrawReview(Long id, WithdrawReview input) {
        User user = currentInstructor();
        Course course = courses.findForBuilderUpdate(id).orElseThrow(() -> missing("Course"));
        if (Boolean.TRUE.equals(course.getIsDeleted()) || !course.getAuthor().getId().equals(user.getId())) throw missing("Course");
        if (!input.version().equals(course.getVersion())) throw conflict("Stale course version; reload before withdrawing");
        if (course.getStatus() != RecordStatus.PENDING) throw conflict("Only a pending course review can be withdrawn");
        CourseReviewRequest request = reviews.findPendingForUpdate(id).orElseThrow(() -> conflict("No pending review request"));
        request.setStatus(CourseReviewRequestStatus.WITHDRAWN);
        reviews.saveAndFlush(request);
        course.setStatus(RecordStatus.DRAFT);

        // 1. Update previous submission notifications for reviewers to show [Đã rút lại]
        try {
            List<Notification> oldNotifications = notificationRepository.findByTargetTypeAndTargetId(
                "COURSE_REVIEW_REQUEST",
                request.getId()
            );
            for (Notification oldNotif : oldNotifications) {
                if (oldNotif.getTitle() != null && !oldNotif.getTitle().startsWith("[Đã rút lại]")) {
                    oldNotif.setTitle("[Đã rút lại] " + oldNotif.getTitle());
                }
            }
            if (!oldNotifications.isEmpty()) {
                notificationRepository.saveAll(oldNotifications);
            }
        } catch (Exception e) {
            // Non-fatal
        }

        // 2. Notify content reviewers (admins) about withdrawal
        try {
            List<User> reviewers = em
                .createQuery("select u from User u join u.authorities a where a.name = 'ROLE_ADMIN'", User.class)
                .getResultList();
            for (User reviewer : reviewers) {
                notificationService.createAndSendNotification(
                    reviewer,
                    "Yêu cầu duyệt đã rút lại",
                    (user.getFirstName() != null ? user.getFirstName() : user.getLogin()) +
                        " đã rút lại yêu cầu duyệt khóa học: " +
                        course.getTitle() +
                        " để chỉnh sửa thêm.",
                    NotificationCategory.COURSE,
                    "COURSE_REVIEW_WITHDRAWN",
                    "/admin/course-review/" + request.getId(),
                    "COURSE_REVIEW_REQUEST",
                    request.getId()
                );
            }
        } catch (Exception e) {
            // Non-fatal
        }

        // 3. Notify the instructor themselves
        try {
            notificationService.createAndSendNotification(
                user,
                "Đã rút lại yêu cầu duyệt",
                "Bạn đã rút lại yêu cầu duyệt khóa học: " + course.getTitle() + ". Khóa học đã chuyển về trạng thái bản nháp.",
                NotificationCategory.COURSE,
                "COURSE_WITHDRAWN",
                "/instructor/courses",
                "COURSE",
                course.getId()
            );
        } catch (Exception e) {
            // Non-fatal
        }

        // 4. Real-time broadcast to review detail topic for any reviewer currently inspecting the course
        try {
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-review/" + request.getId(),
                Map.of(
                    "id",
                    request.getId(),
                    "courseId",
                    course.getId(),
                    "status",
                    "WITHDRAWN",
                    "action",
                    "WITHDRAWN",
                    "courseTitle",
                    course.getTitle()
                )
            );
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-review/course/" + course.getId(),
                Map.of(
                    "id",
                    request.getId(),
                    "courseId",
                    course.getId(),
                    "status",
                    "DRAFT",
                    "action",
                    "WITHDRAW_REVIEW",
                    "courseTitle",
                    course.getTitle()
                )
            );
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-reviews",
                Map.of(
                    "courseId",
                    course.getId(),
                    "status",
                    "DRAFT",
                    "action",
                    "WITHDRAW_REVIEW",
                    "requestId",
                    request.getId(),
                    "courseTitle",
                    course.getTitle()
                )
            );
        } catch (Exception e) {
            // Non-fatal
        }

        return changed(course);
    }

    public Builder requestEdit(Long id, String reason) {
        User user = currentInstructor();
        Course course = courses.findForBuilderUpdate(id).orElseThrow(() -> missing("Course"));
        if (Boolean.TRUE.equals(course.getIsDeleted()) || !course.getAuthor().getId().equals(user.getId())) {
            throw missing("Course");
        }
        if (course.getStatus() != RecordStatus.ACTIVE && course.getStatus() != RecordStatus.HIDDEN) {
            throw conflict("Chỉ có thể yêu cầu chỉnh sửa khóa học đã xuất bản hoặc đang tạm ẩn");
        }
        if (reviews.existsByCourseIdAndStatus(id, CourseReviewRequestStatus.PENDING)) {
            throw conflict("Khóa học đang có yêu cầu duyệt chờ xử lý");
        }

        // Change status to DRAFT so that instructor can edit course contents
        course.setStatus(RecordStatus.DRAFT);
        courses.saveAndFlush(course);

        // 1. Notify Content Reviewers (admins)
        try {
            List<User> reviewers = em
                .createQuery("select u from User u join u.authorities a where a.name = 'ROLE_ADMIN'", User.class)
                .getResultList();
            String reasonText = reason != null && !reason.isBlank() ? reason.trim() : "Cập nhật nội dung khóa học";
            for (User reviewer : reviewers) {
                notificationService.createAndSendNotification(
                    reviewer,
                    "Giáo viên yêu cầu sửa khóa học",
                    (user.getFirstName() != null ? user.getFirstName() : user.getLogin()) +
                        " đã mở chỉnh sửa khóa học: '" +
                        course.getTitle() +
                        "'. Lý do: " +
                        reasonText,
                    NotificationCategory.COURSE,
                    "COURSE_EDIT_REQUESTED",
                    "/admin/course-review",
                    "COURSE",
                    course.getId()
                );
            }
        } catch (Exception e) {
            // Non-fatal
        }

        // 2. Notify instructor confirmation
        try {
            notificationService.createAndSendNotification(
                user,
                "Đã mở chế độ chỉnh sửa",
                "Khóa học '" +
                    course.getTitle() +
                    "' đã được chuyển về bản nháp để bạn chỉnh sửa. Sau khi hoàn tất cập nhật, hãy nhấn 'Gửi duyệt lại'.",
                NotificationCategory.COURSE,
                "COURSE_EDIT_OPENED",
                "/instructor/courses/" + id + "/builder",
                "COURSE",
                course.getId()
            );
        } catch (Exception e) {
            // Non-fatal
        }

        // 3. Real-time broadcast
        try {
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-review/course/" + course.getId(),
                Map.of(
                    "courseId",
                    course.getId(),
                    "status",
                    "DRAFT",
                    "action",
                    "REQUEST_EDIT",
                    "reason",
                    reason != null ? reason : "",
                    "courseTitle",
                    course.getTitle()
                )
            );
            notificationWebSocketService.broadcastToTopic(
                "/topic/course-reviews",
                Map.of("courseId", course.getId(), "status", "DRAFT", "action", "REQUEST_EDIT", "courseTitle", course.getTitle())
            );
        } catch (Exception e) {
            // Non-fatal
        }

        return changed(course);
    }

    public Builder addChapter(Long id, ChapterInput input) {
        Course course = editable(id, input.version());
        List<Chapter> list = chapters.findByCourseIdOrderByOrderIndexAscIdAsc(id);
        Chapter chapter = new Chapter().course(course).title(input.title().trim()).orderIndex(nextChapterIndex(list));
        applyKnowledgeNodes(input.knowledgeNodeId(), input.knowledgeNodeIds(), nodes -> {
            chapter.setKnowledgeNodes(nodes);
            chapter.setKnowledgeNode(nodes.isEmpty() ? null : nodes.iterator().next());
        });
        chapters.save(chapter);
        return changed(course);
    }

    public Builder updateChapter(Long id, Long chapterId, ChapterInput input) {
        Course course = editable(id, input.version());
        Chapter ch = chapter(id, chapterId);
        ch.setTitle(input.title().trim());
        applyKnowledgeNodes(input.knowledgeNodeId(), input.knowledgeNodeIds(), nodes -> {
            ch.setKnowledgeNodes(nodes);
            ch.setKnowledgeNode(nodes.isEmpty() ? null : nodes.iterator().next());
        });
        return changed(course);
    }

    public Builder deleteChapter(Long id, Long chapterId, Long version) {
        Course course = editable(id, version);
        Chapter chapter = chapter(id, chapterId);
        for (Lesson lesson : lessons.findByChapterIdOrderByOrderIndexAscIdAsc(chapterId)) removeLesson(lesson);
        chapters.delete(chapter);
        int index = 0;
        for (Chapter remaining : chapters.findByCourseIdOrderByOrderIndexAscIdAsc(id)) remaining.setOrderIndex(index++);
        return changed(course);
    }

    public Builder addLesson(Long id, Long chapterId, LessonInput input) {
        Course course = editable(id, input.version());
        Chapter chapter = chapter(id, chapterId);
        int index =
            lessons.findByChapterIdOrderByOrderIndexAscIdAsc(chapterId).stream().mapToInt(Lesson::getOrderIndex).max().orElse(-1) + 1;
        Lesson lesson = new Lesson()
            .chapter(chapter)
            .title(input.title().trim())
            .description(input.description())
            .isPreview(input.isPreview())
            .orderIndex(index)
            .contentType("DOCUMENT")
            .status(RecordStatus.DRAFT)
            .updatedAt(Instant.now());
        applyKnowledgeNodes(input.knowledgeNodeId(), input.knowledgeNodeIds(), nodes -> {
            lesson.setKnowledgeNodes(nodes);
            lesson.setKnowledgeNode(nodes.isEmpty() ? null : nodes.iterator().next());
        });
        lessons.save(lesson);
        return changed(course);
    }

    public Builder updateLesson(Long id, Long lessonId, LessonInput input) {
        Course course = editable(id, input.version());
        Lesson lesson = lesson(id, lessonId);
        lesson.setTitle(input.title().trim());
        lesson.setDescription(input.description());
        lesson.setIsPreview(input.isPreview());
        applyKnowledgeNodes(input.knowledgeNodeId(), input.knowledgeNodeIds(), nodes -> {
            lesson.setKnowledgeNodes(nodes);
            lesson.setKnowledgeNode(nodes.isEmpty() ? null : nodes.iterator().next());
        });
        lesson.setUpdatedAt(Instant.now());
        return changed(course);
    }

    private void applyKnowledgeNodes(Long singleId, List<Long> multiIds, java.util.function.Consumer<Set<KnowledgeNode>> setter) {
        if (multiIds != null) {
            if (knowledgeNodes == null) {
                setter.accept(new LinkedHashSet<>());
                return;
            }
            Set<Long> uniqueIds = multiIds
                .stream()
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toCollection(LinkedHashSet::new));
            if (uniqueIds.isEmpty()) {
                setter.accept(new LinkedHashSet<>());
                return;
            }
            Map<Long, KnowledgeNode> fetched = knowledgeNodes
                .findAllById(uniqueIds)
                .stream()
                .collect(Collectors.toMap(KnowledgeNode::getId, Function.identity()));
            Set<KnowledgeNode> ordered = new LinkedHashSet<>();
            for (Long uid : uniqueIds) {
                KnowledgeNode kn = fetched.get(uid);
                if (kn != null) ordered.add(kn);
            }
            setter.accept(ordered);
            return;
        }
        if (singleId != null) {
            if (singleId > 0 && knowledgeNodes != null) {
                knowledgeNodes
                    .findById(singleId)
                    .ifPresentOrElse(kn -> setter.accept(new LinkedHashSet<>(List.of(kn))), () -> setter.accept(new LinkedHashSet<>()));
            } else {
                setter.accept(new LinkedHashSet<>());
            }
        }
    }

    @Transactional
    public List<SgkChapterOption> getSgkOptions(Long courseId) {
        Course course = owned(courseId);
        if (course.getSubject() == null) return List.of();

        if (knowledgeGraphService != null) {
            knowledgeGraphService.ensureSgkNodesForCourse(course);
        }

        Long subjectId = course.getSubject().getId();
        Long gradeId = course.getGrade() != null ? course.getGrade().getId() : null;

        if (knowledgeNodes != null && knowledgeEdges != null && gradeId != null) {
            List<KnowledgeNode> gradeNodes = knowledgeNodes.findAllWithSubjectAndGradeBySubjectIdAndGradeId(subjectId, gradeId);
            List<KnowledgeNode> topics = gradeNodes
                .stream()
                .filter(n -> "TOPIC".equalsIgnoreCase(n.getType()))
                .sorted(
                    Comparator.comparing(KnowledgeNode::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(
                        KnowledgeNode::getId
                    )
                )
                .toList();

            if (!topics.isEmpty()) {
                Map<Long, KnowledgeNode> nodeMap = gradeNodes.stream().collect(Collectors.toMap(KnowledgeNode::getId, Function.identity()));
                List<KnowledgeEdge> edges = knowledgeEdges.findAllBySubjectId(subjectId);
                Map<Long, List<KnowledgeNode>> childrenByTopic = new HashMap<>();
                for (KnowledgeEdge e : edges) {
                    if ("CONTAINS".equalsIgnoreCase(e.getRelationType()) && e.getFromNode() != null && e.getToNode() != null) {
                        KnowledgeNode child = nodeMap.get(e.getToNode().getId());
                        if (child != null) {
                            childrenByTopic.computeIfAbsent(e.getFromNode().getId(), k -> new ArrayList<>()).add(child);
                        }
                    }
                }

                return topics
                    .stream()
                    .map(topic -> {
                        List<SgkLessonOption> lessonOpts = childrenByTopic
                            .getOrDefault(topic.getId(), List.of())
                            .stream()
                            .sorted(
                                Comparator.comparing(
                                    KnowledgeNode::getOrderIndex,
                                    Comparator.nullsLast(Comparator.naturalOrder())
                                ).thenComparing(KnowledgeNode::getId)
                            )
                            .map(ls -> new SgkLessonOption(ls.getId(), ls.getTitle(), ls.getOrderIndex()))
                            .toList();
                        return new SgkChapterOption(topic.getId(), topic.getTitle(), topic.getSemester(), lessonOpts);
                    })
                    .toList();
            }
        }

        // Fallback to static SgkCurriculumCatalog if no Grade or no KG nodes exist yet
        Integer targetSemester = course.getSemester() != null && course.getSemester() > 0 ? course.getSemester() : null;
        List<com.lumi.service.SgkCurriculumCatalog.SgkChapterTemplate> templates = sgkCurriculumCatalog.getCurriculum(
            course,
            targetSemester,
            true
        );
        List<SgkChapterOption> fallback = new ArrayList<>();
        for (var chTpl : templates) {
            List<SgkLessonOption> lsOpts = new ArrayList<>();
            int idx = 1;
            for (String lt : chTpl.lessonTitles()) {
                lsOpts.add(new SgkLessonOption(null, lt, idx++));
            }
            fallback.add(new SgkChapterOption(null, chTpl.title(), targetSemester, lsOpts));
        }
        return fallback;
    }

    public Builder deleteLesson(Long id, Long lessonId, Long version) {
        Course course = editable(id, version);
        Lesson lesson = lesson(id, lessonId);
        Long chapterId = lesson.getChapter().getId();
        removeLesson(lesson);
        int index = 0;
        for (Lesson remaining : lessons.findByChapterIdOrderByOrderIndexAscIdAsc(chapterId)) remaining.setOrderIndex(index++);
        return changed(course);
    }

    private void removeLesson(Lesson lesson) {
        for (String entity : List.of("StudentNote", "AiConversation", "Discussion")) {
            Long count = em
                .createQuery("select count(x) from " + entity + " x where x.lesson.id = :id", Long.class)
                .setParameter("id", lesson.getId())
                .getSingleResult();
            if (count > 0) throw conflict("Lesson has learning activity and cannot be deleted");
        }
        for (CourseMaterial material : materials.findByLessonIdOrderByOrderIndexAscIdAsc(lesson.getId())) removeMaterial(material);
        cleanup.afterCommit(lesson.getVideoUrl());
        lessons.delete(lesson);
    }

    private void removeMaterial(CourseMaterial material) {
        em.createQuery("delete from PdfChunk p where p.material.id = :id").setParameter("id", material.getId()).executeUpdate();
        cleanup.afterCommit(material.getFileUrl());
        materials.delete(material);
    }

    public Builder reorder(Long id, CurriculumOrder input) {
        Course course = editable(id, input.version());
        Map<Long, Chapter> chapterMap = chapters
            .findByCourseIdOrderByOrderIndexAscIdAsc(id)
            .stream()
            .collect(Collectors.toMap(Chapter::getId, Function.identity()));
        Map<Long, Lesson> lessonMap = lessons
            .findByChapterCourseIdOrderByOrderIndexAscIdAsc(id)
            .stream()
            .collect(Collectors.toMap(Lesson::getId, Function.identity()));
        List<Long> chapterIds = input.chapters().stream().map(ChapterOrder::id).toList();
        List<Long> lessonIds = input
            .chapters()
            .stream()
            .flatMap(c -> c.lessonIds().stream())
            .toList();
        exactIds(chapterIds, chapterMap.keySet());
        exactIds(lessonIds, lessonMap.keySet());
        for (int i = 0; i < input.chapters().size(); i++) {
            ChapterOrder node = input.chapters().get(i);
            Chapter chapter = chapterMap.get(node.id());
            chapter.setOrderIndex(i);
            for (int j = 0; j < node.lessonIds().size(); j++) {
                Lesson lesson = lessonMap.get(node.lessonIds().get(j));
                lesson.setChapter(chapter);
                lesson.setOrderIndex(j);
            }
        }
        return changed(course);
    }

    public Builder renameMaterial(Long id, Long lessonId, Long materialId, MaterialInput input) {
        Course course = editable(id, input.version());
        material(id, lessonId, materialId).setDisplayName(input.displayName());
        return changed(course);
    }

    public Builder moveLesson(Long courseId, Long lessonId, MoveLesson input) {
        Course course = editable(courseId, input.version());
        Lesson moving = lesson(courseId, lessonId);
        Chapter target = chapter(courseId, input.chapterId());
        Long sourceId = moving.getChapter().getId();
        if (sourceId.equals(target.getId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose another chapter");
        List<Lesson> targetLessons = lessons.findByChapterIdOrderByOrderIndexAscIdAsc(target.getId());
        Set<String> titles = targetLessons
            .stream()
            .map(l -> l.getTitle().trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
        String title = uniqueLessonTitle(moving.getTitle().trim(), titles);
        // FE hiển thị tên này trước khi xác nhận. Nếu khác, không đổi tên âm thầm.
        if (!title.equals(input.title())) throw conflict("Lesson title changed; reload and confirm the new title");
        List<Lesson> sourceLessons = lessons.findByChapterIdOrderByOrderIndexAscIdAsc(sourceId);
        moving.setTitle(title);
        moving.setChapter(target);
        moving.setOrderIndex(targetLessons.stream().mapToInt(Lesson::getOrderIndex).max().orElse(-1) + 1);
        int index = 0;
        for (Lesson remaining : sourceLessons) {
            if (!remaining.getId().equals(lessonId)) remaining.setOrderIndex(index++);
        }
        return changed(course);
    }

    private String uniqueLessonTitle(String title, Set<String> existing) {
        if (!existing.contains(title.toLowerCase(Locale.ROOT))) return title;
        var match = java.util.regex.Pattern.compile("^(.*?)\\s*\\((\\d+)\\)$").matcher(title);
        String root = title;
        java.math.BigInteger index = java.math.BigInteger.ONE;
        if (match.matches()) {
            root = match.group(1).trim();
            index = new java.math.BigInteger(match.group(2)).add(java.math.BigInteger.ONE);
        }
        while (true) {
            String suffix = " (" + index + ")";
            String candidate = root.substring(0, Math.min(root.length(), 255 - suffix.length())).stripTrailing() + suffix;
            if (!existing.contains(candidate.toLowerCase(Locale.ROOT))) return candidate;
            index = index.add(java.math.BigInteger.ONE);
        }
    }

    public Builder reorderMaterials(Long id, Long lessonId, MaterialOrder input) {
        Course course = editable(id, input.version());
        lesson(id, lessonId);
        Map<Long, CourseMaterial> map = materials
            .findByLessonIdOrderByOrderIndexAscIdAsc(lessonId)
            .stream()
            .collect(Collectors.toMap(CourseMaterial::getId, Function.identity()));
        exactIds(input.materialIds(), map.keySet());
        for (int i = 0; i < input.materialIds().size(); i++) map.get(input.materialIds().get(i)).setOrderIndex(i);
        return changed(course);
    }

    public Builder deleteMaterial(Long id, Long lessonId, Long materialId, Long version) {
        Course course = editable(id, version);
        removeMaterial(material(id, lessonId, materialId));
        int index = 0;
        for (CourseMaterial material : materials.findByLessonIdOrderByOrderIndexAscIdAsc(lessonId)) material.setOrderIndex(index++);
        return changed(course);
    }

    public Chapter chapter(Long courseId, Long chapterId) {
        Chapter chapter = chapters.findById(chapterId).orElseThrow(() -> missing("Chapter"));
        if (!chapter.getCourse().getId().equals(courseId)) throw missing("Chapter");
        return chapter;
    }

    public Lesson lesson(Long courseId, Long lessonId) {
        Lesson lesson = lessons.findById(lessonId).orElseThrow(() -> missing("Lesson"));
        if (!lesson.getChapter().getCourse().getId().equals(courseId)) throw missing("Lesson");
        return lesson;
    }

    public CourseMaterial material(Long courseId, Long lessonId, Long materialId) {
        lesson(courseId, lessonId);
        CourseMaterial material = materials.findById(materialId).orElseThrow(() -> missing("Material"));
        if (!material.getLesson().getId().equals(lessonId)) throw missing("Material");
        return material;
    }

    public Builder changed(Course course) {
        course.setUpdatedAt(Instant.now());
        courses.saveAndFlush(course);
        return builder(course);
    }

    private Builder builder(Course course) {
        List<Chapter> chapterList = chapters.findByCourseIdOrderByOrderIndexAscIdAsc(course.getId());
        List<Lesson> lessonList = lessons.findByChapterCourseIdOrderByOrderIndexAscIdAsc(course.getId());
        List<CourseMaterial> materialList = materials.findByLessonChapterCourseIdOrderByOrderIndexAscIdAsc(course.getId());
        List<ChapterNode> nodes = chapterList
            .stream()
            .map(chapter ->
                new ChapterNode(
                    chapterMapper.toDto(chapter),
                    lessonList
                        .stream()
                        .filter(l -> l.getChapter().getId().equals(chapter.getId()))
                        .map(lesson ->
                            new LessonNode(
                                lessonMapper.toDto(lesson),
                                materialList
                                    .stream()
                                    .filter(m -> m.getLesson().getId().equals(lesson.getId()))
                                    .map(materialMapper::toDto)
                                    .toList()
                            )
                        )
                        .toList()
                )
            )
            .toList();
        var courseDto = courseMapper.toDto(course);
        var latest = reviews.findFirstByCourseIdOrderBySubmittedAtDescIdDesc(course.getId()).orElse(null);
        String taxVerificationStatus = "UNVERIFIED";
        String taxRejectionReason = null;
        if (teacherVerifications != null && course.getAuthor() != null && course.getAuthor().getId() != null) {
            var taxRecord = teacherVerifications.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(course.getAuthor().getId());
            if (taxRecord.isPresent()) {
                if (taxRecord.orElseThrow().getVerificationStatus() != null) {
                    taxVerificationStatus = taxRecord.orElseThrow().getVerificationStatus();
                }
                taxRejectionReason = taxRecord.orElseThrow().getRejectionReason();
            }
        }
        return new Builder(
            courseDto,
            nodes,
            lessonList.size(),
            materialList.size(),
            (int) lessonList
                .stream()
                .filter(l -> l.getVideoUrl() != null)
                .count(),
            CourseReviewChecklistImpl.evaluate(courseDto, nodes, latest, taxVerificationStatus, taxRejectionReason)
        );
    }

    private int nextChapterIndex(List<Chapter> list) {
        return list.stream().mapToInt(Chapter::getOrderIndex).max().orElse(-1) + 1;
    }

    private void exactIds(List<Long> ids, Set<Long> expected) {
        if (ids.size() != expected.size() || new HashSet<>(ids).size() != ids.size() || !new HashSet<>(ids).equals(expected)) throw invalid(
            "IDs must include every current item exactly once, from this course only"
        );
    }

    private ResponseStatusException missing(String entity) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, entity + " not found");
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
