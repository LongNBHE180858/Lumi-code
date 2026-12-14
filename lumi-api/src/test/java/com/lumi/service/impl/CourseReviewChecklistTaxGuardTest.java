package com.lumi.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.service.dto.*;
import com.lumi.service.dto.InstructorCourseDTOs.ChapterNode;
import com.lumi.service.dto.InstructorCourseDTOs.LessonNode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class CourseReviewChecklistTaxGuardTest {

    private CourseDTO readyCourse(BigDecimal price, boolean systemCourse) {
        CourseDTO dto = new CourseDTO();
        dto.setId(10L);
        dto.setVersion(1L);
        dto.setStatus(RecordStatus.DRAFT);
        dto.setIsSystemCourse(systemCourse);
        dto.setTitle("Toán 6 nâng cao");
        SubjectDTO subject = new SubjectDTO();
        subject.setId(1L);
        subject.setName("Toán");
        dto.setSubject(subject);
        GradeDTO grade = new GradeDTO();
        grade.setId(6L);
        grade.setName("Lớp 6");
        dto.setGrade(grade);
        dto.setShortDescription("Mô tả ngắn");
        dto.setDescription("Mô tả chi tiết khóa học");
        dto.setTargetAudience("Học sinh lớp 6");
        dto.setLearningObjectives(List.of("Nắm vững phân số"));
        dto.setThumbnailUrl("private/thumb.png");
        dto.setPrice(price);
        dto.setAccessDurationValue(12);
        dto.setAccessDurationUnit("MONTH");
        return dto;
    }

    private List<ChapterNode> readyChapters() {
        ChapterDTO ch = new ChapterDTO();
        ch.setId(1L);
        ch.setTitle("Chương 1");
        LessonDTO lesson = new LessonDTO();
        lesson.setId(100L);
        lesson.setTitle("Bài 1");
        lesson.setVideoUrl("private/video.mp4");
        return List.of(new ChapterNode(ch, List.of(new LessonNode(lesson, List.of()))));
    }

    @Test
    void freeCourseDoesNotRequireTaxVerification() {
        var state = CourseReviewChecklistImpl.evaluate(readyCourse(BigDecimal.ZERO, false), readyChapters(), null, "UNVERIFIED", null);
        assertThat(state.canSubmit()).isTrue();
        assertThat(state.checks()).noneMatch(c -> "tax-verification".equals(c.code()));
    }

    @Test
    void paidCourseBlocksSubmissionUntilTaxVerificationIsApproved() {
        var unverified = CourseReviewChecklistImpl.evaluate(
            readyCourse(new BigDecimal("299000"), false),
            readyChapters(),
            null,
            "UNVERIFIED",
            null
        );
        assertThat(unverified.canSubmit()).isFalse();
        assertThat(unverified.taxVerificationStatus()).isEqualTo("UNVERIFIED");
        assertThat(unverified.checks()).anyMatch(
            c -> "tax-verification".equals(c.code()) && "account-settings".equals(c.tab()) && c.required() && !c.complete()
        );

        var pending = CourseReviewChecklistImpl.evaluate(
            readyCourse(new BigDecimal("299000"), false),
            readyChapters(),
            null,
            "PENDING",
            null
        );
        assertThat(pending.canSubmit()).isFalse();

        var rejected = CourseReviewChecklistImpl.evaluate(
            readyCourse(new BigDecimal("299000"), false),
            readyChapters(),
            null,
            "REJECTED",
            "Sai số tài khoản"
        );
        assertThat(rejected.canSubmit()).isFalse();
        assertThat(rejected.taxRejectionReason()).isEqualTo("Sai số tài khoản");

        var approved = CourseReviewChecklistImpl.evaluate(
            readyCourse(new BigDecimal("299000"), false),
            readyChapters(),
            null,
            "APPROVED",
            null
        );
        assertThat(approved.canSubmit()).isTrue();
        assertThat(approved.checks()).anyMatch(c -> "tax-verification".equals(c.code()) && c.complete());
    }
}
