package com.lumi.service.util;

import com.lumi.domain.Exam;

/** Quyết định course tự học: không giới hạn lượt, công bố điểm/lời giải ngay sau nộp. */
public final class CourseExamPolicy {

    public static final String RELEASE_MODE = "ON_SUBMIT";

    private CourseExamPolicy() {}

    public static boolean isExamType(String type) {
        return "EXAM".equals(type) || "LESSON_QUIZ".equals(type) || "CHAPTER_QUIZ".equals(type);
    }

    public static void apply(Exam exam) {
        if (
            exam.getCourse() != null &&
            exam.getStudyClass() == null &&
            exam.getClassMaterial() == null &&
            isExamType(exam.getAssessmentType())
        ) {
            exam.setMaxAttempts(null);
            exam.setResultReleaseMode(RELEASE_MODE);
            exam.setAnswerReleaseMode(RELEASE_MODE);
        }
    }
}
