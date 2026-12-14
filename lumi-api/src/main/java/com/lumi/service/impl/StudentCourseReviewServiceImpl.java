package com.lumi.service.impl;

import com.lumi.domain.Course;
import com.lumi.domain.CourseReview;
import com.lumi.domain.User;
import com.lumi.repository.CourseRepository;
import com.lumi.repository.CourseReviewRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.SecurityUtils;
import com.lumi.service.StudentCourseReviewService;
import com.lumi.service.StudentCourseService;
import com.lumi.service.dto.CourseOverviewResponse.StudentAccess;
import com.lumi.service.dto.StudentCourseReviewDTO;
import com.lumi.service.dto.StudentCourseReviewRequestDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class StudentCourseReviewServiceImpl implements StudentCourseReviewService {

    // GB-45: chỉ học sinh có quyền học và đã hoàn thành ít nhất 20% bài học mới được đánh giá.
    static final BigDecimal REQUIRED_PERCENT = BigDecimal.valueOf(20);

    StudentCourseService studentCourseService;
    CourseReviewRepository courseReviewRepository;
    CourseRepository courseRepository;
    UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public StudentCourseReviewDTO getMyReview(Long courseId) {
        // getAccess tự kiểm tra học sinh đang hoạt động và khóa học tồn tại.
        StudentAccess access = studentCourseService.getAccess(courseId);
        User student = currentUser();
        Optional<CourseReview> review = courseReviewRepository.findByCourseIdAndStudentId(courseId, student.getId());
        return toDto(access, review.orElse(null));
    }

    @Override
    @Transactional
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public StudentCourseReviewDTO saveMyReview(Long courseId, StudentCourseReviewRequestDTO request) {
        StudentAccess access = studentCourseService.getAccess(courseId);
        String reason = ineligibleReason(access);
        if (reason != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, reason);
        }
        User student = currentUser();
        Instant now = Instant.now();

        // DBR-27: mỗi học sinh một đánh giá cho mỗi khóa; gửi lại thì cập nhật bản cũ.
        CourseReview review = courseReviewRepository
            .findByCourseIdAndStudentId(courseId, student.getId())
            .orElseGet(() -> newReview(courseId, student, now));
        review.setRating(request.getRating());
        review.setContent(StringUtils.hasText(request.getContent()) ? request.getContent().trim() : null);
        review.setUpdatedAt(now);
        try {
            review = courseReviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException duplicate) {
            // Hai lần gửi cùng lúc đều tạo mới; ràng buộc unique chặn bản thứ hai.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đánh giá đang được lưu, vui lòng thử lại.");
        }
        return toDto(access, review);
    }

    private CourseReview newReview(Long courseId, User student, Instant now) {
        Course course = courseRepository
            .findById(courseId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        CourseReview review = new CourseReview();
        review.setCourse(course);
        review.setStudent(student);
        review.setCreatedAt(now);
        return review;
    }

    private User currentUser() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập.")
        );
        return userRepository
            .findOneByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
    }

    private static String ineligibleReason(StudentAccess access) {
        if (!"ACTIVE".equals(access.getAccessStatus())) {
            return "Bạn cần có quyền học khóa này để đánh giá.";
        }
        BigDecimal progress = progressOf(access);
        if (progress.compareTo(REQUIRED_PERCENT) < 0) {
            return "Hoàn thành ít nhất 20% bài học để đánh giá (hiện tại " + progress.stripTrailingZeros().toPlainString() + "%).";
        }
        return null;
    }

    private static BigDecimal progressOf(StudentAccess access) {
        return access.getProgressPercent() == null ? BigDecimal.ZERO : access.getProgressPercent();
    }

    private static StudentCourseReviewDTO toDto(StudentAccess access, CourseReview review) {
        String reason = ineligibleReason(access);
        return StudentCourseReviewDTO.builder()
            .eligible(reason == null)
            .reason(reason)
            .progressPercent(progressOf(access))
            .requiredPercent(REQUIRED_PERCENT)
            .rating(review == null ? null : review.getRating())
            .content(review == null ? null : review.getContent())
            .updatedAt(review == null ? null : review.getUpdatedAt())
            .build();
    }
}
