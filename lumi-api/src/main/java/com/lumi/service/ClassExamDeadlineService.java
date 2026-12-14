package com.lumi.service;

import com.lumi.repository.ExamAttemptRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ClassExamDeadlineService {

    private static final Logger LOG = LoggerFactory.getLogger(ClassExamDeadlineService.class);
    private final ExamAttemptRepository attempts;
    private final ClassroomExamService exams;
    private final TransactionTemplate transactions;

    public ClassExamDeadlineService(ExamAttemptRepository attempts, ClassroomExamService exams, PlatformTransactionManager manager) {
        this.attempts = attempts;
        this.exams = exams;
        this.transactions = new TransactionTemplate(manager);
    }

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void submitExpiredAttempts() {
        Instant now = Instant.now();
        for (Long id : attempts.findExpiredClassAttemptIds(now, PageRequest.of(0, 100))) {
            try {
                transactions.executeWithoutResult(status ->
                    attempts
                        .findByIdForUpdate(id)
                        .filter(attempt -> "IN_PROGRESS".equals(attempt.getStatus()))
                        .filter(
                            attempt ->
                                "LOCKED".equals(attempt.getMonitoringStatus()) ||
                                (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt()))
                        )
                        .ifPresent(exams::forceCompleteAttempt)
                );
            } catch (RuntimeException error) {
                LOG.warn("Không thể tự nộp lượt làm bài {}", id, error);
            }
        }
    }
}
