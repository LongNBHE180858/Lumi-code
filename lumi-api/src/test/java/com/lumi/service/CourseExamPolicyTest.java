package com.lumi.service;

import static org.assertj.core.api.Assertions.*;

import com.lumi.domain.*;
import com.lumi.service.dto.InstructorExamDTOs.CreateExamInput;
import com.lumi.service.util.CourseExamPolicy;
import com.lumi.service.util.InstructorCourseHelper;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class CourseExamPolicyTest {

    @Test
    void builderIgnoresFiniteLimitForAllCourseExamTypesButPreservesPracticeAndCheckpoints() {
        CreateExamInput input = new CreateExamInput("Đề mẫu", 15, BigDecimal.valueOf(60), 5, false, null);
        User author = new User();
        author.setId(1L);
        for (String type : List.of("EXAM", "LESSON_QUIZ", "CHAPTER_QUIZ")) {
            Exam exam = InstructorCourseHelper.initBaseExam(input, type, author);
            assertThat(exam.getMaxAttempts()).isNull();
            assertThat(exam.getResultReleaseMode()).isEqualTo("ON_SUBMIT");
            assertThat(exam.getAnswerReleaseMode()).isEqualTo("ON_SUBMIT");
        }
        for (String type : List.of("PRACTICE", "VIDEO_CHECKPOINT")) {
            assertThat(InstructorCourseHelper.initBaseExam(input, type, author).getMaxAttempts()).isEqualTo(5);
        }
    }

    @Test
    void updatingSettingsDoesNotChangeClassOrPracticePolicy() {
        Course course = new Course().id(10L);
        Exam classExam = new Exam()
            .course(course)
            .studyClass(new StudyClass().id(20L))
            .assessmentType("EXAM")
            .maxAttempts(3)
            .resultReleaseMode("AFTER_CLOSE")
            .answerReleaseMode("NEVER");
        CourseExamPolicy.apply(classExam);
        assertThat(classExam.getMaxAttempts()).isEqualTo(3);
        assertThat(classExam.getAnswerReleaseMode()).isEqualTo("NEVER");
        Exam practice = new Exam().course(course).assessmentType("PRACTICE").maxAttempts(2).answerReleaseMode("NEVER");
        CourseExamPolicy.apply(practice);
        assertThat(practice.getMaxAttempts()).isEqualTo(2);
        assertThat(practice.getAnswerReleaseMode()).isEqualTo("NEVER");
    }
}
