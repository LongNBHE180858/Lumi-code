package com.lumi.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.domain.Course;
import com.lumi.domain.CourseReview;
import com.lumi.domain.User;
import com.lumi.repository.CourseRepository;
import com.lumi.repository.CourseReviewRepository;
import com.lumi.repository.UserRepository;
import com.lumi.service.StudentCourseService;
import com.lumi.service.dto.CourseOverviewResponse.StudentAccess;
import com.lumi.service.dto.StudentCourseReviewDTO;
import com.lumi.service.dto.StudentCourseReviewRequestDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class StudentCourseReviewServiceImplTest {

    @Mock
    private StudentCourseService studentCourseService;

    @Mock
    private CourseReviewRepository courseReviewRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private StudentCourseReviewServiceImpl service;

    private User student;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("child", "test"));
        student = new User();
        student.setId(20L);
        student.setLogin("child");
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void studentWithoutLearningAccessCannotReview() {
        when(studentCourseService.getAccess(5L)).thenReturn(StudentAccess.builder().accessStatus("NOT_ENROLLED").build());
        when(userRepository.findOneByLogin("child")).thenReturn(Optional.of(student));
        when(courseReviewRepository.findByCourseIdAndStudentId(5L, 20L)).thenReturn(Optional.empty());

        StudentCourseReviewDTO review = service.getMyReview(5L);

        assertThat(review.isEligible()).isFalse();
        assertThat(review.getReason()).isEqualTo("Bạn cần có quyền học khóa này để đánh giá.");
        assertThat(review.getProgressPercent()).isEqualByComparingTo("0");
        assertThat(review.getRating()).isNull();
    }

    @Test
    void studentBelowTwentyPercentSeesProgressAndCannotSave() {
        when(studentCourseService.getAccess(5L)).thenReturn(access("12.50"));

        assertThatThrownBy(() -> service.saveMyReview(5L, request(5, "Hay")))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(e.getReason()).isEqualTo("Hoàn thành ít nhất 20% bài học để đánh giá (hiện tại 12.5%).");
            });
        verify(courseReviewRepository, never()).saveAndFlush(any());
    }

    @Test
    void eligibleStudentCreatesReviewWithTrimmedContent() {
        Course course = new Course();
        course.setId(5L);
        when(studentCourseService.getAccess(5L)).thenReturn(access("20.00"));
        when(userRepository.findOneByLogin("child")).thenReturn(Optional.of(student));
        when(courseReviewRepository.findByCourseIdAndStudentId(5L, 20L)).thenReturn(Optional.empty());
        when(courseRepository.findById(5L)).thenReturn(Optional.of(course));
        when(courseReviewRepository.saveAndFlush(any(CourseReview.class))).thenAnswer(call -> call.getArgument(0));

        StudentCourseReviewDTO review = service.saveMyReview(5L, request(4, "  Bài giảng dễ hiểu  "));

        ArgumentCaptor<CourseReview> saved = ArgumentCaptor.forClass(CourseReview.class);
        verify(courseReviewRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCourse()).isSameAs(course);
        assertThat(saved.getValue().getStudent()).isSameAs(student);
        assertThat(saved.getValue().getCreatedAt()).isNotNull().isEqualTo(saved.getValue().getUpdatedAt());
        assertThat(review.isEligible()).isTrue();
        assertThat(review.getRating()).isEqualTo(4);
        assertThat(review.getContent()).isEqualTo("Bài giảng dễ hiểu");
    }

    @Test
    void sendingAgainUpdatesTheSameReview() {
        CourseReview existing = new CourseReview();
        existing.setId(9L);
        existing.setRating(2);
        existing.setContent("Khó");
        existing.setCreatedAt(Instant.parse("2026-11-01T00:00:00Z"));
        existing.setUpdatedAt(Instant.parse("2026-11-01T00:00:00Z"));
        when(studentCourseService.getAccess(5L)).thenReturn(access("60.00"));
        when(userRepository.findOneByLogin("child")).thenReturn(Optional.of(student));
        when(courseReviewRepository.findByCourseIdAndStudentId(5L, 20L)).thenReturn(Optional.of(existing));
        when(courseReviewRepository.saveAndFlush(existing)).thenReturn(existing);

        StudentCourseReviewDTO review = service.saveMyReview(5L, request(5, "   "));

        assertThat(existing.getId()).isEqualTo(9L);
        assertThat(existing.getRating()).isEqualTo(5);
        assertThat(existing.getContent()).isNull();
        assertThat(existing.getCreatedAt()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(existing.getUpdatedAt()).isAfter(existing.getCreatedAt());
        assertThat(review.getRating()).isEqualTo(5);
        verify(courseRepository, never()).findById(any());
    }

    @Test
    void concurrentFirstReviewIsReportedAsConflict() {
        when(studentCourseService.getAccess(5L)).thenReturn(access("50.00"));
        when(userRepository.findOneByLogin("child")).thenReturn(Optional.of(student));
        when(courseReviewRepository.findByCourseIdAndStudentId(5L, 20L)).thenReturn(Optional.empty());
        when(courseRepository.findById(5L)).thenReturn(Optional.of(new Course()));
        when(courseReviewRepository.saveAndFlush(any(CourseReview.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThatThrownBy(() -> service.saveMyReview(5L, request(3, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    private static StudentAccess access(String progress) {
        return StudentAccess.builder().accessStatus("ACTIVE").progressPercent(new BigDecimal(progress)).build();
    }

    private static StudentCourseReviewRequestDTO request(int rating, String content) {
        return StudentCourseReviewRequestDTO.builder().rating(rating).content(content).build();
    }
}
