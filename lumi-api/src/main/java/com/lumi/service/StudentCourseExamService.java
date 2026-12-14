package com.lumi.service;

import com.lumi.service.dto.StudentCourseExamAnswerRequestDTO;
import com.lumi.service.dto.StudentCourseExamAnswerResponseDTO;
import com.lumi.service.dto.StudentCourseExamAttemptResponseDTO;
import com.lumi.service.dto.StudentCourseExamOverviewResponseDTO;
import com.lumi.service.dto.StudentCourseExamResultResponseDTO;
import com.lumi.service.dto.StudentCourseExamSubmitRequestDTO;
import com.lumi.service.dto.StudentCourseExamSubmitResponseDTO;

public interface StudentCourseExamService {
    StudentCourseExamOverviewResponseDTO getOverview(Long courseId, Long examId);

    StudentCourseExamAttemptResponseDTO startAttempt(Long courseId, Long examId);

    StudentCourseExamAnswerResponseDTO saveAnswer(Long courseId, Long examId, Long attemptId, StudentCourseExamAnswerRequestDTO request);

    StudentCourseExamSubmitResponseDTO submitAttempt(Long courseId, Long examId, Long attemptId, StudentCourseExamSubmitRequestDTO request);

    StudentCourseExamResultResponseDTO getResult(Long courseId, Long examId, Long attemptId);
}
