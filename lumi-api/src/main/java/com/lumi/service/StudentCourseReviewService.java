package com.lumi.service;

import com.lumi.service.dto.StudentCourseReviewDTO;
import com.lumi.service.dto.StudentCourseReviewRequestDTO;

public interface StudentCourseReviewService {
    StudentCourseReviewDTO getMyReview(Long courseId);

    StudentCourseReviewDTO saveMyReview(Long courseId, StudentCourseReviewRequestDTO request);
}
