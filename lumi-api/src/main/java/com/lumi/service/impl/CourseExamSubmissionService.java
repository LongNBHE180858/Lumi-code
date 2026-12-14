package com.lumi.service.impl;

import com.lumi.domain.Exam;
import com.lumi.domain.ExamAnswer;
import com.lumi.domain.ExamAttempt;
import com.lumi.repository.ExamAnswerRepository;
import com.lumi.repository.ExamAttemptRepository;
import com.lumi.service.util.CourseExamSnapshot;
import com.lumi.service.util.CourseExamSnapshot.SnapshotQuestion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Chỉ được gọi sau khi bên gọi đã khóa attempt; không có endpoint công khai. */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CourseExamSubmissionService {

    ExamAttemptRepository attemptRepository;
    ExamAnswerRepository answerRepository;
    ObjectMapper objectMapper;

    public boolean isCompleted(ExamAttempt attempt) {
        return "SUBMITTED".equals(attempt.getStatus()) || "AUTO_SUBMITTED".equals(attempt.getStatus());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void gradeLockedAttempt(ExamAttempt attempt, Instant now) {
        if (isCompleted(attempt)) return;
        if (!isCourseExam(attempt.getExam()) || !"IN_PROGRESS".equals(attempt.getStatus())) throw conflict("Lượt làm không thể nộp.");
        var snapshot = CourseExamSnapshot.read(objectMapper, attempt, attempt.getExam().getId());
        if (attempt.getRowVersion() == Long.MAX_VALUE) throw conflict("Phiên bản lượt làm không hợp lệ.");
        Map<Long, SnapshotQuestion> questions = snapshot
            .questions()
            .stream()
            .collect(Collectors.toMap(SnapshotQuestion::id, Function.identity()));
        List<ExamAnswer> rows = answerRepository.findByAttemptId(attempt.getId());
        Set<Long> seen = new HashSet<>();
        for (ExamAnswer row : rows) {
            SnapshotQuestion q = row.getQuestion() == null ? null : questions.get(row.getQuestion().getId());
            Long selected = row.getOption() == null ? null : row.getOption().getId();
            if (
                q == null ||
                !seen.add(q.id()) ||
                (selected != null &&
                    q
                        .options()
                        .stream()
                        .noneMatch(o -> selected.equals(o.id())))
            ) {
                throw conflict("Đáp án đã lưu không khớp với đề của lượt làm.");
            }
            if (row.getRowVersion() == null || row.getRowVersion() < 0 || row.getRowVersion() == Long.MAX_VALUE) throw conflict(
                "Phiên bản đáp án không hợp lệ."
            );
        }
        BigDecimal total = snapshot.questions().stream().map(SnapshotQuestion::score).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal earned = BigDecimal.ZERO;
        for (ExamAnswer row : rows) {
            SnapshotQuestion q = questions.get(row.getQuestion().getId());
            boolean correct = row.getOption() != null && q.correctOptionId().equals(row.getOption().getId());
            BigDecimal score = correct ? q.score() : BigDecimal.ZERO;
            earned = earned.add(score);
            row.setIsCorrect(correct);
            row.setScore(score);
            row.setUpdatedAt(now);
            row.setRowVersion(row.getRowVersion() + 1);
        }
        // Câu chưa lưu đáp án được tính 0; không tạo hàng rỗng hoặc đọc lại đáp án đúng hiện tại.
        answerRepository.saveAll(rows);
        boolean expired = !now.isBefore(attempt.getDeadlineAt());
        attempt.setScore(earned.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP));
        attempt.setStatus(expired ? "AUTO_SUBMITTED" : "SUBMITTED");
        attempt.setEndTime(expired ? attempt.getDeadlineAt() : now);
        attempt.setSubmittedAt(now);
        attempt.setRowVersion(attempt.getRowVersion() + 1);
        attemptRepository.saveAndFlush(attempt);
    }

    @Transactional
    public void autoSubmitExpired(Long attemptId) {
        ExamAttempt attempt = attemptRepository.findByIdForUpdate(attemptId).orElse(null);
        Instant now = Instant.now();
        if (
            attempt == null ||
            !isCourseExam(attempt.getExam()) ||
            !"IN_PROGRESS".equals(attempt.getStatus()) ||
            attempt.getDeadlineAt() == null ||
            now.isBefore(attempt.getDeadlineAt()) ||
            attempt.getPresentationSnapshot() == null
        ) return;
        gradeLockedAttempt(attempt, now);
    }

    private boolean isCourseExam(Exam exam) {
        return (
            exam != null &&
            exam.getCourse() != null &&
            exam.getStudyClass() == null &&
            exam.getClassMaterial() == null &&
            ("EXAM".equals(exam.getAssessmentType()) ||
                "LESSON_QUIZ".equals(exam.getAssessmentType()) ||
                "CHAPTER_QUIZ".equals(exam.getAssessmentType()))
        );
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
