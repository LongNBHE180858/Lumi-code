package com.lumi.service.util;

import com.lumi.domain.ExamAttempt;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Bản chụp riêng ở server, không dùng trực tiếp làm response học sinh. */
public final class CourseExamSnapshot {

    private CourseExamSnapshot() {}

    public static Snapshot read(ObjectMapper mapper, ExamAttempt attempt, Long examId) {
        if (
            attempt.getDeadlineAt() == null ||
            attempt.getPresentationSnapshot() == null ||
            attempt.getRowVersion() == null ||
            attempt.getRowVersion() < 0
        ) throw invalid();
        try {
            Snapshot snapshot = mapper.readValue(attempt.getPresentationSnapshot(), Snapshot.class);
            if (
                (snapshot.schemaVersion() != 1 && snapshot.schemaVersion() != 2) ||
                !examId.equals(snapshot.examId()) ||
                snapshot.questions() == null ||
                snapshot.questions().isEmpty() ||
                snapshot.passScore() == null ||
                snapshot.passScore().signum() < 0 ||
                snapshot.passScore().compareTo(BigDecimal.valueOf(100)) > 0
            ) throw invalid();
            Set<Long> questionIds = new HashSet<>();
            Set<Long> optionIds = new HashSet<>();
            for (SnapshotQuestion q : snapshot.questions()) {
                if (
                    q == null ||
                    q.id() == null ||
                    q.id() <= 0 ||
                    !questionIds.add(q.id()) ||
                    q.content() == null ||
                    q.content().isBlank() ||
                    q.score() == null ||
                    q.score().signum() <= 0 ||
                    q.options() == null ||
                    q.options().size() < 2 ||
                    q.correctOptionId() == null
                ) throw invalid();
                boolean foundCorrect = false;
                for (SnapshotOption o : q.options()) {
                    if (
                        o == null || o.id() == null || o.id() <= 0 || !optionIds.add(o.id()) || o.content() == null || o.content().isBlank()
                    ) throw invalid();
                    if (q.correctOptionId().equals(o.id())) foundCorrect = true;
                }
                if (!foundCorrect) throw invalid();
            }
            return snapshot;
        } catch (RuntimeException exception) {
            throw invalid();
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài thiếu bản chụp đề hợp lệ. Cần kiểm tra lại dữ liệu.");
    }

    public record Snapshot(
        int schemaVersion,
        Long examId,
        Long examVersion,
        String title,
        Integer durationMinutes,
        BigDecimal passScore,
        String resultReleaseMode,
        String answerReleaseMode,
        List<SnapshotQuestion> questions,
        Instant closesAt
    ) {}

    public record SnapshotQuestion(
        Long id,
        String content,
        BigDecimal score,
        List<SnapshotOption> options,
        Long correctOptionId,
        String explanation
    ) {}

    public record SnapshotOption(Long id, String content) {}
}
