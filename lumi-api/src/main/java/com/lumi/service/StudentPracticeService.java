package com.lumi.service;

import com.lumi.service.dto.StudentPracticeDTO;

/**
 * Service interface for student lesson practice attempts, answer checking, and knowledge progress tracking.
 */
public interface StudentPracticeService {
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
