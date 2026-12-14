package com.lumi.service.scheduler;

import com.lumi.repository.ExamAttemptRepository;
import com.lumi.service.impl.CourseExamSubmissionService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CourseExamTimeoutJob {

    private static final Logger LOG = LoggerFactory.getLogger(CourseExamTimeoutJob.class);
    private final ExamAttemptRepository attempts;
    private final CourseExamSubmissionService submissionService;

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void submitExpiredAttempts() {
        for (Long id : attempts.findExpiredCourseAttemptIds(Instant.now(), PageRequest.of(0, 100))) {
            try {
                // Mỗi lượt có transaction/row lock riêng; một lượt lỗi không rollback các lượt khác.
                submissionService.autoSubmitExpired(id);
            } catch (RuntimeException exception) {
                LOG.warn("Không tự nộp được lượt kiểm tra course {}: {}", id, exception.getClass().getSimpleName());
            }
        }
    }
}
