package com.lumi.service.impl;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.StudentCourseExamService;
import com.lumi.service.StudentCourseService;
import com.lumi.service.dto.StudentCourseExamAnswerRequestDTO;
import com.lumi.service.dto.StudentCourseExamAnswerResponseDTO;
import com.lumi.service.dto.StudentCourseExamAttemptResponseDTO;
import com.lumi.service.dto.StudentCourseExamAttemptResponseDTO.*;
import com.lumi.service.dto.StudentCourseExamAttemptScoreDTO;
import com.lumi.service.dto.StudentCourseExamOverviewResponseDTO;
import com.lumi.service.dto.StudentCourseExamResultResponseDTO;
import com.lumi.service.dto.StudentCourseExamSubmitRequestDTO;
import com.lumi.service.dto.StudentCourseExamSubmitResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO;
import com.lumi.service.util.CourseExamPolicy;
import com.lumi.service.util.CourseExamSnapshot;
import com.lumi.service.util.CourseExamSnapshot.*;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentCourseExamServiceImpl implements StudentCourseExamService {

    StudentCourseService studentCourseService;
    UserRepository userRepository;
    CourseRepository courseRepository;
    ExamRepository examRepository;
    ExamAttemptRepository attemptRepository;
    ExamQuestionRepository examQuestionRepository;
    QuestionOptionRepository optionRepository;
    ExamAnswerRepository answerRepository;
    QuestionRepository questionRepository;
    ObjectMapper objectMapper;
    CourseExamSubmissionService submissionService;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentCourseExamOverviewResponseDTO getOverview(Long courseId, Long examId) {
        validateIds(courseId, examId);
        User student = currentStudent();
        StudentCourseLearningResponseDTO learning = studentCourseService.getLearning(courseId);
        Exam exam = requireExam(courseId, examId, student, learning, false);
        List<ExamAttempt> attempts = attemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());
        Instant now = Instant.now();
        ExamAttempt active = activeAttempt(attempts, now);
        AttemptHistory history = attemptHistory(attempts, examId, now);
        String reason = blockReason(exam, student.getId(), active, now);
        if (active == null && history.hasPassed()) reason = "Bạn đã đạt bài kiểm tra này, không thể tạo lượt làm mới.";
        long questionCount = examQuestionRepository.countByExamId(examId);
        if (reason == null && active == null) {
            if (questionCount == 0) reason = "Bài kiểm tra chưa có câu hỏi.";
            else {
                try {
                    buildSnapshot(exam);
                } catch (ResponseStatusException exception) {
                    reason = exception.getReason();
                }
            }
        }
        Snapshot snapshot = active == null ? null : readSnapshot(active, examId);
        return StudentCourseExamOverviewResponseDTO.builder()
            .courseId(courseId)
            .examId(examId)
            .title(snapshot == null ? exam.getTitle() : snapshot.title())
            .assessmentType(exam.getAssessmentType())
            .questionCount(snapshot == null ? questionCount : snapshot.questions().size())
            .durationMinutes(snapshot == null ? exam.getDurationMinutes() : snapshot.durationMinutes())
            .passScore(snapshot == null ? exam.getPassScore() : snapshot.passScore())
            .maxAttempts(null)
            .usedAttempts(attempts.size())
            .remainingAttempts(null)
            .opensAt(exam.getOpensAt())
            .closesAt(exam.getClosesAt())
            .inProgressAttemptId(active == null ? null : active.getId())
            .deadlineAt(active == null ? null : active.getDeadlineAt())
            .serverTime(now)
            .canStart(reason == null && active == null)
            .canResume(reason == null && active != null)
            .blockReason(reason)
            .hasPassed(history.hasPassed())
            .completedAttempts(history.completedAttempts())
            .bestAttempt(history.bestAttempt())
            .latestAttempt(history.latestAttempt())
            .build();
    }

    @Override
    @Transactional
    public StudentCourseExamAttemptResponseDTO startAttempt(Long courseId, Long examId) {
        validateIds(courseId, examId);
        User student = currentStudent();
        // Khóa cùng tài khoản ở course và class trước khi kiểm tra/tạo lượt.
        userRepository
            .findForPurchaseAccess(student.getId())
            .orElseThrow(() -> failure(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
        courseRepository.findForBuilderUpdate(courseId).orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        StudentCourseLearningResponseDTO learning = studentCourseService.getLearning(courseId);
        Exam exam = requireExam(courseId, examId, student, learning, true);
        List<ExamAttempt> attempts = attemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());
        Instant now = Instant.now();
        ExamAttempt active = activeAttempt(attempts, now);
        String reason = blockReason(exam, student.getId(), active, now);
        if (reason != null) throw failure(HttpStatus.CONFLICT, reason);
        if (active != null) {
            return toAttempt(courseId, exam, active, readSnapshot(active, examId), attempts.size(), now);
        }

        if (attemptHistory(attempts, examId, now).hasPassed()) {
            throw failure(HttpStatus.CONFLICT, "Bạn đã đạt bài kiểm tra này, không thể tạo lượt làm mới.");
        }

        Snapshot snapshot = buildSnapshot(exam);
        Instant deadline = deadline(exam, now);
        ExamAttempt attempt = new ExamAttempt()
            .exam(exam)
            .student(student)
            .startTime(now)
            .deadlineAt(deadline)
            .status("IN_PROGRESS")
            .rowVersion(0L)
            .monitoringStatus("NONE");
        // Snapshot giữ cả đáp án/giải thích ở server để các API chấm sau dùng đúng phiên bản đề.
        attempt.setPresentationSnapshot(objectMapper.writeValueAsString(snapshot));
        attempt.setSecurityConfigSnapshot(exam.getSecurityConfig());
        attempt = attemptRepository.saveAndFlush(attempt);
        return toAttempt(courseId, exam, attempt, snapshot, attempts.size() + 1, now);
    }

    @Override
    @Transactional
    public StudentCourseExamAnswerResponseDTO saveAnswer(
        Long courseId,
        Long examId,
        Long attemptId,
        StudentCourseExamAnswerRequestDTO request
    ) {
        validateIds(courseId, examId);
        validateAnswerRequest(attemptId, request);
        User student = currentStudent();
        studentCourseService.validateLearningAccess(courseId);
        Exam exam = loadCourseExam(courseId, examId, student, false);

        // Chỉ khóa lượt của chính học sinh; không khóa course/exam khi mỗi người chọn đáp án.
        ExamAttempt attempt = attemptRepository
            .findForAnswerUpdate(attemptId, examId, student.getId())
            .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài của bạn trong đề này."));
        requireAnswerWindow(exam, attempt, Instant.now());
        Long currentVersion = attempt.getRowVersion();
        if (currentVersion == null || currentVersion < 0 || currentVersion == Long.MAX_VALUE) throw invalidSnapshot();
        if (!currentVersion.equals(request.getRowVersion())) {
            throw failure(HttpStatus.CONFLICT, "Đáp án đã được cập nhật. Hãy tải lại lượt làm trước khi đồng bộ tiếp.");
        }
        Snapshot snapshot = readSnapshot(attempt, examId);
        SnapshotQuestion presented = snapshot
            .questions()
            .stream()
            .filter(q -> q != null && request.getQuestionId().equals(q.id()))
            .findFirst()
            .orElseThrow(() -> failure(HttpStatus.BAD_REQUEST, "Câu hỏi không nằm trong đề của lượt làm này."));
        QuestionOption selected = requirePresentedOption(presented, request.getOptionId());

        List<ExamAnswer> matches = answerRepository.findByAttemptIdAndQuestionId(attemptId, presented.id());
        if (matches.size() > 1) throw failure(HttpStatus.CONFLICT, "Có đáp án trùng cho cùng câu hỏi. Cần kiểm tra lại dữ liệu.");
        ExamAnswer answer;
        if (matches.isEmpty()) {
            Question question = questionRepository
                .findById(presented.id())
                .orElseThrow(() -> failure(HttpStatus.CONFLICT, "Câu hỏi của lượt làm không còn tồn tại. Cần kiểm tra lại dữ liệu."));
            answer = new ExamAnswer().attempt(attempt).question(question).rowVersion(0L);
        } else {
            answer = matches.getFirst();
            Long answerVersion = answer.getRowVersion();
            if (answerVersion == null || answerVersion < 0 || answerVersion == Long.MAX_VALUE) {
                throw failure(HttpStatus.CONFLICT, "Phiên bản đáp án không hợp lệ.");
            }
            answer.setRowVersion(answerVersion + 1);
        }

        Instant now = Instant.now();
        requireAnswerWindow(exam, attempt, now); // Không chấp nhận ghi muộn sau khi chờ lock/truy vấn DB.
        answer.setOption(selected);
        answer.setTextAnswer(null);
        answer.setIsCorrect(null);
        answer.setScore(null);
        answer.setUpdatedAt(now);
        answerRepository.save(answer);
        attempt.setRowVersion(currentVersion + 1);
        attempt.setLastSavedAt(now);
        attemptRepository.saveAndFlush(attempt);
        return StudentCourseExamAnswerResponseDTO.builder()
            .attemptId(attemptId)
            .questionId(presented.id())
            .optionId(selected == null ? null : selected.getId())
            .rowVersion(attempt.getRowVersion())
            .lastSavedAt(now)
            .deadlineAt(attempt.getDeadlineAt())
            .serverTime(now)
            .build();
    }

    @Override
    @Transactional
    public StudentCourseExamSubmitResponseDTO submitAttempt(
        Long courseId,
        Long examId,
        Long attemptId,
        StudentCourseExamSubmitRequestDTO request
    ) {
        validateIds(courseId, examId);
        if (attemptId == null || attemptId <= 0 || request == null || request.getRowVersion() == null || request.getRowVersion() < 0) {
            throw failure(HttpStatus.BAD_REQUEST, "Dữ liệu nộp bài không hợp lệ.");
        }
        User student = currentStudent();
        studentCourseService.validateLearningAccess(courseId);
        loadCourseExam(courseId, examId, student, false);
        ExamAttempt attempt = attemptRepository
            .findForAnswerUpdate(attemptId, examId, student.getId())
            .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài của bạn trong đề này."));
        Instant now = Instant.now();
        if (!submissionService.isCompleted(attempt)) {
            if (!"IN_PROGRESS".equals(attempt.getStatus())) throw failure(HttpStatus.CONFLICT, "Lượt làm không thể nộp.");
            if (attempt.getDeadlineAt() == null) throw invalidSnapshot();
            if (now.isAfter(attempt.getDeadlineAt().plusSeconds(30))) {
                throw failure(HttpStatus.CONFLICT, "Đã quá thời gian cho phép gửi nộp bài. Hệ thống sẽ tự chốt các đáp án đã lưu.");
            }
            if (!request.getRowVersion().equals(attempt.getRowVersion())) {
                throw failure(HttpStatus.CONFLICT, "Đáp án đã được cập nhật. Hãy tải lại lượt làm trước khi nộp.");
            }
            submissionService.gradeLockedAttempt(attempt, now);
        }
        // Nộp lại chỉ trả biên nhận cũ. Điểm/lời giải được cung cấp qua API kết quả theo lịch công bố.
        return StudentCourseExamSubmitResponseDTO.builder()
            .attemptId(attempt.getId())
            .examId(examId)
            .status(attempt.getStatus())
            .rowVersion(attempt.getRowVersion())
            .submittedAt(attempt.getSubmittedAt())
            .deadlineAt(attempt.getDeadlineAt())
            .serverTime(now)
            .build();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentCourseExamResultResponseDTO getResult(Long courseId, Long examId, Long attemptId) {
        validateIds(courseId, examId);
        if (attemptId == null || attemptId <= 0) throw failure(HttpStatus.BAD_REQUEST, "Mã lượt làm không hợp lệ.");
        User student = currentStudent();
        studentCourseService.validateLearningAccess(courseId);
        loadCourseExam(courseId, examId, student, false);
        ExamAttempt attempt = attemptRepository
            .findByIdAndExamIdAndStudentId(attemptId, examId, student.getId())
            .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài của bạn trong đề này."));
        if (!submissionService.isCompleted(attempt) || attempt.getSubmittedAt() == null) {
            throw failure(HttpStatus.CONFLICT, "Lượt làm chưa được nộp và chấm xong.");
        }
        Snapshot snapshot = readSnapshot(attempt, examId);
        Instant now = Instant.now();
        // Quyết định course tự học áp dụng cả lượt cũ, giữ nguyên điểm và ngưỡng đạt đã chụp.
        Instant resultAt = attempt.getSubmittedAt();
        Instant answersAt = resultAt;
        boolean resultAvailable = !now.isBefore(resultAt);
        boolean answersAvailable = resultAvailable && answersAt != null && !now.isBefore(answersAt);
        BigDecimal totalScore = snapshot.questions().stream().map(SnapshotQuestion::score).reduce(BigDecimal.ZERO, BigDecimal::add);
        StudentCourseExamResultResponseDTO response = StudentCourseExamResultResponseDTO.builder()
            .courseId(courseId)
            .examId(examId)
            .attemptId(attemptId)
            .title(snapshot.title())
            .status(attempt.getStatus())
            .submittedAt(attempt.getSubmittedAt())
            .totalQuestions(snapshot.questions().size())
            .totalScore(totalScore)
            .passPercent(snapshot.passScore())
            .resultAvailable(resultAvailable)
            .answersAvailable(answersAvailable)
            .resultAvailableAt(resultAt)
            .answersAvailableAt(answersAt)
            .serverTime(now)
            .feedback(List.of())
            .build();
        if (!resultAvailable) return response;

        Map<Long, ExamAnswer> answers = gradedAnswers(attempt, snapshot);
        StudentCourseExamAttemptScoreDTO score = attemptScore(attempt, snapshot, answers);
        response.setEarnedScore(score.getEarnedScore());
        response.setScorePercent(score.getScorePercent());
        response.setPassed(score.isPassed());
        AttemptHistory history = attemptHistory(
            attemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId()),
            examId,
            now
        );
        response.setHasPassed(history.hasPassed());
        response.setCompletedAttempts(history.completedAttempts());
        response.setBestAttempt(history.bestAttempt());
        response.setLatestAttempt(history.latestAttempt());
        if (answersAvailable) response.setFeedback(resultFeedback(snapshot, answers));
        return response;
    }

    private AttemptHistory attemptHistory(List<ExamAttempt> attempts, Long examId, Instant now) {
        ScoredAttempt best = null;
        ScoredAttempt latest = null;
        int completed = 0;
        boolean hasPassed = false;
        Comparator<ExamAttempt> recency = Comparator.comparing(ExamAttempt::getStartTime).thenComparing(ExamAttempt::getId);
        for (ExamAttempt attempt : attempts) {
            if (!submissionService.isCompleted(attempt)) continue;
            if (
                attempt.getId() == null ||
                attempt.getStartTime() == null ||
                attempt.getSubmittedAt() == null ||
                attempt.getScore() == null ||
                attempt.getScore().signum() < 0 ||
                attempt.getScore().compareTo(BigDecimal.valueOf(100)) > 0
            ) {
                throw failure(HttpStatus.CONFLICT, "Lịch sử lượt làm chưa có kết quả chấm hợp lệ.");
            }
            if (now.isBefore(attempt.getSubmittedAt())) continue;
            Snapshot snapshot = readSnapshot(attempt, examId);
            ScoredAttempt candidate = new ScoredAttempt(attempt, snapshot);
            completed++;
            hasPassed |= attempt.getScore().compareTo(snapshot.passScore()) >= 0;
            if (latest == null || recency.compare(attempt, latest.attempt()) > 0) latest = candidate;
            if (
                best == null ||
                attempt.getScore().compareTo(best.attempt().getScore()) > 0 ||
                (attempt.getScore().compareTo(best.attempt().getScore()) == 0 && recency.compare(attempt, best.attempt()) > 0)
            ) best = candidate;
        }
        if (best == null) return new AttemptHistory(false, 0, null, null);

        // Chỉ tải đáp án của tối đa hai lượt để hiển thị điểm gốc; không query đáp án cho từng lượt lịch sử.
        Map<Long, ScoredAttempt> selected = new LinkedHashMap<>();
        selected.put(best.attempt().getId(), best);
        selected.put(latest.attempt().getId(), latest);
        Map<Long, List<ExamAnswer>> rows = new HashMap<>();
        for (ExamAnswer answer : answerRepository.findByAttemptIdIn(List.copyOf(selected.keySet()))) {
            if (answer.getAttempt() == null || !selected.containsKey(answer.getAttempt().getId())) {
                throw failure(HttpStatus.CONFLICT, "Đáp án không thuộc lượt làm cần tổng hợp.");
            }
            rows.computeIfAbsent(answer.getAttempt().getId(), id -> new ArrayList<>()).add(answer);
        }
        Map<Long, StudentCourseExamAttemptScoreDTO> scores = new HashMap<>();
        for (ScoredAttempt item : selected.values()) {
            Map<Long, ExamAnswer> answers = gradedAnswers(item.snapshot(), rows.getOrDefault(item.attempt().getId(), List.of()));
            scores.put(item.attempt().getId(), attemptScore(item.attempt(), item.snapshot(), answers));
        }
        return new AttemptHistory(hasPassed, completed, scores.get(best.attempt().getId()), scores.get(latest.attempt().getId()));
    }

    private StudentCourseExamAttemptScoreDTO attemptScore(ExamAttempt attempt, Snapshot snapshot, Map<Long, ExamAnswer> answers) {
        BigDecimal earned = answers.values().stream().map(ExamAnswer::getScore).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = snapshot.questions().stream().map(SnapshotQuestion::score).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal percent = earned.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
        if (attempt.getScore() == null || attempt.getScore().compareTo(percent) != 0) {
            throw failure(HttpStatus.CONFLICT, "Điểm đã lưu không khớp với kết quả chấm của lượt làm.");
        }
        return StudentCourseExamAttemptScoreDTO.builder()
            .attemptId(attempt.getId())
            .earnedScore(earned)
            .totalScore(total)
            .scorePercent(attempt.getScore())
            .passPercent(snapshot.passScore())
            .passed(attempt.getScore().compareTo(snapshot.passScore()) >= 0)
            .submittedAt(attempt.getSubmittedAt())
            .build();
    }

    private record ScoredAttempt(ExamAttempt attempt, Snapshot snapshot) {}

    private record AttemptHistory(
        boolean hasPassed,
        int completedAttempts,
        StudentCourseExamAttemptScoreDTO bestAttempt,
        StudentCourseExamAttemptScoreDTO latestAttempt
    ) {}

    private Map<Long, ExamAnswer> gradedAnswers(ExamAttempt attempt, Snapshot snapshot) {
        return gradedAnswers(snapshot, answerRepository.findByAttemptId(attempt.getId()));
    }

    private Map<Long, ExamAnswer> gradedAnswers(Snapshot snapshot, List<ExamAnswer> rows) {
        Map<Long, SnapshotQuestion> questions = snapshot
            .questions()
            .stream()
            .collect(Collectors.toMap(SnapshotQuestion::id, Function.identity()));
        Map<Long, ExamAnswer> answers = new LinkedHashMap<>();
        for (ExamAnswer row : rows) {
            SnapshotQuestion q = row.getQuestion() == null ? null : questions.get(row.getQuestion().getId());
            Long selected = row.getOption() == null ? null : row.getOption().getId();
            if (
                q == null ||
                answers.putIfAbsent(q.id(), row) != null ||
                (selected != null &&
                    q
                        .options()
                        .stream()
                        .noneMatch(o -> selected.equals(o.id())))
            ) {
                throw failure(HttpStatus.CONFLICT, "Đáp án đã lưu không khớp với đề của lượt làm.");
            }
            boolean correct = q.correctOptionId().equals(selected);
            BigDecimal score = correct ? q.score() : BigDecimal.ZERO;
            if (
                row.getIsCorrect() == null ||
                row.getIsCorrect() != correct ||
                row.getScore() == null ||
                row.getScore().compareTo(score) != 0
            ) {
                throw failure(HttpStatus.CONFLICT, "Đáp án chưa có kết quả chấm hợp lệ.");
            }
        }
        return answers;
    }

    private List<StudentCourseExamResultResponseDTO.QuestionFeedback> resultFeedback(Snapshot snapshot, Map<Long, ExamAnswer> answers) {
        return snapshot
            .questions()
            .stream()
            .map(q -> {
                ExamAnswer answer = answers.get(q.id());
                Long selected = answer == null || answer.getOption() == null ? null : answer.getOption().getId();
                return StudentCourseExamResultResponseDTO.QuestionFeedback.builder()
                    .questionId(q.id())
                    .content(q.content())
                    .maxScore(q.score())
                    .earnedScore(answer == null ? BigDecimal.ZERO : answer.getScore())
                    .options(
                        q
                            .options()
                            .stream()
                            .map(o -> OptionItem.builder().id(o.id()).content(o.content()).build())
                            .toList()
                    )
                    .selectedOptionId(selected)
                    .correctOptionId(q.correctOptionId())
                    .isCorrect(q.correctOptionId().equals(selected))
                    .explanation(q.explanation())
                    .build();
            })
            .toList();
    }

    private void validateAnswerRequest(Long attemptId, StudentCourseExamAnswerRequestDTO request) {
        if (
            attemptId == null ||
            attemptId <= 0 ||
            request == null ||
            request.getQuestionId() == null ||
            request.getQuestionId() <= 0 ||
            (request.getOptionId() != null && request.getOptionId() <= 0) ||
            request.getRowVersion() == null ||
            request.getRowVersion() < 0 ||
            request.getRowVersion() == Long.MAX_VALUE
        ) {
            throw failure(HttpStatus.BAD_REQUEST, "Dữ liệu lưu đáp án không hợp lệ.");
        }
    }

    private void requireAnswerWindow(Exam exam, ExamAttempt attempt, Instant now) {
        if (!"IN_PROGRESS".equals(attempt.getStatus())) throw failure(HttpStatus.CONFLICT, "Lượt làm đã kết thúc, không thể sửa đáp án.");
        if (attempt.getDeadlineAt() == null || !now.isBefore(attempt.getDeadlineAt())) {
            throw failure(HttpStatus.CONFLICT, "Đã hết thời gian làm bài, không thể sửa đáp án.");
        }
        if (exam.getOpensAt() != null && now.isBefore(exam.getOpensAt())) throw failure(
            HttpStatus.CONFLICT,
            "Bài kiểm tra chưa đến giờ mở."
        );
        if (exam.getClosesAt() != null && !now.isBefore(exam.getClosesAt())) throw failure(HttpStatus.CONFLICT, "Bài kiểm tra đã đóng.");
    }

    private QuestionOption requirePresentedOption(SnapshotQuestion question, Long optionId) {
        if (optionId == null) return null; // Cho phép bỏ lựa chọn, không xóa bản ghi/phiên bản đáp án.
        if (question.options() == null) throw invalidSnapshot();
        if (
            question
                .options()
                .stream()
                .noneMatch(o -> optionId.equals(o.id()))
        ) {
            throw failure(HttpStatus.BAD_REQUEST, "Lựa chọn không thuộc câu hỏi trong lượt làm này.");
        }
        QuestionOption option = optionRepository
            .findById(optionId)
            .orElseThrow(() -> failure(HttpStatus.CONFLICT, "Lựa chọn của lượt làm không còn tồn tại. Cần kiểm tra lại dữ liệu."));
        if (option.getQuestion() == null || !question.id().equals(option.getQuestion().getId())) {
            throw failure(HttpStatus.CONFLICT, "Lựa chọn đã thay đổi câu hỏi. Cần kiểm tra lại dữ liệu.");
        }
        return option;
    }

    private User currentStudent() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> failure(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập."));
        User user = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> failure(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
        if (
            !user.isActivated() ||
            user
                .getAuthorities()
                .stream()
                .noneMatch(a -> AuthoritiesConstants.STUDENT.equals(a.getName()))
        ) {
            throw failure(HttpStatus.FORBIDDEN, "Chỉ học sinh đang được kích hoạt được sử dụng chức năng này.");
        }
        return user;
    }

    private void validateIds(Long courseId, Long examId) {
        if (courseId == null || courseId <= 0 || examId == null || examId <= 0) {
            throw failure(HttpStatus.BAD_REQUEST, "Mã khóa học hoặc bài kiểm tra không hợp lệ.");
        }
    }

    private Exam requireExam(Long courseId, Long examId, User student, StudentCourseLearningResponseDTO learning, boolean lock) {
        Exam exam = loadCourseExam(courseId, examId, student, lock);
        if (
            "CHAPTER_QUIZ".equals(exam.getAssessmentType()) &&
            learning
                .getChapters()
                .stream()
                .noneMatch(ch -> ch.getId().equals(exam.getChapter().getId()))
        ) throw missingExam();
        if (
            "LESSON_QUIZ".equals(exam.getAssessmentType()) &&
            learning
                .getChapters()
                .stream()
                .flatMap(ch -> ch.getLessons().stream())
                .noneMatch(l -> l.getId().equals(exam.getLesson().getId()))
        ) throw missingExam();
        return exam;
    }

    private Exam loadCourseExam(Long courseId, Long examId, User student, boolean lock) {
        Exam exam = (lock ? examRepository.findByIdForUpdate(examId) : examRepository.findById(examId)).orElseThrow(this::missingExam);
        if (
            exam.getCourse() == null ||
            !courseId.equals(exam.getCourse().getId()) ||
            exam.getStatus() != RecordStatus.ACTIVE ||
            Boolean.TRUE.equals(exam.getIsDeleted()) ||
            exam.getStudyClass() != null ||
            exam.getClassMaterial() != null ||
            (exam.getAssignedStudent() != null && !student.getId().equals(exam.getAssignedStudent().getId()))
        ) throw missingExam();

        if ("EXAM".equals(exam.getAssessmentType())) {
            if (exam.getChapter() != null || exam.getLesson() != null) throw missingExam();
        } else if ("CHAPTER_QUIZ".equals(exam.getAssessmentType())) {
            if (
                exam.getLesson() != null ||
                exam.getChapter() == null ||
                exam.getChapter().getCourse() == null ||
                !courseId.equals(exam.getChapter().getCourse().getId())
            ) throw missingExam();
        } else if ("LESSON_QUIZ".equals(exam.getAssessmentType())) {
            boolean published =
                exam.getLesson() != null &&
                exam.getLesson().getStatus() == RecordStatus.ACTIVE &&
                exam.getLesson().getChapter() != null &&
                exam.getLesson().getChapter().getCourse() != null &&
                courseId.equals(exam.getLesson().getChapter().getCourse().getId());
            if (
                !published || (exam.getChapter() != null && !exam.getChapter().getId().equals(exam.getLesson().getChapter().getId()))
            ) throw missingExam();
        } else throw missingExam();
        return exam;
    }

    private ExamAttempt activeAttempt(List<ExamAttempt> attempts, Instant now) {
        List<ExamAttempt> active = attempts
            .stream()
            .filter(a -> "IN_PROGRESS".equals(a.getStatus()) && (a.getDeadlineAt() == null || a.getDeadlineAt().isAfter(now)))
            .toList();
        if (active.size() > 1) throw failure(HttpStatus.CONFLICT, "Có nhiều lượt đang làm cho cùng đề. Cần kiểm tra lại dữ liệu.");
        return active.isEmpty() ? null : active.getFirst();
    }

    private String blockReason(Exam exam, Long studentId, ExamAttempt active, Instant now) {
        if (exam.getOpensAt() != null && now.isBefore(exam.getOpensAt())) return "Bài kiểm tra chưa đến giờ mở.";
        if (exam.getClosesAt() != null && !now.isBefore(exam.getClosesAt())) return "Bài kiểm tra đã đóng.";
        if (attemptRepository.existsOtherActiveExamAttempt(studentId, exam.getId(), now)) return "Bạn đang làm một bài kiểm tra khác.";
        if (active != null) return null; // Resume không tiêu tốn thêm lượt và không tính lại deadline.
        if ((exam.getDurationMinutes() == null || exam.getDurationMinutes() <= 0) && exam.getClosesAt() == null) {
            return "Bài kiểm tra chưa có thời lượng hoặc giờ đóng hợp lệ.";
        }
        if (exam.getDurationMinutes() != null && exam.getDurationMinutes() < 0) return "Thời lượng bài kiểm tra không hợp lệ.";
        if (exam.getPassScore() == null || exam.getPassScore().signum() < 0 || exam.getPassScore().compareTo(BigDecimal.valueOf(100)) > 0) {
            return "Điểm đạt của bài kiểm tra không hợp lệ.";
        }
        return null;
    }

    private Instant deadline(Exam exam, Instant now) {
        Instant deadline =
            exam.getDurationMinutes() != null && exam.getDurationMinutes() > 0
                ? now.plusSeconds(exam.getDurationMinutes() * 60L)
                : exam.getClosesAt();
        return exam.getClosesAt() != null && deadline.isAfter(exam.getClosesAt()) ? exam.getClosesAt() : deadline;
    }

    private Snapshot buildSnapshot(Exam exam) {
        List<SnapshotQuestion> questions = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (ExamQuestion item : examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId())) {
            Question q = item.getQuestion();
            if (
                q == null ||
                q.getId() == null ||
                !ids.add(q.getId()) ||
                Boolean.TRUE.equals(q.getIsDeleted()) ||
                !"MCQ".equals(q.getType()) ||
                q.getContent() == null ||
                q.getContent().isBlank() ||
                item.getScore() == null ||
                item.getScore().signum() <= 0
            ) throw invalidQuestions();
            List<QuestionOption> options = optionRepository.findByQuestionIdOrderByOrderIndexAsc(q.getId());
            List<QuestionOption> correct = options
                .stream()
                .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                .toList();
            if (
                options.size() < 2 ||
                correct.size() != 1 ||
                options.stream().anyMatch(o -> o.getId() == null || o.getContent() == null || o.getContent().isBlank())
            ) throw invalidQuestions();
            questions.add(
                new SnapshotQuestion(
                    q.getId(),
                    q.getContent(),
                    item.getScore(),
                    options
                        .stream()
                        .map(o -> new SnapshotOption(o.getId(), o.getContent()))
                        .toList(),
                    correct.getFirst().getId(),
                    q.getExplanation()
                )
            );
        }
        if (questions.isEmpty()) throw failure(HttpStatus.CONFLICT, "Bài kiểm tra chưa có câu hỏi.");
        if (Boolean.TRUE.equals(exam.getShuffleQuestions())) Collections.shuffle(questions);
        return new Snapshot(
            2,
            exam.getId(),
            exam.getVersion(),
            exam.getTitle(),
            exam.getDurationMinutes(),
            exam.getPassScore(),
            CourseExamPolicy.RELEASE_MODE,
            CourseExamPolicy.RELEASE_MODE,
            List.copyOf(questions),
            exam.getClosesAt()
        );
    }

    private Snapshot readSnapshot(ExamAttempt attempt, Long examId) {
        return CourseExamSnapshot.read(objectMapper, attempt, examId);
    }

    private StudentCourseExamAttemptResponseDTO toAttempt(
        Long courseId,
        Exam exam,
        ExamAttempt attempt,
        Snapshot snapshot,
        int used,
        Instant now
    ) {
        Map<Long, SnapshotQuestion> presented = snapshot
            .questions()
            .stream()
            .collect(Collectors.toMap(SnapshotQuestion::id, Function.identity()));
        List<AnswerItem> saved = new ArrayList<>();
        Set<Long> answered = new HashSet<>();
        for (ExamAnswer answer : answerRepository.findByAttemptId(attempt.getId())) {
            SnapshotQuestion q = answer.getQuestion() == null ? null : presented.get(answer.getQuestion().getId());
            Long optionId = answer.getOption() == null ? null : answer.getOption().getId();
            if (
                q == null ||
                !answered.add(q.id()) ||
                (optionId != null &&
                    q
                        .options()
                        .stream()
                        .noneMatch(o -> optionId.equals(o.id())))
            ) {
                throw failure(HttpStatus.CONFLICT, "Đáp án đã lưu không khớp với lượt làm bài.");
            }
            saved.add(AnswerItem.builder().questionId(q.id()).optionId(optionId).build());
        }
        return StudentCourseExamAttemptResponseDTO.builder()
            .courseId(courseId)
            .examId(exam.getId())
            .examVersion(snapshot.examVersion())
            .attemptId(attempt.getId())
            .title(snapshot.title())
            .status(attempt.getStatus())
            .durationMinutes(snapshot.durationMinutes())
            .passScore(snapshot.passScore())
            .startedAt(attempt.getStartTime())
            .deadlineAt(attempt.getDeadlineAt())
            .serverTime(now)
            .rowVersion(attempt.getRowVersion())
            .remainingAttempts(null)
            .questions(
                snapshot
                    .questions()
                    .stream()
                    .map(q ->
                        QuestionItem.builder()
                            .id(q.id())
                            .content(q.content())
                            .score(q.score())
                            .options(
                                q
                                    .options()
                                    .stream()
                                    .map(o -> OptionItem.builder().id(o.id()).content(o.content()).build())
                                    .toList()
                            )
                            .build()
                    )
                    .toList()
            )
            .savedAnswers(saved)
            .build();
    }

    private ResponseStatusException missingExam() {
        return failure(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra đã công bố trong khóa học này.");
    }

    private ResponseStatusException invalidQuestions() {
        return failure(HttpStatus.CONFLICT, "Đề cần có câu trắc nghiệm một đáp án đúng, nội dung và điểm hợp lệ.");
    }

    private ResponseStatusException invalidSnapshot() {
        return failure(HttpStatus.CONFLICT, "Lượt làm bài thiếu bản chụp đề hợp lệ. Cần kiểm tra lại dữ liệu.");
    }

    private ResponseStatusException failure(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
