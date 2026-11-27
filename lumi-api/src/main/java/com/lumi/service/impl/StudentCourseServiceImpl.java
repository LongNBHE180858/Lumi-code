package com.lumi.service.impl;

import com.lumi.domain.Chapter;
import com.lumi.domain.Course;
import com.lumi.domain.CourseEnrollment;
import com.lumi.domain.CourseMaterial;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.Exam;
import com.lumi.domain.ExamAnswer;
import com.lumi.domain.ExamAttempt;
import com.lumi.domain.ExamQuestion;
import com.lumi.domain.Grade;
import com.lumi.domain.Lesson;
import com.lumi.domain.LessonProgress;
import com.lumi.domain.Question;
import com.lumi.domain.QuestionOption;
import com.lumi.domain.Subject;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.AccessDurationUnit;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.ChapterRepository;
import com.lumi.repository.CourseEnrollmentRepository;
import com.lumi.repository.CourseMaterialRepository;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.CourseRepository;
import com.lumi.repository.ExamAnswerRepository;
import com.lumi.repository.ExamAttemptRepository;
import com.lumi.repository.ExamQuestionRepository;
import com.lumi.repository.ExamRepository;
import com.lumi.repository.LessonProgressRepository;
import com.lumi.repository.LessonRepository;
import com.lumi.repository.QuestionOptionRepository;
import com.lumi.repository.QuestionRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.StudentCourseService;
import com.lumi.service.dto.CourseOverviewResponse.StudentAccess;
import com.lumi.service.dto.PageResponseDTO;
import com.lumi.service.dto.StudentCourseEnrollmentResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO.*;
import com.lumi.service.dto.StudentCourseListItemDTO;
import com.lumi.service.dto.StudentCourseProgressDTO;
import com.lumi.service.dto.StudentLessonCompletionResponseDTO;
import com.lumi.service.dto.StudentLessonDetailResponseDTO;
import com.lumi.service.dto.StudentLessonMediaAccessResponseDTO;
import com.lumi.service.dto.StudentLessonPositionRequestDTO;
import com.lumi.service.dto.StudentLessonProgressDTO;
import com.lumi.service.dto.StudentLessonProgressDTO.PdfPosition;
import com.lumi.service.dto.StudentPracticeDTO;
import com.lumi.service.storage.CourseObjectStorage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentCourseServiceImpl implements StudentCourseService {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    UserRepository userRepository;
    CourseRepository courseRepository;
    CourseEnrollmentRepository courseEnrollmentRepository;
    LessonRepository lessonRepository;
    LessonProgressRepository lessonProgressRepository;
    CourseObjectStorage courseObjectStorage;
    ChapterRepository chapterRepository;
    CourseMaterialRepository courseMaterialRepository;
    CourseOrderRepository courseOrderRepository;
    ExamRepository examRepository;
    ExamQuestionRepository examQuestionRepository;
    ExamAttemptRepository examAttemptRepository;
    ExamAnswerRepository examAnswerRepository;
    QuestionOptionRepository questionOptionRepository;
    QuestionRepository questionRepository;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentAccess getAccess(Long courseId) {
        User student = currentStudent();
        Course course = courseRepository
            .findOneWithEagerRelationships(courseId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        Optional<CourseEnrollment> existing = courseEnrollmentRepository.findByStudentIdAndCourseId(student.getId(), courseId);
        if (existing.isEmpty()) return StudentAccess.builder().accessStatus("NOT_ENROLLED").build();
        CourseEnrollment enrollment = existing.orElseThrow();
        Instant now = Instant.now();
        String access = getAccessStatus(course, enrollment, now);
        Instant expiresAt = enrollment.getExpiresAt();
        if ("ACTIVE".equals(access)) {
            try {
                expiresAt = validateLearningEntitlement(course, enrollment, student, now);
            } catch (ResponseStatusException exception) {
                if (exception.getStatusCode() != HttpStatus.FORBIDDEN) throw exception;
                access = "UNAVAILABLE";
            }
        }
        long total = lessonRepository
            .countActiveLessonsByCourseIds(List.of(courseId))
            .stream()
            .filter(count -> courseId.equals(count.getCourseId()))
            .mapToLong(LessonRepository.CourseLessonCount::getLessonCount)
            .findFirst()
            .orElse(0);
        var count = lessonProgressRepository
            .countStudentProgress(List.of(enrollment.getId()))
            .stream()
            .filter(item -> enrollment.getId().equals(item.getEnrollmentId()))
            .findFirst()
            .orElse(null);
        long completed = count == null ? 0 : Math.min(total, count.getCompletedLessons());
        long started = count == null ? 0 : count.getStartedLessons();
        Lesson last = enrollment.getLastAccessedLesson();
        boolean validLast =
            last != null &&
            last.getStatus() == RecordStatus.ACTIVE &&
            last.getChapter() != null &&
            last.getChapter().getCourse() != null &&
            courseId.equals(last.getChapter().getCourse().getId());
        return StudentAccess.builder()
            .accessStatus(access)
            .learningStatus(getLearningStatus(total, completed, started, validLast))
            .expiresAt(expiresAt)
            .build();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponseDTO<StudentCourseListItemDTO> list(
        int page,
        int size,
        String keyword,
        Long subjectId,
        Long gradeId,
        String learningStatus
    ) {
        if (page < 0 || size < 1 || size > 50 || (keyword != null && keyword.length() > 255)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số phân trang hoặc tìm kiếm không hợp lệ.");
        }
        if (
            (subjectId != null && subjectId <= 0) ||
            (gradeId != null && gradeId <= 0) ||
            (learningStatus != null && !List.of("NOT_STARTED", "IN_PROGRESS", "COMPLETED").contains(learningStatus))
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bộ lọc khóa học không hợp lệ.");
        }
        User student = currentStudent();
        String searchKeyword = keyword == null ? "" : keyword.trim();
        Page<CourseEnrollment> result = courseEnrollmentRepository.findStudentCourses(
            student.getId(),
            searchKeyword,
            subjectId,
            gradeId,
            learningStatus,
            PageRequest.of(page, size)
        );
        if (result.isEmpty()) return new PageResponseDTO<>(
            List.of(),
            result.getNumber(),
            result.getSize(),
            result.getTotalElements(),
            result.getTotalPages(),
            result.isFirst(),
            result.isLast()
        );

        List<Long> courseIds = result
            .getContent()
            .stream()
            .map(enrollment -> enrollment.getCourse().getId())
            .distinct()
            .toList();
        List<Long> enrollmentIds = result.getContent().stream().map(CourseEnrollment::getId).toList();
        Map<Long, Long> totals = lessonRepository
            .countActiveLessonsByCourseIds(courseIds)
            .stream()
            .collect(Collectors.toMap(LessonRepository.CourseLessonCount::getCourseId, LessonRepository.CourseLessonCount::getLessonCount));
        Map<Long, LessonProgressRepository.EnrollmentProgressCount> counts = lessonProgressRepository
            .countStudentProgress(enrollmentIds)
            .stream()
            .collect(Collectors.toMap(LessonProgressRepository.EnrollmentProgressCount::getEnrollmentId, Function.identity()));
        Instant now = Instant.now();
        return PageResponseDTO.from(result.map(e -> toItem(e, totals, counts, now)));
    }

    @Override
    @Transactional
    public StudentCourseEnrollmentResponseDTO enrollFree(Long courseId) {
        if (courseId == null || courseId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã khóa học không hợp lệ.");
        User current = currentStudent();
        // Khóa tài khoản trước, khóa học sau, cùng thứ tự với luồng mua để tránh đăng ký trùng.
        User student = userRepository
            .findForPurchaseAccess(current.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
        requireStudent(student);
        Course course = courseRepository
            .findForBuilderUpdate(courseId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        if (Boolean.TRUE.equals(course.getIsDeleted()) || course.getStatus() != RecordStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học đã công bố.");
        }
        Instant now = Instant.now();
        Optional<CourseEnrollment> existing = courseEnrollmentRepository.findByStudentIdAndCourseId(student.getId(), courseId);
        if (existing.isPresent()) {
            CourseEnrollment enrollment = existing.orElseThrow();
            if (!active(enrollment, now)) throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Quyền học đã hết hạn hoặc bị thu hồi; chưa hỗ trợ đăng ký lại."
            );
            return result(enrollment, false);
        }
        if (course.getPrice() == null || course.getPrice().signum() < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Khóa học chưa có học phí hợp lệ.");
        }
        if (course.getPrice().signum() > 0) throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Khóa học có phí cần phụ huynh mua cho con."
        );

        CourseEnrollment enrollment = new CourseEnrollment()
            .course(course)
            .student(student)
            .status("ACTIVE")
            .enrolledAt(now)
            .expiresAt(expiry(course, now))
            .updatedAt(now)
            .progressPercent(BigDecimal.ZERO);
        enrollment.setAccessSource("FREE");
        return result(courseEnrollmentRepository.saveAndFlush(enrollment), true);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentCourseLearningResponseDTO getLearning(Long courseId) {
        LearningContext context = loadLearningContext(courseId);
        List<ChapterItem> chapters = new ArrayList<>();
        long completed = 0;
        for (Chapter chapter : context.chapters) {
            List<LessonItem> chapterLessons = context.lessons
                .stream()
                .filter(lesson -> chapter.getId().equals(lesson.getChapter().getId()))
                .map(lesson -> toLearningLesson(lesson, context))
                .toList();
            long chapterCompleted = chapterLessons
                .stream()
                .filter(lesson -> "COMPLETED".equals(lesson.getStatus()))
                .count();
            completed += chapterCompleted;
            chapters.add(
                ChapterItem.builder()
                    .id(chapter.getId())
                    .title(chapter.getTitle())
                    .orderIndex(chapter.getOrderIndex())
                    .completedLessons(chapterCompleted)
                    .totalLessons(chapterLessons.size())
                    .lessons(chapterLessons)
                    .exams(assessmentItems(context, null, chapter.getId(), false))
                    .build()
            );
        }
        Long lastLessonId = validLastLessonId(context);
        Long resumeLessonId = lastLessonId;
        if (resumeLessonId == null && !context.lessons.isEmpty()) resumeLessonId = context.lessons.getFirst().getId();
        long total = context.lessons.size();
        boolean started = !context.progress.isEmpty() || lastLessonId != null;
        BigDecimal percent =
            total == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(completed)
                      .multiply(BigDecimal.valueOf(100))
                      .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        Course course = context.course;
        return StudentCourseLearningResponseDTO.builder()
            .courseId(course.getId())
            .courseVersion(course.getVersion())
            .title(course.getTitle())
            .systemCourse(Boolean.TRUE.equals(course.getIsSystemCourse()))
            .authorDisplayName(getAuthorDisplayName(course))
            .bookSeries(course.getBookSeries())
            .subjectName(course.getSubject() == null ? null : course.getSubject().getName())
            .gradeLevel(course.getGrade() == null ? null : course.getGrade().getLevel())
            .enrollmentId(context.enrollment.getId())
            .expiresAt(context.enrollment.getExpiresAt())
            .progress(
                StudentCourseProgressDTO.builder()
                    .completedLessons(completed)
                    .totalLessons(total)
                    .progressPercent(percent)
                    .learningStatus(getLearningStatus(total, completed, started ? 1 : 0, lastLessonId != null))
                    .emptyContent(total == 0)
                    .build()
            )
            .lastAccessedLessonId(lastLessonId)
            .resumeLessonId(resumeLessonId)
            .chapters(chapters)
            .courseExams(assessmentItems(context, null, null, false))
            .build();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentLessonDetailResponseDTO getLesson(Long courseId, Long lessonId) {
        if (lessonId == null || lessonId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã bài học không hợp lệ.");
        LearningContext context = loadLearningContext(courseId);
        int index = -1;
        for (int i = 0; i < context.lessons.size(); i++) {
            if (lessonId.equals(context.lessons.get(i).getId())) {
                index = i;
                break;
            }
        }
        if (index < 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học đã công bố trong khóa học này.");
        Lesson lesson = context.lessons.get(index);
        LessonItem item = toLearningLesson(lesson, context);
        StudentLessonProgressDTO position = toLessonProgress(lesson, item, context.progress.get(lessonId));
        String defaultTab = item.getAvailableTabs().isEmpty() ? null : item.getAvailableTabs().getFirst();
        if ("PDF".equals(position.getLastContentType()) && position.getPdfPosition() != null) {
            Long materialId = position.getPdfPosition().getMaterialId();
            defaultTab = item
                .getTheoryMaterials()
                .stream()
                .anyMatch(material -> materialId.equals(material.getId()))
                ? "THEORY"
                : "SUPPLEMENT";
        } else if ("VIDEO".equals(position.getLastContentType()) && item.getVideo() != null) defaultTab = "VIDEO";
        return StudentLessonDetailResponseDTO.builder()
            .courseId(courseId)
            .courseVersion(context.course.getVersion())
            .chapterId(lesson.getChapter().getId())
            .chapterTitle(lesson.getChapter().getTitle())
            .lessonNumber(index + 1)
            .totalLessons(context.lessons.size())
            .lesson(item)
            .progress(position)
            .previousLessonId(index == 0 ? null : context.lessons.get(index - 1).getId())
            .nextLessonId(index == context.lessons.size() - 1 ? null : context.lessons.get(index + 1).getId())
            .defaultTab(defaultTab)
            .build();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentLessonMediaAccessResponseDTO getMediaAccess(Long courseId, Long lessonId, String type, Long materialId) {
        LearningContext context = loadLearningContext(courseId);
        Lesson lesson = requireLearningLesson(context, lessonId);
        String reference;
        String fileName;
        if ("MATERIAL".equals(type)) {
            CourseMaterial material = requirePdfMaterial(context, lessonId, materialId);
            reference = material.getFileUrl();
            fileName = material.getFileName();
        } else if ("VIDEO".equals(type) && materialId == null) {
            reference = lesson.getVideoUrl();
            fileName = lesson.getVideoFileName();
            if (reference == null || reference.isBlank()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bài học chưa có video.");
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại nội dung hoặc mã tài liệu không hợp lệ.");
        }
        CourseObjectStorage.Access access = courseObjectStorage.access(reference, fileName, false, context.accessExpiresAt);
        if (access.expiresAt() == null || access.expiresAt().isAfter(context.accessExpiresAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Thời hạn đường dẫn vượt quyền học.");
        }
        return StudentLessonMediaAccessResponseDTO.builder()
            .url(access.url())
            .expiresAt(access.expiresAt())
            .contentRevision(contentRevision(reference))
            .build();
    }

    @Override
    @Transactional
    public StudentLessonProgressDTO savePosition(Long courseId, Long lessonId, StudentLessonPositionRequestDTO request) {
        validatePositionRequest(request);
        // Khóa course trước enrollment, cùng thứ tự với luồng đăng ký/mua và builder.
        LearningContext context = loadLearningContext(courseId, true);
        Lesson lesson = requireLearningLesson(context, lessonId);
        LessonProgress saved = context.progress.get(lessonId);
        long currentVersion = saved == null ? 0 : saved.getRowVersion();
        validatePositionVersion(currentVersion, request.getRowVersion());
        CourseMaterial pdf = validatePositionContent(context, lesson, request);

        Instant now = Instant.now();
        if (saved == null) saved = new LessonProgress()
            .enrollment(context.enrollment)
            .lesson(lesson)
            .status("IN_PROGRESS")
            .lastPositionSeconds(BigDecimal.ZERO)
            .rowVersion(0L);
        if (!"COMPLETED".equals(saved.getStatus())) saved.setStatus("IN_PROGRESS");
        if (pdf != null) {
            saved.setLastPdfMaterial(pdf);
            saved.setLastPdfPageNumber(request.getPageNumber());
            saved.setLastPdfRevision(request.getContentRevision());
        } else {
            saved.setLastPositionSeconds(request.getPositionSeconds());
            saved.setLastVideoRevision(request.getContentRevision());
        }
        saved.setLastContentType(request.getContentType());
        saved.setLastAccessedAt(now);
        saved.setRowVersion(currentVersion + 1);
        context.enrollment.setLastAccessedLesson(lesson);
        context.enrollment.setUpdatedAt(now);
        lessonProgressRepository.saveAndFlush(saved);
        courseEnrollmentRepository.save(context.enrollment);
        return toLessonProgress(lesson, toLearningLesson(lesson, context), saved);
    }

    @Override
    @Transactional
    public StudentLessonCompletionResponseDTO completeLesson(Long courseId, Long lessonId) {
        LearningContext context = loadLearningContext(courseId, true);
        Lesson lesson = requireLearningLesson(context, lessonId);
        LessonProgress saved = context.progress.get(lessonId);
        boolean changed = saved == null || !"COMPLETED".equals(saved.getStatus());
        Instant now = Instant.now();
        if (changed) {
            if (saved == null) saved = new LessonProgress()
                .enrollment(context.enrollment)
                .lesson(lesson)
                .lastPositionSeconds(BigDecimal.ZERO)
                .rowVersion(0L);
            if (saved.getRowVersion() == Long.MAX_VALUE) throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Phiên bản tiến độ không hợp lệ."
            );
            saved.setStatus("COMPLETED");
            saved.setCompletedAt(now);
            saved.setRowVersion(saved.getRowVersion() + 1);
            lessonProgressRepository.saveAndFlush(saved);
            context.progress.put(lessonId, saved);
        }
        StudentCourseProgressDTO courseProgress = calculateCompletionProgress(context);
        BigDecimal cachedPercent = context.enrollment.getProgressPercent();
        if (changed || cachedPercent == null || cachedPercent.compareTo(courseProgress.getProgressPercent()) != 0) {
            context.enrollment.setProgressPercent(courseProgress.getProgressPercent());
            context.enrollment.setUpdatedAt(now);
            courseEnrollmentRepository.save(context.enrollment);
        }
        return StudentLessonCompletionResponseDTO.builder()
            .lessonId(lessonId)
            .status(saved.getStatus())
            .completedAt(saved.getCompletedAt())
            .rowVersion(saved.getRowVersion())
            .progress(courseProgress)
            .build();
    }

    private StudentCourseProgressDTO calculateCompletionProgress(LearningContext context) {
        long total = context.lessons.size();
        long completed = context.progress
            .values()
            .stream()
            .filter(row -> "COMPLETED".equals(row.getStatus()))
            .count();
        BigDecimal percent =
            total == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(completed)
                      .multiply(BigDecimal.valueOf(100))
                      .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        return StudentCourseProgressDTO.builder()
            .completedLessons(completed)
            .totalLessons(total)
            .progressPercent(percent)
            .learningStatus(getLearningStatus(total, completed, context.progress.size(), validLastLessonId(context) != null))
            .emptyContent(total == 0)
            .build();
    }

    private void validatePositionRequest(StudentLessonPositionRequestDTO request) {
        if (
            request == null ||
            request.getRowVersion() == null ||
            request.getRowVersion() < 0 ||
            request.getRowVersion() == Long.MAX_VALUE ||
            request.getContentRevision() == null
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dữ liệu vị trí học không hợp lệ.");
        }
    }

    private void validatePositionVersion(long currentVersion, long requestedVersion) {
        if (currentVersion != requestedVersion) throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Vị trí học đã được cập nhật. Hãy tải lại dữ liệu."
        );
    }

    private CourseMaterial validatePositionContent(LearningContext context, Lesson lesson, StudentLessonPositionRequestDTO request) {
        if ("PDF".equals(request.getContentType())) {
            return validatePdfPosition(context, lesson.getId(), request);
        }
        if ("VIDEO".equals(request.getContentType())) {
            validateVideoPosition(lesson, request);
            return null;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại nội dung không hợp lệ.");
    }

    private CourseMaterial validatePdfPosition(LearningContext context, Long lessonId, StudentLessonPositionRequestDTO request) {
        if (request.getPageNumber() == null || request.getPageNumber() < 1 || request.getPositionSeconds() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trang PDF không hợp lệ.");
        }
        CourseMaterial pdf = requirePdfMaterial(context, lessonId, request.getMaterialId());
        requireCurrentRevision(request.getContentRevision(), pdf.getFileUrl());
        if (pdf.getPageCount() != null && request.getPageNumber() > pdf.getPageCount()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trang lưu vượt quá số trang tài liệu.");
        }
        return pdf;
    }

    private void validateVideoPosition(Lesson lesson, StudentLessonPositionRequestDTO request) {
        if (
            request.getMaterialId() != null ||
            request.getPageNumber() != null ||
            request.getPositionSeconds() == null ||
            request.getPositionSeconds().signum() < 0 ||
            request.getPositionSeconds().scale() > 2 ||
            request.getPositionSeconds().compareTo(new BigDecimal("9999999999.99")) > 0
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vị trí video không hợp lệ.");
        }
        if (lesson.getVideoUrl() == null || lesson.getVideoUrl().isBlank()) throw new ResponseStatusException(
            HttpStatus.NOT_FOUND,
            "Bài học chưa có video."
        );
        requireCurrentRevision(request.getContentRevision(), lesson.getVideoUrl());
        if (
            lesson.getDurationSeconds() != null &&
            request.getPositionSeconds().compareTo(BigDecimal.valueOf(lesson.getDurationSeconds())) > 0
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vị trí lưu vượt quá thời lượng video.");
        }
    }

    private Lesson requireLearningLesson(LearningContext context, Long lessonId) {
        if (lessonId == null || lessonId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã bài học không hợp lệ.");
        return context.lessons
            .stream()
            .filter(lesson -> lessonId.equals(lesson.getId()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học đã công bố trong khóa học này."));
    }

    private CourseMaterial requirePdfMaterial(LearningContext context, Long lessonId, Long materialId) {
        if (materialId == null || materialId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã tài liệu không hợp lệ.");
        CourseMaterial material = context.materials
            .getOrDefault(lessonId, List.of())
            .stream()
            .filter(item -> materialId.equals(item.getId()) && item.getFileUrl() != null && !item.getFileUrl().isBlank())
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài liệu trong bài học này."));
        if (!"PDF".equalsIgnoreCase(material.getFileType())) throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Chưa hỗ trợ xem trực tiếp loại tài liệu này."
        );
        return material;
    }

    private void requireCurrentRevision(String revision, String reference) {
        if (!Objects.equals(revision, contentRevision(reference))) throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Nội dung đã thay đổi. Hãy tải lại bài học."
        );
    }

    private LearningContext loadLearningContext(Long courseId) {
        return loadLearningContext(courseId, false);
    }

    private LearningContext loadLearningContext(Long courseId, boolean forUpdate) {
        if (courseId == null || courseId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã khóa học không hợp lệ.");
        User student = currentStudent();
        Course course = (
            forUpdate ? courseRepository.findForBuilderUpdate(courseId) : courseRepository.findOneWithEagerRelationships(courseId)
        )
            .filter(item -> !Boolean.TRUE.equals(item.getIsDeleted()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        if (course.getStatus() != RecordStatus.ACTIVE) throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Khóa học chưa được công bố hoặc đã ngừng cung cấp."
        );
        CourseEnrollment enrollment = (
            forUpdate
                ? courseEnrollmentRepository.findForLearningUpdate(student.getId(), courseId)
                : courseEnrollmentRepository.findByStudentIdAndCourseId(student.getId(), courseId)
        ).orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chưa có quyền học khóa học này."));
        Instant now = Instant.now();
        if (!active(enrollment, now)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Quyền học đã hết hạn hoặc bị thu hồi.");
        Instant accessExpiresAt = validateLearningEntitlement(course, enrollment, student, now);

        List<Chapter> chapters = chapterRepository.findByCourseIdOrderByOrderIndexAscIdAsc(courseId);
        List<Lesson> publishedLessons = lessonRepository.findActiveLessonsByCourseId(courseId);
        Map<Long, Lesson> byLesson = publishedLessons.stream().collect(Collectors.toMap(Lesson::getId, Function.identity()));
        Map<Long, LessonProgress> savedProgress = new java.util.LinkedHashMap<>();
        for (LessonProgress row : lessonProgressRepository.findByEnrollmentId(enrollment.getId())) {
            if (row.getLesson() == null || !byLesson.containsKey(row.getLesson().getId())) continue;
            if (savedProgress.putIfAbsent(row.getLesson().getId(), row) != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu tiến độ bài học bị trùng, cần kiểm tra lại.");
            }
        }
        Map<Long, List<CourseMaterial>> materials = courseMaterialRepository
            .findByLessonChapterCourseIdOrderByOrderIndexAscIdAsc(courseId)
            .stream()
            .filter(material -> byLesson.containsKey(material.getLesson().getId()))
            .collect(Collectors.groupingBy(material -> material.getLesson().getId()));
        List<Exam> assessments = examRepository.findPublishedCourseAssessments(courseId, student.getId());
        Map<Long, Long> questionCounts = assessments.isEmpty()
            ? Map.of()
            : examQuestionRepository
                  .countCourseAssessmentQuestions(assessments.stream().map(Exam::getId).toList())
                  .stream()
                  .collect(
                      Collectors.toMap(
                          ExamQuestionRepository.AssessmentQuestionCount::getExamId,
                          ExamQuestionRepository.AssessmentQuestionCount::getQuestionCount
                      )
                  );
        return new LearningContext(
            course,
            enrollment,
            chapters,
            publishedLessons,
            savedProgress,
            materials,
            assessments,
            questionCounts,
            accessExpiresAt
        );
    }

    private Instant validateLearningEntitlement(Course course, CourseEnrollment enrollment, User student, Instant now) {
        if ("FREE".equals(enrollment.getAccessSource())) return enrollment.getExpiresAt();
        List<CourseOrder> orders = courseOrderRepository.findByStudentIdAndCourseIdAndOrderType(student.getId(), course.getId(), "COURSE");
        Optional<Instant> paidExpiry = orders
            .stream()
            .filter(
                order ->
                    order.getStatus() == OrderStatus.PAID &&
                    "ACTIVE".equals(order.getEntitlementStatus()) &&
                    order.getPaidAt() != null &&
                    order.getEntitlementStartsAt() != null &&
                    !order.getEntitlementStartsAt().isAfter(now) &&
                    order.getEntitlementExpiresAt() != null &&
                    order.getEntitlementExpiresAt().isAfter(now)
            )
            .map(CourseOrder::getEntitlementExpiresAt)
            .max(Instant::compareTo);
        if (paidExpiry.isPresent()) return paidExpiry.get().isBefore(enrollment.getExpiresAt())
            ? paidExpiry.get()
            : enrollment.getExpiresAt();
        // Enrollment cũ của khóa miễn phí chưa có source; không tự chuyển thành PURCHASE.
        if (
            "LEGACY".equals(enrollment.getAccessSource()) &&
            orders.isEmpty() &&
            course.getPrice() != null &&
            course.getPrice().signum() == 0
        ) return enrollment.getExpiresAt();
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chưa có quyền mua khóa học còn hiệu lực được xác nhận.");
    }

    private LessonItem toLearningLesson(Lesson lesson, LearningContext context) {
        LessonProgress saved = context.progress.get(lesson.getId());
        List<MaterialItem> theory = new ArrayList<>();
        List<MaterialItem> supplemental = new ArrayList<>();
        for (CourseMaterial material : context.materials.getOrDefault(lesson.getId(), List.of())) {
            if (material.getFileUrl() == null || material.getFileUrl().isBlank()) continue;
            MaterialItem item = MaterialItem.builder()
                .id(material.getId())
                .title(
                    material.getDisplayName() == null || material.getDisplayName().isBlank()
                        ? material.getFileName()
                        : material.getDisplayName()
                )
                .fileType(material.getFileType())
                .mimeType(material.getMimeType())
                .orderIndex(material.getOrderIndex())
                .fileSizeBytes(material.getFileSizeBytes())
                .pageCount(material.getPageCount())
                .canSavePosition("PDF".equalsIgnoreCase(material.getFileType()))
                .contentRevision(contentRevision(material.getFileUrl()))
                .build();
            if ("THEORY".equals(material.getMaterialPurpose()) && "PDF".equalsIgnoreCase(material.getFileType())) theory.add(item);
            else supplemental.add(item);
        }
        VideoItem video = null;
        if (lesson.getVideoUrl() != null && !lesson.getVideoUrl().isBlank()) {
            video = VideoItem.builder()
                .title(lesson.getVideoFileName())
                .durationSeconds(lesson.getDurationSeconds())
                .contentRevision(contentRevision(lesson.getVideoUrl()))
                .build();
        }
        List<AssessmentItem> practices = assessmentItems(context, lesson.getId(), lesson.getChapter().getId(), true);
        List<AssessmentItem> exams = assessmentItems(context, lesson.getId(), lesson.getChapter().getId(), false);
        List<String> tabs = new ArrayList<>();
        if (!theory.isEmpty()) tabs.add("THEORY");
        if (video != null) tabs.add("VIDEO");
        if (!practices.isEmpty()) tabs.add("PRACTICE");
        if (!exams.isEmpty()) tabs.add("EXAM");
        if (!supplemental.isEmpty()) tabs.add("SUPPLEMENT");
        return LessonItem.builder()
            .id(lesson.getId())
            .title(lesson.getTitle())
            .description(lesson.getDescription())
            .orderIndex(lesson.getOrderIndex())
            .status(saved == null ? "NOT_STARTED" : saved.getStatus())
            .completedAt(saved == null ? null : saved.getCompletedAt())
            .availableTabs(tabs)
            .theoryMaterials(theory)
            .video(video)
            .supplementalMaterials(supplemental)
            .practices(practices)
            .exams(exams)
            .build();
    }

    private List<AssessmentItem> assessmentItems(LearningContext context, Long lessonId, Long chapterId, boolean practice) {
        return context.assessments
            .stream()
            .filter(exam -> {
                if (lessonId != null) {
                    if (exam.getLesson() == null || !lessonId.equals(exam.getLesson().getId())) return false;
                    if (exam.getChapter() != null && !chapterId.equals(exam.getChapter().getId())) return false;
                    return practice ? "PRACTICE".equals(exam.getAssessmentType()) : "LESSON_QUIZ".equals(exam.getAssessmentType());
                }
                if (exam.getLesson() != null) return false;
                if (chapterId != null) return (
                    exam.getChapter() != null &&
                    chapterId.equals(exam.getChapter().getId()) &&
                    "CHAPTER_QUIZ".equals(exam.getAssessmentType())
                );
                return exam.getChapter() == null && "EXAM".equals(exam.getAssessmentType());
            })
            .map(exam ->
                AssessmentItem.builder()
                    .id(exam.getId())
                    .title(exam.getTitle())
                    .assessmentType(exam.getAssessmentType())
                    .questionCount(context.questionCounts.getOrDefault(exam.getId(), 0L))
                    .durationMinutes(exam.getDurationMinutes())
                    .passScore(exam.getPassScore())
                    .maxAttempts(exam.getMaxAttempts())
                    .opensAt(exam.getOpensAt())
                    .closesAt(exam.getClosesAt())
                    .build()
            )
            .toList();
    }

    private StudentLessonProgressDTO toLessonProgress(Lesson lesson, LessonItem item, LessonProgress saved) {
        StudentLessonProgressDTO result = StudentLessonProgressDTO.builder()
            .status(saved == null ? "NOT_STARTED" : saved.getStatus())
            .completedAt(saved == null ? null : saved.getCompletedAt())
            .lastAccessedAt(saved == null ? null : saved.getLastAccessedAt())
            .rowVersion(saved == null ? null : saved.getRowVersion())
            .videoPositionSeconds(BigDecimal.ZERO)
            .build();
        if (saved == null) return result;
        if (
            item.getVideo() != null &&
            Objects.equals(saved.getLastVideoRevision(), item.getVideo().getContentRevision()) &&
            saved.getLastPositionSeconds() != null &&
            saved.getLastPositionSeconds().signum() >= 0 &&
            (lesson.getDurationSeconds() == null ||
                saved.getLastPositionSeconds().compareTo(BigDecimal.valueOf(lesson.getDurationSeconds())) <= 0)
        ) {
            result.setVideoPositionSeconds(saved.getLastPositionSeconds());
            if ("VIDEO".equals(saved.getLastContentType())) result.setLastContentType("VIDEO");
        }
        if (saved.getLastPdfMaterial() != null && saved.getLastPdfPageNumber() != null) {
            for (CourseMaterial material : contextMaterials(item, saved)) {
                if (
                    saved.getLastPdfPageNumber() >= 1 &&
                    (material.getPageCount() == null || saved.getLastPdfPageNumber() <= material.getPageCount()) &&
                    "PDF".equalsIgnoreCase(material.getFileType()) &&
                    Objects.equals(saved.getLastPdfRevision(), contentRevision(material.getFileUrl()))
                ) {
                    result.setPdfPosition(
                        PdfPosition.builder().materialId(material.getId()).pageNumber(saved.getLastPdfPageNumber()).build()
                    );
                    if ("PDF".equals(saved.getLastContentType())) result.setLastContentType("PDF");
                }
            }
        }
        return result;
    }

    private List<CourseMaterial> contextMaterials(LessonItem item, LessonProgress saved) {
        Long id = saved.getLastPdfMaterial().getId();
        boolean belongs =
            item
                .getTheoryMaterials()
                .stream()
                .anyMatch(material -> id.equals(material.getId())) ||
            item
                .getSupplementalMaterials()
                .stream()
                .anyMatch(material -> id.equals(material.getId()));
        return belongs ? List.of(saved.getLastPdfMaterial()) : List.of();
    }

    private Long validLastLessonId(LearningContext context) {
        Lesson last = context.enrollment.getLastAccessedLesson();
        if (last == null) return null;
        return context.lessons.stream().anyMatch(lesson -> last.getId().equals(lesson.getId())) ? last.getId() : null;
    }

    private String contentRevision(String reference) {
        if (reference == null || reference.isBlank()) return null;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(reference.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    @RequiredArgsConstructor
    private static class LearningContext {

        private final Course course;
        private final CourseEnrollment enrollment;
        private final List<Chapter> chapters;
        private final List<Lesson> lessons;
        private final Map<Long, LessonProgress> progress;
        private final Map<Long, List<CourseMaterial>> materials;
        private final List<Exam> assessments;
        private final Map<Long, Long> questionCounts;
        private final Instant accessExpiresAt;
    }

    private User currentStudent() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập.")
        );
        User student = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
        requireStudent(student);
        return student;
    }

    private void requireStudent(User student) {
        if (
            !student.isActivated() ||
            student
                .getAuthorities()
                .stream()
                .noneMatch(a -> AuthoritiesConstants.STUDENT.equals(a.getName()))
        ) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ học sinh đang được kích hoạt được sử dụng chức năng này.");
        }
    }

    private boolean active(CourseEnrollment enrollment, Instant now) {
        return "ACTIVE".equals(enrollment.getStatus()) && enrollment.getExpiresAt() != null && enrollment.getExpiresAt().isAfter(now);
    }

    private Instant expiry(Course course, Instant now) {
        Integer value = course.getAccessDurationValue();
        AccessDurationUnit unit = course.getAccessDurationUnit();
        if (value == null && unit == null) {
            value = course.getValidDurationDays();
            unit = AccessDurationUnit.DAY;
        }
        if (value == null || value <= 0 || unit == null) throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Khóa học chưa có thời hạn truy cập hợp lệ."
        );
        try {
            var start = now.atZone(VIETNAM);
            return switch (unit) {
                case DAY -> start.plusDays(value).toInstant();
                case MONTH -> start.plusMonths(value).toInstant();
                case YEAR -> start.plusYears(value).toInstant();
            };
        } catch (DateTimeException | ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Thời hạn truy cập khóa học không hợp lệ.");
        }
    }

    private StudentCourseEnrollmentResponseDTO result(CourseEnrollment enrollment, boolean created) {
        return StudentCourseEnrollmentResponseDTO.builder()
            .courseId(enrollment.getCourse().getId())
            .enrollmentId(enrollment.getId())
            .created(created)
            .status(enrollment.getStatus())
            .enrolledAt(enrollment.getEnrolledAt())
            .expiresAt(enrollment.getExpiresAt())
            .build();
    }

    private StudentCourseListItemDTO toItem(
        CourseEnrollment enrollment,
        Map<Long, Long> totals,
        Map<Long, LessonProgressRepository.EnrollmentProgressCount> counts,
        Instant now
    ) {
        Course course = enrollment.getCourse();
        boolean deleted = Boolean.TRUE.equals(course.getIsDeleted());
        String access = getAccessStatus(course, enrollment, now);
        long total = totals.getOrDefault(course.getId(), 0L);
        LessonProgressRepository.EnrollmentProgressCount count = counts.get(enrollment.getId());
        long completed = count == null ? 0 : Math.min(total, count.getCompletedLessons());
        long started = count == null ? 0 : count.getStartedLessons();
        BigDecimal percent =
            total == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(completed)
                      .multiply(BigDecimal.valueOf(100))
                      .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        Lesson last = enrollment.getLastAccessedLesson();
        boolean validLast =
            last != null &&
            last.getStatus() == RecordStatus.ACTIVE &&
            last.getChapter() != null &&
            last.getChapter().getCourse() != null &&
            course.getId().equals(last.getChapter().getCourse().getId());
        String learning = getLearningStatus(total, completed, started, validLast);
        Subject subject = deleted ? null : course.getSubject();
        Grade grade = deleted ? null : course.getGrade();
        String authorName = getAuthorDisplayName(course);
        CourseObjectStorage.Access thumbnail = null;
        if (!deleted && course.getThumbnailUrl() != null && !course.getThumbnailUrl().isBlank()) {
            try {
                thumbnail = courseObjectStorage.access(course.getThumbnailUrl(), "thumbnail", false);
            } catch (ResponseStatusException exception) {
                // Lỗi ảnh bìa không làm mất khả năng xem lịch sử đăng ký.
                thumbnail = null;
            }
        }
        return StudentCourseListItemDTO.builder()
            .courseId(course.getId())
            .title(deleted ? "Khóa học không còn khả dụng" : course.getTitle())
            .thumbnailUrl(thumbnail == null ? null : thumbnail.url())
            .thumbnailExpiresAt(thumbnail == null ? null : thumbnail.expiresAt())
            .bookSeries(deleted ? null : course.getBookSeries())
            .systemCourse(Boolean.TRUE.equals(course.getIsSystemCourse()))
            .authorDisplayName(authorName)
            .subjectId(subject == null ? null : subject.getId())
            .subjectName(subject == null ? null : subject.getName())
            .gradeId(grade == null ? null : grade.getId())
            .gradeLevel(grade == null ? null : grade.getLevel())
            .gradeName(grade == null ? null : grade.getName())
            .enrollmentId(enrollment.getId())
            .enrollmentStatus(enrollment.getStatus())
            .accessStatus(access)
            .enrolledAt(enrollment.getEnrolledAt())
            .expiresAt(enrollment.getExpiresAt())
            .completedLessons(completed)
            .totalLessons(total)
            .progressPercent(percent)
            .learningStatus(learning)
            .lastAccessedLessonId(deleted || !validLast ? null : last.getId())
            .lastAccessedLessonTitle(deleted || !validLast ? null : last.getTitle())
            .canLearn("ACTIVE".equals(access))
            .build();
    }

    private String getAccessStatus(Course course, CourseEnrollment enrollment, Instant now) {
        if (Boolean.TRUE.equals(course.getIsDeleted()) || course.getStatus() != RecordStatus.ACTIVE) return "UNAVAILABLE";
        if (!"ACTIVE".equals(enrollment.getStatus())) return "EXPIRED".equals(enrollment.getStatus()) ? "EXPIRED" : "REVOKED";
        return active(enrollment, now) ? "ACTIVE" : "EXPIRED";
    }

    private String getLearningStatus(long total, long completed, long started, boolean validLast) {
        if (total > 0 && completed == total) return "COMPLETED";
        if (total > 0 && (started > 0 || validLast)) return "IN_PROGRESS";
        return "NOT_STARTED";
    }

    private String getAuthorDisplayName(Course course) {
        if (Boolean.TRUE.equals(course.getIsDeleted())) return null;
        if (Boolean.TRUE.equals(course.getIsSystemCourse())) return "Hệ thống LUMI";
        User author = course.getAuthor();
        if (author == null) return null;
        String firstName = author.getFirstName() == null ? "" : author.getFirstName();
        String lastName = author.getLastName() == null ? "" : author.getLastName();
        return (firstName + " " + lastName).trim();
    }

    @Override
    @Transactional(readOnly = true)
    public StudentPracticeDTO.Overview getPracticeOverview(Long courseId, Long lessonId, Long examId) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();

        List<ExamAttempt> attempts = examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());
        Instant now = Instant.now();
        Long inProgressAttemptId = attempts
            .stream()
            .filter(a -> "IN_PROGRESS".equals(a.getStatus()) && (a.getDeadlineAt() == null || a.getDeadlineAt().isAfter(now)))
            .map(ExamAttempt::getId)
            .findFirst()
            .orElse(null);

        Optional<ExamAttempt> lastSubmitted = attempts
            .stream()
            .filter(a -> !"IN_PROGRESS".equals(a.getStatus()))
            .findFirst();

        StudentPracticeDTO.AttemptSummary lastSummary = lastSubmitted
            .map(a ->
                StudentPracticeDTO.AttemptSummary.builder()
                    .attemptId(a.getId())
                    .score(a.getScore())
                    .passed(exam.getPassScore() == null || (a.getScore() != null && a.getScore().compareTo(exam.getPassScore()) >= 0))
                    .status(a.getStatus())
                    .submittedAt(a.getSubmittedAt())
                    .build()
            )
            .orElse(null);

        long questionCount = examQuestionRepository.countByExamId(examId);

        return StudentPracticeDTO.Overview.builder()
            .examId(exam.getId())
            .title(exam.getTitle())
            .durationMinutes(exam.getDurationMinutes())
            .passScore(exam.getPassScore())
            .questionCount((int) questionCount)
            .maxAttempts(exam.getMaxAttempts())
            .usedAttempts(attempts.size())
            .inProgressAttemptId(inProgressAttemptId)
            .lastAttempt(lastSummary)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.AttemptView startPracticeAttempt(Long courseId, Long lessonId, Long examId) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();
        Instant now = Instant.now();

        List<ExamAttempt> previous = examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());

        // Check if there is an in-progress attempt that hasn't expired
        ExamAttempt attempt = previous
            .stream()
            .filter(a -> "IN_PROGRESS".equals(a.getStatus()) && (a.getDeadlineAt() == null || a.getDeadlineAt().isAfter(now)))
            .findFirst()
            .orElse(null);

        if (attempt == null) {
            Instant deadline =
                exam.getDurationMinutes() != null && exam.getDurationMinutes() > 0
                    ? now.plusSeconds(exam.getDurationMinutes() * 60L)
                    : now.plus(7, java.time.temporal.ChronoUnit.DAYS);

            attempt = new ExamAttempt()
                .exam(exam)
                .student(student)
                .startTime(now)
                .deadlineAt(deadline)
                .status("IN_PROGRESS")
                .rowVersion(0L)
                .monitoringStatus("NONE");
            attempt = examAttemptRepository.saveAndFlush(attempt);
        }

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        List<ExamAnswer> saved = examAnswerRepository.findByAttemptId(attempt.getId());
        Map<Long, ExamAnswer> savedAnswersMap = saved
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        List<StudentPracticeDTO.QuestionView> questionViews = examQuestions
            .stream()
            .map(eq -> {
                Question q = eq.getQuestion();
                List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(q.getId());
                List<StudentPracticeDTO.OptionView> optionViews = options
                    .stream()
                    .map(o -> StudentPracticeDTO.OptionView.builder().id(o.getId()).content(o.getContent()).build())
                    .toList();

                List<Question> similarList = questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(q.getId());
                boolean hasSimilar = !similarList.isEmpty();

                ExamAnswer existingAns = savedAnswersMap.get(q.getId());
                StudentPracticeDTO.AnswerFeedback feedback = null;
                List<StudentPracticeDTO.QuestionView> similarViews = new ArrayList<>();

                if (existingAns != null && existingAns.getIsCorrect() != null) {
                    QuestionOption correctOpt = options
                        .stream()
                        .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                        .findFirst()
                        .orElse(null);
                    feedback = StudentPracticeDTO.AnswerFeedback.builder()
                        .selectedOptionId(existingAns.getOption() != null ? existingAns.getOption().getId() : null)
                        .correctOptionId(correctOpt != null ? correctOpt.getId() : null)
                        .isCorrect(Boolean.TRUE.equals(existingAns.getIsCorrect()))
                        .explanation(q.getExplanation())
                        .build();

                    if (hasSimilar) {
                        for (Question sq : similarList) {
                            List<QuestionOption> sqOptions = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(sq.getId());
                            ExamAnswer sqAns = savedAnswersMap.get(sq.getId());
                            StudentPracticeDTO.AnswerFeedback sqFeedback = null;
                            if (sqAns != null && sqAns.getIsCorrect() != null) {
                                QuestionOption sqCorrectOpt = sqOptions
                                    .stream()
                                    .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                                    .findFirst()
                                    .orElse(null);
                                sqFeedback = StudentPracticeDTO.AnswerFeedback.builder()
                                    .selectedOptionId(sqAns.getOption() != null ? sqAns.getOption().getId() : null)
                                    .correctOptionId(sqCorrectOpt != null ? sqCorrectOpt.getId() : null)
                                    .isCorrect(Boolean.TRUE.equals(sqAns.getIsCorrect()))
                                    .explanation(sq.getExplanation())
                                    .build();
                            }
                            similarViews.add(
                                StudentPracticeDTO.QuestionView.builder()
                                    .id(sq.getId())
                                    .content(sq.getContent())
                                    .score(BigDecimal.ONE)
                                    .options(
                                        sqOptions
                                            .stream()
                                            .map(o -> StudentPracticeDTO.OptionView.builder().id(o.getId()).content(o.getContent()).build())
                                            .toList()
                                    )
                                    .hasSimilarQuestion(false)
                                    .checkedAnswer(sqFeedback)
                                    .build()
                            );
                        }
                    }
                }

                return StudentPracticeDTO.QuestionView.builder()
                    .id(q.getId())
                    .content(q.getContent())
                    .score(eq.getScore() != null ? eq.getScore() : BigDecimal.ONE)
                    .options(optionViews)
                    .hasSimilarQuestion(hasSimilar)
                    .checkedAnswer(feedback)
                    .similarQuestions(similarViews)
                    .build();
            })
            .toList();

        List<StudentPracticeDTO.AnswerItem> savedAnswers = saved
            .stream()
            .map(a ->
                StudentPracticeDTO.AnswerItem.builder()
                    .questionId(a.getQuestion().getId())
                    .optionId(a.getOption() != null ? a.getOption().getId() : null)
                    .build()
            )
            .toList();

        return StudentPracticeDTO.AttemptView.builder()
            .attemptId(attempt.getId())
            .examId(exam.getId())
            .title(exam.getTitle())
            .durationMinutes(exam.getDurationMinutes())
            .passScore(exam.getPassScore())
            .deadlineAt(attempt.getDeadlineAt())
            .questions(questionViews)
            .savedAnswers(savedAnswers)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.CheckQuestionResponse checkQuestion(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        Long questionId,
        StudentPracticeDTO.CheckQuestionRequest request
    ) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();

        ExamAttempt attempt = examAttemptRepository
            .findByIdForUpdate(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài."));

        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Lượt làm bài không hợp lệ.");
        }

        Question question = questionRepository
            .findById(questionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi."));

        List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(questionId);
        QuestionOption selected = options
            .stream()
            .filter(o -> Objects.equals(o.getId(), request.getOptionId()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phương án không thuộc câu hỏi này."));

        QuestionOption correctOption = options
            .stream()
            .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
            .findFirst()
            .orElse(null);

        boolean isCorrect = correctOption != null && Objects.equals(selected.getId(), correctOption.getId());
        Instant now = Instant.now();

        List<ExamAnswer> existingAnswers = examAnswerRepository.findByAttemptId(attemptId);
        ExamAnswer answer = existingAnswers
            .stream()
            .filter(a -> a.getQuestion().getId().equals(questionId))
            .findFirst()
            .orElse(null);

        if (answer == null) {
            answer = new ExamAnswer().attempt(attempt).question(question).rowVersion(0L);
        } else {
            answer.setRowVersion((answer.getRowVersion() == null ? 0L : answer.getRowVersion()) + 1);
        }
        answer.setOption(selected);
        answer.setIsCorrect(isCorrect);

        List<ExamQuestion> eqList = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        BigDecimal qScore = eqList
            .stream()
            .filter(eq -> eq.getQuestion().getId().equals(questionId))
            .map(ExamQuestion::getScore)
            .findFirst()
            .orElse(BigDecimal.ONE);
        answer.setScore(isCorrect ? qScore : BigDecimal.ZERO);
        answer.setUpdatedAt(now);
        examAnswerRepository.save(answer);

        attempt.setLastSavedAt(now);
        examAttemptRepository.save(attempt);

        List<Question> similarQuestions = questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(questionId);
        boolean hasSimilar = !similarQuestions.isEmpty();
        List<StudentPracticeDTO.QuestionView> similarViews = new ArrayList<>();
        if (hasSimilar) {
            for (Question sq : similarQuestions) {
                List<QuestionOption> sqOptions = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(sq.getId());
                similarViews.add(
                    StudentPracticeDTO.QuestionView.builder()
                        .id(sq.getId())
                        .content(sq.getContent())
                        .score(BigDecimal.ONE)
                        .options(
                            sqOptions
                                .stream()
                                .map(o -> StudentPracticeDTO.OptionView.builder().id(o.getId()).content(o.getContent()).build())
                                .toList()
                        )
                        .hasSimilarQuestion(false)
                        .build()
                );
            }
        }

        return StudentPracticeDTO.CheckQuestionResponse.builder()
            .questionId(questionId)
            .selectedOptionId(selected.getId())
            .correctOptionId(correctOption != null ? correctOption.getId() : null)
            .isCorrect(isCorrect)
            .explanation(question.getExplanation())
            .hasSimilarQuestion(hasSimilar)
            .similarQuestions(similarViews)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.SaveDraftResponse savePracticeDraft(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SaveDraftRequest request
    ) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();

        ExamAttempt attempt = examAttemptRepository
            .findByIdForUpdate(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài."));

        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Lượt làm bài không hợp lệ.");
        }
        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài đã kết thúc.");
        }

        Instant now = Instant.now();
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        Map<Long, ExamQuestion> questionsMap = examQuestions
            .stream()
            .collect(Collectors.toMap(q -> q.getQuestion().getId(), Function.identity()));
        Map<Long, ExamAnswer> byQuestion = examAnswerRepository
            .findByAttemptId(attemptId)
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        List<ExamAnswer> toSave = new ArrayList<>();
        if (request != null && request.getAnswers() != null) {
            for (StudentPracticeDTO.AnswerItem item : request.getAnswers()) {
                if (!questionsMap.containsKey(item.getQuestionId())) continue;
                ExamAnswer row = byQuestion.get(item.getQuestionId());
                if (row == null) {
                    row = new ExamAnswer().attempt(attempt).question(questionsMap.get(item.getQuestionId()).getQuestion()).rowVersion(0L);
                } else {
                    row.setRowVersion((row.getRowVersion() == null ? 0L : row.getRowVersion()) + 1);
                }
                if (item.getOptionId() != null) {
                    QuestionOption opt = questionOptionRepository.findById(item.getOptionId()).orElse(null);
                    row.setOption(opt);
                } else {
                    row.setOption(null);
                }
                row.setUpdatedAt(now);
                toSave.add(row);
            }
        }
        examAnswerRepository.saveAll(toSave);
        attempt.setLastSavedAt(now);
        examAttemptRepository.save(attempt);

        return new StudentPracticeDTO.SaveDraftResponse(toSave.size(), now);
    }

    @Override
    @Transactional
    public StudentPracticeDTO.ResultView submitPractice(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SubmitRequest request
    ) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();

        ExamAttempt attempt = examAttemptRepository
            .findByIdForUpdate(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài."));

        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Lượt làm bài không hợp lệ.");
        }

        if ("SUBMITTED".equals(attempt.getStatus()) || "AUTO_SUBMITTED".equals(attempt.getStatus())) {
            return buildResultView(attempt, exam);
        }

        Instant now = Instant.now();
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        Map<Long, ExamQuestion> questionsMap = examQuestions
            .stream()
            .collect(Collectors.toMap(q -> q.getQuestion().getId(), Function.identity()));
        Map<Long, ExamAnswer> savedByQuestion = examAnswerRepository
            .findByAttemptId(attemptId)
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        // Save submitted answers if present
        if (request != null && request.getAnswers() != null) {
            List<ExamAnswer> toSave = new ArrayList<>();
            for (StudentPracticeDTO.AnswerItem item : request.getAnswers()) {
                if (!questionsMap.containsKey(item.getQuestionId())) continue;
                ExamAnswer row = savedByQuestion.get(item.getQuestionId());
                if (row == null) {
                    row = new ExamAnswer().attempt(attempt).question(questionsMap.get(item.getQuestionId()).getQuestion()).rowVersion(0L);
                    savedByQuestion.put(item.getQuestionId(), row);
                } else {
                    row.setRowVersion((row.getRowVersion() == null ? 0L : row.getRowVersion()) + 1);
                }
                if (item.getOptionId() != null) {
                    QuestionOption opt = questionOptionRepository.findById(item.getOptionId()).orElse(null);
                    row.setOption(opt);
                } else {
                    row.setOption(null);
                }
                row.setUpdatedAt(now);
                toSave.add(row);
            }
            examAnswerRepository.saveAll(toSave);
        }

        // Grade
        BigDecimal totalScore = BigDecimal.ZERO;
        BigDecimal earnedScore = BigDecimal.ZERO;
        List<ExamAnswer> gradedRows = new ArrayList<>();

        for (ExamQuestion eq : examQuestions) {
            Long qId = eq.getQuestion().getId();
            ExamAnswer ans = savedByQuestion.get(qId);
            Long optId = ans != null && ans.getOption() != null ? ans.getOption().getId() : null;
            List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(qId);
            QuestionOption selected = null;
            if (optId != null) {
                selected = options
                    .stream()
                    .filter(o -> Objects.equals(o.getId(), optId))
                    .findFirst()
                    .orElse(null);
            }
            boolean isCorrect = selected != null && Boolean.TRUE.equals(selected.getIsCorrect());
            BigDecimal qScore = eq.getScore() != null ? eq.getScore() : BigDecimal.ONE;
            totalScore = totalScore.add(qScore);
            if (isCorrect) {
                earnedScore = earnedScore.add(qScore);
            }
            if (ans == null) {
                ans = new ExamAnswer().attempt(attempt).question(eq.getQuestion()).rowVersion(0L);
            } else {
                ans.setRowVersion((ans.getRowVersion() == null ? 0L : ans.getRowVersion()) + 1);
            }
            ans.setOption(selected);
            ans.setIsCorrect(isCorrect);
            ans.setScore(isCorrect ? qScore : BigDecimal.ZERO);
            ans.setUpdatedAt(now);
            gradedRows.add(ans);
        }
        examAnswerRepository.saveAll(gradedRows);

        BigDecimal finalScore =
            totalScore.signum() == 0
                ? BigDecimal.ZERO
                : earnedScore.multiply(BigDecimal.valueOf(100)).divide(totalScore, 2, RoundingMode.HALF_UP);

        attempt.setScore(finalScore);
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(now);
        attempt.setEndTime(now);
        attempt.setRowVersion((attempt.getRowVersion() == null ? 0L : attempt.getRowVersion()) + 1);
        examAttemptRepository.save(attempt);

        return buildResultView(attempt, exam);
    }

    @Override
    @Transactional(readOnly = true)
    public StudentPracticeDTO.ResultView getPracticeResult(Long courseId, Long lessonId, Long examId, Long attemptId) {
        LearningContext context = loadLearningContext(courseId, false);
        requireLearningLesson(context, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId);
        User student = currentStudent();

        ExamAttempt attempt = examAttemptRepository
            .findById(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài."));

        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Lượt làm bài không hợp lệ.");
        }
        if ("IN_PROGRESS".equals(attempt.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài chưa được nộp.");
        }

        return buildResultView(attempt, exam);
    }

    private Exam requirePracticeExam(Long courseId, Long lessonId, Long examId) {
        Exam exam = examRepository
            .findById(examId)
            .filter(e -> !Boolean.TRUE.equals(e.getIsDeleted()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài luyện tập."));
        if (exam.getCourse() == null || !courseId.equals(exam.getCourse().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài luyện tập không thuộc khóa học này.");
        }
        if (exam.getLesson() == null || !lessonId.equals(exam.getLesson().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài luyện tập không thuộc bài học này.");
        }
        return exam;
    }

    private StudentPracticeDTO.ResultView buildResultView(ExamAttempt attempt, Exam exam) {
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        Map<Long, ExamAnswer> answers = examAnswerRepository
            .findByAttemptId(attempt.getId())
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        int correctCount = 0;
        List<StudentPracticeDTO.QuestionFeedback> feedbackList = new ArrayList<>();
        for (ExamQuestion eq : examQuestions) {
            Long qId = eq.getQuestion().getId();
            Question q = eq.getQuestion();
            List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(qId);
            ExamAnswer ans = answers.get(qId);
            Long selectedId = ans != null && ans.getOption() != null ? ans.getOption().getId() : null;
            QuestionOption correctOpt = options
                .stream()
                .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                .findFirst()
                .orElse(null);
            Long correctId = correctOpt != null ? correctOpt.getId() : null;
            boolean isCorrect = ans != null && Boolean.TRUE.equals(ans.getIsCorrect());
            if (isCorrect) correctCount++;

            feedbackList.add(
                StudentPracticeDTO.QuestionFeedback.builder()
                    .questionId(qId)
                    .content(q.getContent())
                    .score(eq.getScore())
                    .options(
                        options
                            .stream()
                            .map(o -> StudentPracticeDTO.OptionView.builder().id(o.getId()).content(o.getContent()).build())
                            .toList()
                    )
                    .selectedOptionId(selectedId)
                    .correctOptionId(correctId)
                    .isCorrect(isCorrect)
                    .explanation(q.getExplanation())
                    .build()
            );
        }

        boolean passed =
            exam.getPassScore() == null || (attempt.getScore() != null && attempt.getScore().compareTo(exam.getPassScore()) >= 0);

        return StudentPracticeDTO.ResultView.builder()
            .attemptId(attempt.getId())
            .examId(exam.getId())
            .title(exam.getTitle())
            .status(attempt.getStatus())
            .score(attempt.getScore())
            .passScore(exam.getPassScore())
            .passed(passed)
            .totalQuestions(examQuestions.size())
            .correctCount(correctCount)
            .submittedAt(attempt.getSubmittedAt())
            .feedback(feedbackList)
            .build();
    }
}
