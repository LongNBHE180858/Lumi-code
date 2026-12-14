package com.lumi.service.impl;

import com.lumi.domain.Exam;
import com.lumi.domain.ExamAnswer;
import com.lumi.domain.ExamAttempt;
import com.lumi.domain.ExamQuestion;
import com.lumi.domain.KnowledgeEdge;
import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.Lesson;
import com.lumi.domain.Question;
import com.lumi.domain.QuestionKnowledgeLink;
import com.lumi.domain.QuestionOption;
import com.lumi.domain.StudentKnowledgeProgress;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.ExamAnswerRepository;
import com.lumi.repository.ExamAttemptRepository;
import com.lumi.repository.ExamQuestionRepository;
import com.lumi.repository.ExamRepository;
import com.lumi.repository.KnowledgeEdgeRepository;
import com.lumi.repository.QuestionKnowledgeLinkRepository;
import com.lumi.repository.QuestionOptionRepository;
import com.lumi.repository.QuestionRepository;
import com.lumi.repository.StudentKnowledgeProgressRepository;
import com.lumi.service.StudentCourseService;
import com.lumi.service.StudentPracticeService;
import com.lumi.service.dto.StudentPracticeDTO;
import com.lumi.service.util.PracticeMasteryCalculator;
import com.lumi.service.util.PracticeMasteryCalculator.DifficultyTier;
import com.lumi.service.util.PracticeMasteryCalculator.EvaluatedCluster;
import com.lumi.service.util.PracticeMasteryCalculator.MasteryComputation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentPracticeServiceImpl implements StudentPracticeService {

    StudentCourseService studentCourseService;
    ExamRepository examRepository;
    ExamQuestionRepository examQuestionRepository;
    ExamAttemptRepository examAttemptRepository;
    ExamAnswerRepository examAnswerRepository;
    QuestionOptionRepository questionOptionRepository;
    QuestionRepository questionRepository;
    QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;
    StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;
    KnowledgeEdgeRepository knowledgeEdgeRepository;

    @Override
    public StudentPracticeDTO.Overview getPracticeOverview(Long courseId, Long lessonId, Long examId) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId, student.getId());

        List<ExamAttempt> attempts = examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());
        Instant now = Instant.now();
        Long inProgressAttemptId = attempts
            .stream()
            .filter(a -> "IN_PROGRESS".equals(a.getStatus()) && (a.getDeadlineAt() == null || a.getDeadlineAt().isAfter(now)))
            .map(ExamAttempt::getId)
            .findFirst()
            .orElse(null);

        Optional<ExamAttempt> lastSubmitted = attempts
            .stream()
            .filter(a -> !"IN_PROGRESS".equals(a.getStatus()))
            .findFirst();

        StudentPracticeDTO.AttemptSummary lastSummary = lastSubmitted
            .map(a ->
                StudentPracticeDTO.AttemptSummary.builder()
                    .attemptId(a.getId())
                    .score(a.getScore())
                    .passed(exam.getPassScore() == null || (a.getScore() != null && a.getScore().compareTo(exam.getPassScore()) >= 0))
                    .status(a.getStatus())
                    .submittedAt(a.getSubmittedAt())
                    .build()
            )
            .orElse(null);

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        int questionCount = !examQuestions.isEmpty() ? examQuestions.size() : (int) examQuestionRepository.countByExamId(examId);
        StudentPracticeDTO.LessonMastery lessonMastery = computeLessonMastery(exam, student.getId(), examQuestions, List.of());

        return StudentPracticeDTO.Overview.builder()
            .examId(exam.getId())
            .title(exam.getTitle())
            .durationMinutes(exam.getDurationMinutes())
            .passScore(exam.getPassScore())
            .questionCount(questionCount)
            .maxAttempts(exam.getMaxAttempts())
            .usedAttempts(attempts.size())
            .inProgressAttemptId(inProgressAttemptId)
            .lastAttempt(lastSummary)
            .lessonMastery(lessonMastery)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.AttemptView startPracticeAttempt(Long courseId, Long lessonId, Long examId) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId, student.getId());
        Instant now = Instant.now();

        List<ExamAttempt> previous = examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());

        ExamAttempt attempt = previous
            .stream()
            .filter(a -> "IN_PROGRESS".equals(a.getStatus()) && (a.getDeadlineAt() == null || a.getDeadlineAt().isAfter(now)))
            .findFirst()
            .orElse(null);

        if (attempt == null) {
            Instant deadline =
                exam.getDurationMinutes() != null && exam.getDurationMinutes() > 0
                    ? now.plusSeconds(exam.getDurationMinutes() * 60L)
                    : now.plus(7, ChronoUnit.DAYS);

            attempt = new ExamAttempt()
                .exam(exam)
                .student(student)
                .startTime(now)
                .deadlineAt(deadline)
                .status("IN_PROGRESS")
                .rowVersion(0L)
                .monitoringStatus("NONE");
            attempt = examAttemptRepository.saveAndFlush(attempt);
        }

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        List<ExamAnswer> saved = examAnswerRepository.findByAttemptId(attempt.getId());
        Map<Long, ExamAnswer> savedAnswersMap = saved
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        List<StudentPracticeDTO.QuestionView> questionViews = examQuestions
            .stream()
            .map(eq -> buildQuestionView(eq, exam, student, savedAnswersMap))
            .toList();

        List<StudentPracticeDTO.AnswerItem> savedAnswers = saved
            .stream()
            .map(a ->
                StudentPracticeDTO.AnswerItem.builder()
                    .questionId(a.getQuestion().getId())
                    .optionId(a.getOption() != null ? a.getOption().getId() : null)
                    .build()
            )
            .toList();

        StudentPracticeDTO.LessonMastery lessonMastery = computeLessonMastery(exam, student.getId(), examQuestions, saved);

        return StudentPracticeDTO.AttemptView.builder()
            .attemptId(attempt.getId())
            .examId(exam.getId())
            .title(exam.getTitle())
            .durationMinutes(exam.getDurationMinutes())
            .passScore(exam.getPassScore())
            .deadlineAt(attempt.getDeadlineAt())
            .questions(questionViews)
            .savedAnswers(savedAnswers)
            .lessonMastery(lessonMastery)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.SaveDraftResponse savePracticeDraft(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SaveDraftRequest request
    ) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        requirePracticeExam(courseId, lessonId, examId, student.getId());

        ExamAttempt attempt = requireOwnedAttempt(attemptId, examId, student.getId(), true);
        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài đã kết thúc.");
        }

        Instant now = Instant.now();
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        Map<Long, ExamQuestion> questionsMap = examQuestions
            .stream()
            .collect(Collectors.toMap(q -> q.getQuestion().getId(), Function.identity()));
        Map<Long, ExamAnswer> byQuestion = examAnswerRepository
            .findByAttemptId(attemptId)
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        List<ExamAnswer> toSave = upsertSubmittedAnswers(
            attempt,
            request != null ? request.getAnswers() : null,
            questionsMap,
            byQuestion,
            now
        );
        attempt.setLastSavedAt(now);
        examAttemptRepository.save(attempt);

        return new StudentPracticeDTO.SaveDraftResponse(toSave.size(), now);
    }

    @Override
    @Transactional
    public StudentPracticeDTO.CheckQuestionResponse checkQuestion(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        Long questionId,
        StudentPracticeDTO.CheckQuestionRequest request
    ) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId, student.getId());
        ExamAttempt attempt = requireOwnedAttempt(attemptId, examId, student.getId(), true);

        Question question = questionRepository
            .findById(questionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi."));

        List<ExamQuestion> eqList = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        boolean belongsToPractice = eqList.stream().anyMatch(eq -> questionId.equals(eq.getQuestion().getId()));
        boolean isSimilarQuestion =
            question.getPreviousQuestion() != null &&
            eqList.stream().anyMatch(eq -> question.getPreviousQuestion().getId().equals(eq.getQuestion().getId()));
        if (!belongsToPractice && !isSimilarQuestion) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Câu hỏi không thuộc bài luyện tập này.");
        }

        List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(questionId);
        QuestionOption selected = options
            .stream()
            .filter(o -> Objects.equals(o.getId(), request.getOptionId()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phương án không thuộc câu hỏi này."));

        QuestionOption correctOption = options
            .stream()
            .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
            .findFirst()
            .orElse(null);

        boolean isCorrect = correctOption != null && Objects.equals(selected.getId(), correctOption.getId());
        Instant now = Instant.now();

        List<ExamAnswer> existingAnswers = examAnswerRepository.findByAttemptId(attemptId);
        ExamAnswer answer = existingAnswers
            .stream()
            .filter(a -> a.getQuestion().getId().equals(questionId))
            .findFirst()
            .orElse(null);

        boolean alreadyChecked = answer != null && answer.getIsCorrect() != null;
        boolean parentAlreadyCorrect =
            question.getPreviousQuestion() != null &&
            existingAnswers
                .stream()
                .anyMatch(
                    a ->
                        Objects.equals(a.getQuestion().getId(), question.getPreviousQuestion().getId()) &&
                        Boolean.TRUE.equals(a.getIsCorrect())
                );

        if (answer == null) {
            answer = new ExamAnswer().attempt(attempt).question(question).rowVersion(0L);
        } else {
            answer.setRowVersion((answer.getRowVersion() == null ? 0L : answer.getRowVersion()) + 1);
        }
        answer.setOption(selected);
        answer.setIsCorrect(isCorrect);

        BigDecimal qScore = eqList
            .stream()
            .filter(eq -> eq.getQuestion().getId().equals(questionId))
            .map(ExamQuestion::getScore)
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(BigDecimal.ONE);
        answer.setScore(isCorrect ? qScore : BigDecimal.ZERO);
        answer.setUpdatedAt(now);
        examAnswerRepository.save(answer);

        attempt.setLastSavedAt(now);
        examAttemptRepository.save(attempt);

        List<ExamAnswer> currentAttemptAnswers = PracticeMasteryCalculator.mergeAnswers(existingAnswers, List.of(answer));

        List<Question> similarQuestions = questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(questionId);
        boolean hasSimilar = !similarQuestions.isEmpty();
        List<StudentPracticeDTO.QuestionView> similarViews = new ArrayList<>();
        if (hasSimilar) {
            for (Question sq : similarQuestions) {
                List<QuestionOption> sqOptions = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(sq.getId());
                Integer sqDiff = PracticeMasteryCalculator.resolveEffectiveDifficulty(sq);
                DifficultyTier sqTier = PracticeMasteryCalculator.resolveDifficultyTier(sqDiff);
                similarViews.add(
                    StudentPracticeDTO.QuestionView.builder()
                        .id(sq.getId())
                        .content(sq.getContent())
                        .difficulty(sqDiff)
                        .difficultyTier(sqTier.name())
                        .score(BigDecimal.ONE)
                        .options(toOptionViews(sqOptions))
                        .hasSimilarQuestion(false)
                        .build()
                );
            }
        }

        List<KnowledgeNode> targetNodes = resolveQuestionKnowledgeNodes(question, exam.getLesson());
        List<StudentPracticeDTO.KnowledgeNodeProgress> nodeProgresses =
            !alreadyChecked && !parentAlreadyCorrect
                ? recalculateStudentKnowledgeNodes(student, targetNodes, currentAttemptAnswers, now)
                : buildKnowledgeNodeProgressList(student.getId(), targetNodes);
        StudentPracticeDTO.KnowledgeNodeProgress primary = nodeProgresses.isEmpty() ? null : nodeProgresses.get(0);
        StudentPracticeDTO.LessonMastery lessonMastery = computeLessonMastery(exam, student.getId(), eqList, currentAttemptAnswers);

        return StudentPracticeDTO.CheckQuestionResponse.builder()
            .questionId(questionId)
            .selectedOptionId(selected.getId())
            .correctOptionId(correctOption != null ? correctOption.getId() : null)
            .isCorrect(isCorrect)
            .explanation(question.getExplanation())
            .hasSimilarQuestion(hasSimilar)
            .similarQuestions(similarViews)
            .knowledgeNodeId(primary != null ? primary.getKnowledgeNodeId() : null)
            .knowledgeNodeTitle(primary != null ? primary.getKnowledgeNodeTitle() : null)
            .masteryScore(primary != null ? primary.getMasteryScore() : null)
            .bayesianMasteryScore(primary != null ? primary.getBayesianMasteryScore() : null)
            .deficitPercentage(primary != null ? primary.getDeficitPercentage() : null)
            .knowledgeNodes(nodeProgresses)
            .lessonMastery(lessonMastery)
            .build();
    }

    @Override
    @Transactional
    public StudentPracticeDTO.ResultView submitPractice(
        Long courseId,
        Long lessonId,
        Long examId,
        Long attemptId,
        StudentPracticeDTO.SubmitRequest request
    ) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId, student.getId());
        ExamAttempt attempt = requireOwnedAttempt(attemptId, examId, student.getId(), true);

        if ("SUBMITTED".equals(attempt.getStatus()) || "AUTO_SUBMITTED".equals(attempt.getStatus())) {
            return buildResultView(attempt, exam, List.of());
        }

        Instant now = Instant.now();
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(examId);
        Map<Long, ExamQuestion> questionsMap = examQuestions
            .stream()
            .collect(Collectors.toMap(q -> q.getQuestion().getId(), Function.identity()));
        List<ExamAnswer> existingAttemptAnswers = examAnswerRepository.findByAttemptId(attemptId);
        Map<Long, ExamAnswer> savedByQuestion = existingAttemptAnswers
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        upsertSubmittedAnswers(attempt, request != null ? request.getAnswers() : null, questionsMap, savedByQuestion, now);

        BigDecimal totalScore = BigDecimal.ZERO;
        BigDecimal earnedScore = BigDecimal.ZERO;
        List<ExamAnswer> gradedRows = new ArrayList<>();
        Map<Long, KnowledgeNode> touchedNodes = new LinkedHashMap<>();

        for (ExamQuestion eq : examQuestions) {
            Long qId = eq.getQuestion().getId();
            ExamAnswer ans = savedByQuestion.get(qId);
            Long optId = ans != null && ans.getOption() != null ? ans.getOption().getId() : null;
            List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(qId);
            QuestionOption selected = null;
            if (optId != null) {
                selected = options
                    .stream()
                    .filter(o -> Objects.equals(o.getId(), optId))
                    .findFirst()
                    .orElse(null);
            }
            boolean isCorrect = selected != null && Boolean.TRUE.equals(selected.getIsCorrect());
            BigDecimal qScore = eq.getScore() != null ? eq.getScore() : BigDecimal.ONE;
            totalScore = totalScore.add(qScore);
            if (isCorrect) {
                earnedScore = earnedScore.add(qScore);
            }
            if (ans == null) {
                ans = new ExamAnswer().attempt(attempt).question(eq.getQuestion()).rowVersion(0L);
            } else {
                ans.setRowVersion((ans.getRowVersion() == null ? 0L : ans.getRowVersion()) + 1);
            }
            ans.setOption(selected);
            ans.setIsCorrect(isCorrect);
            ans.setScore(isCorrect ? qScore : BigDecimal.ZERO);
            ans.setUpdatedAt(now);
            gradedRows.add(ans);

            for (KnowledgeNode kn : resolveQuestionKnowledgeNodes(eq.getQuestion(), exam.getLesson())) {
                if (kn != null && kn.getId() != null) {
                    touchedNodes.putIfAbsent(kn.getId(), kn);
                }
            }
        }
        examAnswerRepository.saveAll(gradedRows);

        BigDecimal finalScore =
            totalScore.signum() == 0
                ? BigDecimal.ZERO
                : earnedScore.multiply(PracticeMasteryCalculator.HUNDRED).divide(totalScore, 2, RoundingMode.HALF_UP);

        attempt.setScore(finalScore);
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(now);
        attempt.setEndTime(now);
        attempt.setRowVersion((attempt.getRowVersion() == null ? 0L : attempt.getRowVersion()) + 1);
        examAttemptRepository.save(attempt);

        List<ExamAnswer> allAttemptAnswers = PracticeMasteryCalculator.mergeAnswers(existingAttemptAnswers, gradedRows);
        if (!touchedNodes.isEmpty()) {
            recalculateStudentKnowledgeNodes(student, touchedNodes.values(), allAttemptAnswers, now);
        }

        return buildResultView(attempt, exam, allAttemptAnswers);
    }

    @Override
    public StudentPracticeDTO.ResultView getPracticeResult(Long courseId, Long lessonId, Long examId, Long attemptId) {
        User student = studentCourseService.getAuthorizedStudentForPractice(courseId, lessonId);
        Exam exam = requirePracticeExam(courseId, lessonId, examId, student.getId());
        ExamAttempt attempt = requireOwnedAttempt(attemptId, examId, student.getId(), false);

        if ("IN_PROGRESS".equals(attempt.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài chưa được nộp.");
        }

        return buildResultView(attempt, exam, List.of());
    }

    private ExamAttempt requireOwnedAttempt(Long attemptId, Long examId, Long studentId, boolean forUpdate) {
        ExamAttempt attempt = (
            forUpdate ? examAttemptRepository.findByIdForUpdate(attemptId) : examAttemptRepository.findById(attemptId)
        ).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài."));
        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), studentId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Lượt làm bài không hợp lệ.");
        }
        return attempt;
    }

    private Exam requirePracticeExam(Long courseId, Long lessonId, Long examId, Long studentId) {
        Exam exam = examRepository
            .findById(examId)
            .filter(e -> !Boolean.TRUE.equals(e.getIsDeleted()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài luyện tập."));
        // Không cho dùng API luyện tập/check đáp án để truy cập đề kiểm tra.
        if (
            !"PRACTICE".equals(exam.getAssessmentType()) ||
            exam.getStatus() != RecordStatus.ACTIVE ||
            exam.getStudyClass() != null ||
            exam.getClassMaterial() != null ||
            (exam.getAssignedStudent() != null && !exam.getAssignedStudent().getId().equals(studentId))
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài luyện tập đã công bố.");
        }
        if (exam.getCourse() == null || !courseId.equals(exam.getCourse().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài luyện tập không thuộc khóa học này.");
        }
        if (exam.getLesson() == null || !lessonId.equals(exam.getLesson().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài luyện tập không thuộc bài học này.");
        }
        return exam;
    }

    private List<ExamAnswer> upsertSubmittedAnswers(
        ExamAttempt attempt,
        List<StudentPracticeDTO.AnswerItem> items,
        Map<Long, ExamQuestion> questionsMap,
        Map<Long, ExamAnswer> savedByQuestion,
        Instant now
    ) {
        List<ExamAnswer> toSave = new ArrayList<>();
        if (items == null) return toSave;
        for (StudentPracticeDTO.AnswerItem item : items) {
            if (!questionsMap.containsKey(item.getQuestionId())) continue;
            ExamAnswer row = savedByQuestion.get(item.getQuestionId());
            if (row == null) {
                row = new ExamAnswer().attempt(attempt).question(questionsMap.get(item.getQuestionId()).getQuestion()).rowVersion(0L);
                savedByQuestion.put(item.getQuestionId(), row);
            } else {
                row.setRowVersion((row.getRowVersion() == null ? 0L : row.getRowVersion()) + 1);
            }
            if (item.getOptionId() != null) {
                QuestionOption opt = questionOptionRepository.findById(item.getOptionId()).orElse(null);
                row.setOption(opt);
            } else {
                row.setOption(null);
            }
            row.setUpdatedAt(now);
            toSave.add(row);
        }
        examAnswerRepository.saveAll(toSave);
        return toSave;
    }

    private StudentPracticeDTO.QuestionView buildQuestionView(
        ExamQuestion eq,
        Exam exam,
        User student,
        Map<Long, ExamAnswer> savedAnswersMap
    ) {
        Question q = eq.getQuestion();
        List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(q.getId());
        List<Question> similarList = questionRepository.findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(q.getId());
        boolean hasSimilar = !similarList.isEmpty();

        ExamAnswer existingAns = savedAnswersMap.get(q.getId());
        StudentPracticeDTO.AnswerFeedback feedback = null;
        List<StudentPracticeDTO.QuestionView> similarViews = new ArrayList<>();

        if (existingAns != null && existingAns.getIsCorrect() != null) {
            feedback = buildCheckedAnswerFeedback(q, existingAns, options, student.getId(), exam.getLesson());
            if (hasSimilar) {
                for (Question sq : similarList) {
                    List<QuestionOption> sqOptions = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(sq.getId());
                    ExamAnswer sqAns = savedAnswersMap.get(sq.getId());
                    StudentPracticeDTO.AnswerFeedback sqFeedback =
                        sqAns != null && sqAns.getIsCorrect() != null
                            ? buildCheckedAnswerFeedback(sq, sqAns, sqOptions, student.getId(), exam.getLesson())
                            : null;
                    Integer sqDiff = PracticeMasteryCalculator.resolveEffectiveDifficulty(sq);
                    similarViews.add(
                        StudentPracticeDTO.QuestionView.builder()
                            .id(sq.getId())
                            .content(sq.getContent())
                            .difficulty(sqDiff)
                            .difficultyTier(PracticeMasteryCalculator.resolveDifficultyTier(sqDiff).name())
                            .score(BigDecimal.ONE)
                            .options(toOptionViews(sqOptions))
                            .hasSimilarQuestion(false)
                            .checkedAnswer(sqFeedback)
                            .build()
                    );
                }
            }
        }

        Integer qDiff = PracticeMasteryCalculator.resolveEffectiveDifficulty(q);
        return StudentPracticeDTO.QuestionView.builder()
            .id(q.getId())
            .content(q.getContent())
            .difficulty(qDiff)
            .difficultyTier(PracticeMasteryCalculator.resolveDifficultyTier(qDiff).name())
            .score(eq.getScore() != null ? eq.getScore() : BigDecimal.ONE)
            .options(toOptionViews(options))
            .hasSimilarQuestion(hasSimilar)
            .checkedAnswer(feedback)
            .similarQuestions(similarViews)
            .build();
    }

    private StudentPracticeDTO.AnswerFeedback buildCheckedAnswerFeedback(
        Question q,
        ExamAnswer existingAns,
        List<QuestionOption> options,
        Long studentId,
        Lesson lesson
    ) {
        QuestionOption correctOpt = options
            .stream()
            .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
            .findFirst()
            .orElse(null);

        List<StudentPracticeDTO.KnowledgeNodeProgress> nodeProgresses = buildKnowledgeNodeProgressList(
            studentId,
            resolveQuestionKnowledgeNodes(q, lesson)
        );
        StudentPracticeDTO.KnowledgeNodeProgress primary = nodeProgresses.isEmpty() ? null : nodeProgresses.get(0);

        return StudentPracticeDTO.AnswerFeedback.builder()
            .selectedOptionId(existingAns.getOption() != null ? existingAns.getOption().getId() : null)
            .correctOptionId(correctOpt != null ? correctOpt.getId() : null)
            .isCorrect(Boolean.TRUE.equals(existingAns.getIsCorrect()))
            .explanation(q.getExplanation())
            .knowledgeNodeId(primary != null ? primary.getKnowledgeNodeId() : null)
            .knowledgeNodeTitle(primary != null ? primary.getKnowledgeNodeTitle() : null)
            .masteryScore(primary != null ? primary.getMasteryScore() : null)
            .bayesianMasteryScore(primary != null ? primary.getBayesianMasteryScore() : null)
            .deficitPercentage(primary != null ? primary.getDeficitPercentage() : null)
            .knowledgeNodes(nodeProgresses)
            .build();
    }

    private List<StudentPracticeDTO.OptionView> toOptionViews(List<QuestionOption> options) {
        return options
            .stream()
            .map(o -> StudentPracticeDTO.OptionView.builder().id(o.getId()).content(o.getContent()).build())
            .toList();
    }

    private StudentPracticeDTO.LessonMastery computeLessonMastery(
        Exam exam,
        Long studentId,
        List<ExamQuestion> examQuestions,
        List<ExamAnswer> extraAnswers
    ) {
        List<ExamQuestion> questions =
            examQuestions != null ? examQuestions : examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        Map<Long, Question> lessonRootQuestions = new LinkedHashMap<>();
        for (ExamQuestion eq : questions) {
            if (eq.getQuestion() != null && eq.getQuestion().getId() != null) {
                lessonRootQuestions.put(eq.getQuestion().getId(), eq.getQuestion());
            }
        }

        List<ExamAnswer> dbExamAnswers = examAnswerRepository.findGradedAnswersByExamIdAndStudentId(exam.getId(), studentId);
        List<ExamAnswer> scopedExtras = new ArrayList<>();
        if (extraAnswers != null) {
            for (ExamAnswer ans : extraAnswers) {
                if (
                    ans != null &&
                    ans.getIsCorrect() != null &&
                    (ans.getAttempt() == null ||
                        ans.getAttempt().getExam() == null ||
                        Objects.equals(ans.getAttempt().getExam().getId(), exam.getId()))
                ) {
                    scopedExtras.add(ans);
                }
            }
        }

        List<ExamAnswer> merged = PracticeMasteryCalculator.mergeAnswers(dbExamAnswers, scopedExtras);
        List<EvaluatedCluster> allClusters = PracticeMasteryCalculator.evaluateLatestClusters(merged, lessonRootQuestions);
        List<EvaluatedCluster> lessonClusters = lessonRootQuestions.isEmpty()
            ? allClusters
            : allClusters
                  .stream()
                  .filter(c -> lessonRootQuestions.containsKey(c.rootQuestionId()))
                  .toList();

        MasteryComputation comp = PracticeMasteryCalculator.computeTieredMastery(lessonClusters);
        int totalQuestions = !lessonRootQuestions.isEmpty() ? lessonRootQuestions.size() : comp.totalClusters();

        return StudentPracticeDTO.LessonMastery.builder()
            .masteryScore(comp.masteryScore())
            .bayesianMasteryScore(comp.bayesianMasteryScore())
            .deficitPercentage(comp.deficitPercentage())
            .answeredQuestions(comp.totalClusters())
            .totalQuestions(totalQuestions)
            .easyCount(comp.easyCount())
            .mediumCount(comp.mediumCount())
            .hardCount(comp.hardCount())
            .easyCredit(comp.easyCredit())
            .mediumCredit(comp.mediumCredit())
            .hardCredit(comp.hardCredit())
            .build();
    }

    private Map<Long, List<EvaluatedCluster>> loadClustersByNodeId(Long studentId, List<ExamAnswer> extraAnswers) {
        List<ExamAnswer> dbAnswers = examAnswerRepository.findGradedLearningAnswersByStudentId(studentId);
        List<ExamAnswer> mergedAnswers = PracticeMasteryCalculator.mergeAnswers(dbAnswers, extraAnswers);
        if (mergedAnswers.isEmpty()) return Map.of();

        List<EvaluatedCluster> clusters = PracticeMasteryCalculator.evaluateLatestClusters(mergedAnswers, Map.of());
        Set<Long> allQuestionIds = new LinkedHashSet<>();
        for (EvaluatedCluster c : clusters) {
            allQuestionIds.addAll(c.answeredQuestionIds());
        }

        Map<Long, Set<Long>> questionToNodeIds = loadQuestionKnowledgeNodeIdsMap(allQuestionIds);
        Map<Long, List<EvaluatedCluster>> clustersByNodeId = new HashMap<>();
        for (EvaluatedCluster cluster : clusters) {
            Set<Long> knIds = resolveClusterKnowledgeNodeIds(cluster, questionToNodeIds);
            for (Long knId : knIds) {
                clustersByNodeId.computeIfAbsent(knId, k -> new ArrayList<>()).add(cluster);
            }
        }
        return clustersByNodeId;
    }

    private List<StudentPracticeDTO.KnowledgeNodeProgress> recalculateStudentKnowledgeNodes(
        User student,
        Collection<KnowledgeNode> targetNodes,
        List<ExamAnswer> extraAnswers,
        Instant now
    ) {
        if (targetNodes == null || targetNodes.isEmpty()) return List.of();

        Map<Long, List<EvaluatedCluster>> clustersByNodeId = loadClustersByNodeId(student.getId(), extraAnswers);
        List<StudentPracticeDTO.KnowledgeNodeProgress> nodeProgresses = new ArrayList<>();
        Set<Long> visitedParents = new HashSet<>();

        for (KnowledgeNode kn : targetNodes) {
            if (kn == null || kn.getId() == null) continue;
            Long knId = kn.getId();
            List<EvaluatedCluster> nodeClusters = clustersByNodeId.getOrDefault(knId, List.of());
            MasteryComputation comp = PracticeMasteryCalculator.computeTieredMastery(nodeClusters);

            StudentKnowledgeProgress progress = studentKnowledgeProgressRepository
                .findFirstByStudentIdAndKnowledgeNodeId(student.getId(), knId)
                .orElse(null);

            if (progress == null) {
                progress = new StudentKnowledgeProgress();
                progress.setStudent(student);
                progress.setKnowledgeNode(kn);
            }
            progress.setCalculationVersion(PracticeMasteryCalculator.CALCULATION_VERSION);
            progress.setMasteryScore(comp.masteryScore());
            progress.setBayesianMasteryScore(comp.bayesianMasteryScore());
            progress.setEvidenceCount(comp.totalClusters());
            progress.setUpdatedAt(now);
            studentKnowledgeProgressRepository.save(progress);

            nodeProgresses.add(PracticeMasteryCalculator.toKnowledgeNodeProgressDto(kn, progress, comp));
            propagateMasteryToParents(student, knId, now, visitedParents);
        }

        return nodeProgresses;
    }

    private Map<Long, Set<Long>> loadQuestionKnowledgeNodeIdsMap(Set<Long> questionIds) {
        Map<Long, Set<Long>> result = new HashMap<>();
        if (questionIds == null || questionIds.isEmpty()) return result;

        List<QuestionKnowledgeLink> batchLinks = questionKnowledgeLinkRepository.findByQuestionIdInOrderByIdAsc(questionIds);
        if (batchLinks != null && !batchLinks.isEmpty()) {
            for (QuestionKnowledgeLink link : batchLinks) {
                if (
                    link.getQuestion() != null &&
                    link.getQuestion().getId() != null &&
                    link.getKnowledgeNode() != null &&
                    link.getKnowledgeNode().getId() != null
                ) {
                    result.computeIfAbsent(link.getQuestion().getId(), k -> new LinkedHashSet<>()).add(link.getKnowledgeNode().getId());
                }
            }
            return result;
        }

        for (Long qId : questionIds) {
            List<QuestionKnowledgeLink> links = questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(qId);
            if (links != null) {
                for (QuestionKnowledgeLink link : links) {
                    if (link.getKnowledgeNode() != null && link.getKnowledgeNode().getId() != null) {
                        result.computeIfAbsent(qId, k -> new LinkedHashSet<>()).add(link.getKnowledgeNode().getId());
                    }
                }
            }
        }
        return result;
    }

    private Set<Long> resolveClusterKnowledgeNodeIds(EvaluatedCluster cluster, Map<Long, Set<Long>> questionToNodeIds) {
        Set<Long> knIds = new LinkedHashSet<>();
        Set<Long> rootLinks = questionToNodeIds.get(cluster.rootQuestionId());
        if (rootLinks != null && !rootLinks.isEmpty()) {
            knIds.addAll(rootLinks);
        } else {
            for (Long qId : cluster.answeredQuestionIds()) {
                Set<Long> qLinks = questionToNodeIds.get(qId);
                if (qLinks != null) knIds.addAll(qLinks);
            }
        }

        if (knIds.isEmpty() && cluster.lesson() != null) {
            Lesson lesson = cluster.lesson();
            if (lesson.getKnowledgeNodes() != null && Hibernate.isInitialized(lesson.getKnowledgeNodes())) {
                for (KnowledgeNode kn : lesson.getKnowledgeNodes()) {
                    if (kn != null && kn.getId() != null) {
                        knIds.add(kn.getId());
                    }
                }
            }
            if (knIds.isEmpty() && lesson.getKnowledgeNode() != null && lesson.getKnowledgeNode().getId() != null) {
                knIds.add(lesson.getKnowledgeNode().getId());
            }
        }
        return knIds;
    }

    private List<KnowledgeNode> resolveQuestionKnowledgeNodes(Question question, Lesson lesson) {
        Map<Long, KnowledgeNode> unique = new LinkedHashMap<>();
        if (question != null && question.getId() != null) {
            collectLinksInto(question.getId(), unique);
            if (unique.isEmpty() && question.getPreviousQuestion() != null && question.getPreviousQuestion().getId() != null) {
                collectLinksInto(question.getPreviousQuestion().getId(), unique);
            }
        }
        if (unique.isEmpty() && lesson != null) {
            if (lesson.getKnowledgeNodes() != null && Hibernate.isInitialized(lesson.getKnowledgeNodes())) {
                for (KnowledgeNode kn : lesson.getKnowledgeNodes()) {
                    if (kn != null && kn.getId() != null) {
                        unique.putIfAbsent(kn.getId(), kn);
                    }
                }
            }
            if (unique.isEmpty() && lesson.getKnowledgeNode() != null && lesson.getKnowledgeNode().getId() != null) {
                unique.put(lesson.getKnowledgeNode().getId(), lesson.getKnowledgeNode());
            }
        }
        return List.copyOf(unique.values());
    }

    private void collectLinksInto(Long questionId, Map<Long, KnowledgeNode> unique) {
        List<QuestionKnowledgeLink> links = questionKnowledgeLinkRepository.findByQuestionIdOrderByIdAsc(questionId);
        for (QuestionKnowledgeLink link : links) {
            if (link.getKnowledgeNode() != null && link.getKnowledgeNode().getId() != null) {
                unique.putIfAbsent(link.getKnowledgeNode().getId(), link.getKnowledgeNode());
            }
        }
    }

    private List<StudentPracticeDTO.KnowledgeNodeProgress> buildKnowledgeNodeProgressList(Long studentId, List<KnowledgeNode> nodes) {
        return buildKnowledgeNodeProgressList(studentId, nodes, List.of());
    }

    private List<StudentPracticeDTO.KnowledgeNodeProgress> buildKnowledgeNodeProgressList(
        Long studentId,
        List<KnowledgeNode> nodes,
        List<ExamAnswer> extraAnswers
    ) {
        if (nodes == null || nodes.isEmpty()) return List.of();
        Map<Long, List<EvaluatedCluster>> clustersByNodeId = loadClustersByNodeId(studentId, extraAnswers);
        return buildKnowledgeNodeProgressListFromClusters(studentId, nodes, clustersByNodeId);
    }

    private List<StudentPracticeDTO.KnowledgeNodeProgress> buildKnowledgeNodeProgressListFromClusters(
        Long studentId,
        List<KnowledgeNode> nodes,
        Map<Long, List<EvaluatedCluster>> clustersByNodeId
    ) {
        if (nodes == null || nodes.isEmpty()) return List.of();
        List<StudentPracticeDTO.KnowledgeNodeProgress> result = new ArrayList<>();
        for (KnowledgeNode kn : nodes) {
            StudentKnowledgeProgress progress = studentKnowledgeProgressRepository
                .findFirstByStudentIdAndKnowledgeNodeId(studentId, kn.getId())
                .orElse(null);
            List<EvaluatedCluster> nodeClusters = clustersByNodeId.get(kn.getId());
            MasteryComputation dynamicComp =
                nodeClusters != null && !nodeClusters.isEmpty() ? PracticeMasteryCalculator.computeTieredMastery(nodeClusters) : null;
            result.add(PracticeMasteryCalculator.toKnowledgeNodeProgressDto(kn, progress, dynamicComp));
        }
        return result;
    }

    private void propagateMasteryToParents(User student, Long childNodeId, Instant now, Set<Long> visited) {
        if (!visited.add(childNodeId)) return;
        List<KnowledgeEdge> parentEdges = knowledgeEdgeRepository.findAllByToNodeIdAndRelationType(childNodeId, "CONTAINS");
        for (KnowledgeEdge edge : parentEdges) {
            KnowledgeNode parentNode = edge.getFromNode();
            if (parentNode == null || parentNode.getId() == null) continue;
            List<KnowledgeEdge> childEdges = knowledgeEdgeRepository.findAllByFromNodeIdAndRelationType(parentNode.getId(), "CONTAINS");
            List<Long> childIds = childEdges
                .stream()
                .map(e -> e.getToNode() != null ? e.getToNode().getId() : null)
                .filter(Objects::nonNull)
                .toList();
            if (childIds.isEmpty()) continue;

            List<StudentKnowledgeProgress> childProgresses = studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(
                student.getId(),
                childIds
            );
            List<StudentKnowledgeProgress> scoredChildren = childProgresses
                .stream()
                .filter(p -> p.getMasteryScore() != null)
                .toList();
            if (scoredChildren.isEmpty()) continue;

            BigDecimal sumMastery = scoredChildren
                .stream()
                .map(StudentKnowledgeProgress::getMasteryScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal avgMastery = sumMastery.divide(BigDecimal.valueOf(scoredChildren.size()), 2, RoundingMode.HALF_UP);

            List<StudentKnowledgeProgress> bayesChildren = scoredChildren
                .stream()
                .filter(p -> p.getBayesianMasteryScore() != null)
                .toList();
            BigDecimal avgBayes = bayesChildren.isEmpty()
                ? null
                : bayesChildren
                      .stream()
                      .map(StudentKnowledgeProgress::getBayesianMasteryScore)
                      .reduce(BigDecimal.ZERO, BigDecimal::add)
                      .divide(BigDecimal.valueOf(bayesChildren.size()), 2, RoundingMode.HALF_UP);

            StudentKnowledgeProgress parentProgress = studentKnowledgeProgressRepository
                .findFirstByStudentIdAndKnowledgeNodeId(student.getId(), parentNode.getId())
                .orElse(null);
            if (parentProgress == null) {
                parentProgress = new StudentKnowledgeProgress();
                parentProgress.setStudent(student);
                parentProgress.setKnowledgeNode(parentNode);
            }
            parentProgress.setCalculationVersion(PracticeMasteryCalculator.CALCULATION_ROLLUP_VERSION);
            parentProgress.setMasteryScore(avgMastery);
            parentProgress.setBayesianMasteryScore(avgBayes);
            parentProgress.setEvidenceCount(
                scoredChildren
                    .stream()
                    .mapToInt(p -> p.getEvidenceCount() != null ? p.getEvidenceCount() : 0)
                    .sum()
            );
            parentProgress.setUpdatedAt(now);
            studentKnowledgeProgressRepository.save(parentProgress);

            propagateMasteryToParents(student, parentNode.getId(), now, visited);
        }
    }

    private StudentPracticeDTO.ResultView buildResultView(ExamAttempt attempt, Exam exam, List<ExamAnswer> extraAnswers) {
        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        List<ExamAnswer> attemptAnswers = PracticeMasteryCalculator.mergeAnswers(
            examAnswerRepository.findByAttemptId(attempt.getId()),
            extraAnswers
        );
        Map<Long, ExamAnswer> answers = attemptAnswers
            .stream()
            .collect(Collectors.toMap(a -> a.getQuestion().getId(), Function.identity(), (x, y) -> x));

        int correctCount = 0;
        List<StudentPracticeDTO.QuestionFeedback> feedbackList = new ArrayList<>();
        Map<Long, KnowledgeNode> uniqueExamNodes = new LinkedHashMap<>();
        Map<Long, List<EvaluatedCluster>> clustersByNodeId = loadClustersByNodeId(attempt.getStudent().getId(), attemptAnswers);

        for (ExamQuestion eq : examQuestions) {
            Long qId = eq.getQuestion().getId();
            Question q = eq.getQuestion();
            List<QuestionOption> options = questionOptionRepository.findByQuestionIdOrderByOrderIndexAsc(qId);
            ExamAnswer ans = answers.get(qId);
            Long selectedId = ans != null && ans.getOption() != null ? ans.getOption().getId() : null;
            QuestionOption correctOpt = options
                .stream()
                .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                .findFirst()
                .orElse(null);
            Long correctId = correctOpt != null ? correctOpt.getId() : null;
            boolean isCorrect = ans != null && Boolean.TRUE.equals(ans.getIsCorrect());
            if (isCorrect) correctCount++;

            List<KnowledgeNode> qNodes = resolveQuestionKnowledgeNodes(q, exam.getLesson());
            for (KnowledgeNode kn : qNodes) {
                if (kn != null && kn.getId() != null) {
                    uniqueExamNodes.putIfAbsent(kn.getId(), kn);
                }
            }
            List<StudentPracticeDTO.KnowledgeNodeProgress> nodeProgresses = buildKnowledgeNodeProgressListFromClusters(
                attempt.getStudent().getId(),
                qNodes,
                clustersByNodeId
            );
            StudentPracticeDTO.KnowledgeNodeProgress primary = nodeProgresses.isEmpty() ? null : nodeProgresses.get(0);
            Integer qDiff = PracticeMasteryCalculator.resolveEffectiveDifficulty(q);

            feedbackList.add(
                StudentPracticeDTO.QuestionFeedback.builder()
                    .questionId(qId)
                    .content(q.getContent())
                    .difficulty(qDiff)
                    .difficultyTier(PracticeMasteryCalculator.resolveDifficultyTier(qDiff).name())
                    .score(eq.getScore())
                    .options(toOptionViews(options))
                    .selectedOptionId(selectedId)
                    .correctOptionId(correctId)
                    .isCorrect(isCorrect)
                    .explanation(q.getExplanation())
                    .knowledgeNodeId(primary != null ? primary.getKnowledgeNodeId() : null)
                    .knowledgeNodeTitle(primary != null ? primary.getKnowledgeNodeTitle() : null)
                    .masteryScore(primary != null ? primary.getMasteryScore() : null)
                    .bayesianMasteryScore(primary != null ? primary.getBayesianMasteryScore() : null)
                    .deficitPercentage(primary != null ? primary.getDeficitPercentage() : null)
                    .knowledgeNodes(nodeProgresses)
                    .build()
            );
        }

        boolean passed =
            exam.getPassScore() == null || (attempt.getScore() != null && attempt.getScore().compareTo(exam.getPassScore()) >= 0);

        StudentPracticeDTO.LessonMastery lessonMastery = computeLessonMastery(
            exam,
            attempt.getStudent().getId(),
            examQuestions,
            attemptAnswers
        );
        List<StudentPracticeDTO.KnowledgeNodeProgress> knowledgeSummary = buildKnowledgeNodeProgressListFromClusters(
            attempt.getStudent().getId(),
            List.copyOf(uniqueExamNodes.values()),
            clustersByNodeId
        );

        return StudentPracticeDTO.ResultView.builder()
            .attemptId(attempt.getId())
            .examId(exam.getId())
            .title(exam.getTitle())
            .status(attempt.getStatus())
            .score(attempt.getScore())
            .passScore(exam.getPassScore())
            .passed(passed)
            .totalQuestions(examQuestions.size())
            .correctCount(correctCount)
            .submittedAt(attempt.getSubmittedAt())
            .lessonMastery(lessonMastery)
            .knowledgeSummary(knowledgeSummary)
            .feedback(feedbackList)
            .build();
    }
}
