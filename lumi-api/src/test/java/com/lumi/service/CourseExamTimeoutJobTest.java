package com.lumi.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.repository.ExamAttemptRepository;
import com.lumi.service.impl.CourseExamSubmissionService;
import com.lumi.service.scheduler.CourseExamTimeoutJob;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class CourseExamTimeoutJobTest {

    @Test
    void processesBoundedBatchAndContinuesWhenOneAttemptNeedsRepair() {
        ExamAttemptRepository attempts = mock(ExamAttemptRepository.class);
        CourseExamSubmissionService grading = mock(CourseExamSubmissionService.class);
        when(attempts.findExpiredCourseAttemptIds(any(), eq(PageRequest.of(0, 100)))).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("test")).when(grading).autoSubmitExpired(1L);
        new CourseExamTimeoutJob(attempts, grading).submitExpiredAttempts();
        verify(grading).autoSubmitExpired(1L);
        verify(grading).autoSubmitExpired(2L);
    }
}
