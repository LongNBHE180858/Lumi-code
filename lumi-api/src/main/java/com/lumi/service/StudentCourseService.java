package com.lumi.service;

import com.lumi.service.dto.CourseOverviewResponse.StudentAccess;
import com.lumi.service.dto.PageResponseDTO;
import com.lumi.service.dto.StudentCourseEnrollmentResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO;
import com.lumi.service.dto.StudentCourseListItemDTO;
import com.lumi.service.dto.StudentLessonCompletionResponseDTO;
import com.lumi.service.dto.StudentLessonDetailResponseDTO;
import com.lumi.service.dto.StudentLessonMediaAccessResponseDTO;
import com.lumi.service.dto.StudentLessonPositionRequestDTO;
import com.lumi.service.dto.StudentLessonProgressDTO;
import com.lumi.service.dto.StudentPracticeDTO;

public interface StudentCourseService {
    StudentAccess getAccess(Long courseId);

    PageResponseDTO<StudentCourseListItemDTO> list(int page, int size, String keyword, Long subjectId, Long gradeId, String learningStatus);

    StudentCourseEnrollmentResponseDTO enrollFree(Long courseId);

    StudentCourseLearningResponseDTO getLearning(Long courseId);

    StudentLessonDetailResponseDTO getLesson(Long courseId, Long lessonId);

    StudentLessonMediaAccessResponseDTO getMediaAccess(Long courseId, Long lessonId, String type, Long materialId);

    StudentLessonProgressDTO savePosition(Long courseId, Long lessonId, StudentLessonPositionRequestDTO request);

    StudentLessonCompletionResponseDTO completeLesson(Long courseId, Long lessonId);

    StudentPracticeDTO.Overview getPracticeOverview(Long courseId, Long lessonId, Long examId);

    StudentPracticeDTO.AttemptView startPracticeAttempt(Long courseId, Long lessonId, Long examId);

    StudentPracticeDTO.SaveDraftResponse savePracticeDraft(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SaveDraftRequest request
    );

    StudentPracticeDTO.CheckQuestionResponse checkQuestion(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        Long questionId,
        StudentPracticeDTO.CheckQuestionRequest request
    );

    StudentPracticeDTO.ResultView submitPractice(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SubmitRequest request
    );

    StudentPracticeDTO.ResultView getPracticeResult(Long courseId, Long lessonId, Long examId, Long attemptId);
}
