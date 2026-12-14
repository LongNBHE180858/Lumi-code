package com.lumi.service.ai.exam;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.ClassMemberStatus;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.security.SecurityUtils;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/**
 * Phần dữ liệu của đề AI: giữ lượt, lưu nháp, sửa, xác nhận và duyệt. Mỗi phương thức là một
 * transaction ngắn; không gọi AI trong lớp này.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ClassAiExamDraftService {

    static final String BATCH_TYPE = "CLASS_EXAM";
    static final String QUESTION_TYPE = "EXAM_QUESTION";
    static final String TEACHER_EDIT = "TEACHER_EDIT";
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Duration STALE_AFTER = Duration.ofMinutes(10);
    private static final int MAX_EXCERPT = 1500;

    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ClassMaterialRepository materials;
    private final UserRepository users;
    private final ExamRepository exams;
    private final ExamQuestionRepository examQuestions;
    private final QuestionRepository questions;
    private final QuestionOptionRepository options;
    private final LearningDocumentRepository documents;
    private final AiGeneratedContentRepository contents;
    private final AiExamProperties properties;
    private final ObjectMapper mapper;

    @Value("${spring.ai.openai.chat.model:unknown}")
    private String modelName = "unknown";

    /** source là null khi nguồn là sách (đọc lại theo documentId/unitKeys của request). */
    public record RegenerateTicket(
        long version,
        int difficulty,
        ClassAiExamDTO.GenerateRequest request,
        Source uploadSource,
        List<String> otherContents
    ) {}

    /** missing rỗng khi đề đã đủ; uploadSource là null khi nguồn là sách. */
    public record CompleteTicket(
        Map<Integer, Integer> missing,
        ClassAiExamDTO.GenerateRequest request,
        Source uploadSource,
        List<String> contents
    ) {}

    // ==================== Giữ lượt và lưu nháp ====================

    @Transactional(readOnly = true)
    public int remainingToday(Long classId) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        return (int) Math.max(0, properties.getDailyLimit() - usedToday(instructor));
    }

    public Long reserve(Long classId, ClassAiExamDTO.GenerateRequest input) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        validate(classId, input);
        // Khóa tài khoản để hai yêu cầu đồng thời không cùng dùng lượt cuối.
        users.findForPurchaseAccess(instructor.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (usedToday(instructor) >= properties.getDailyLimit()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt tạo đề bằng AI hôm nay");
        }
        AiGeneratedContent batch = newContent(BATCH_TYPE, instructor, input);
        batch.setGenerationStatus("GENERATING");
        return contents.saveAndFlush(batch).getId();
    }

    /** rejections: số câu bị loại theo lý do, giữ lại để chẩn đoán lượt thất bại. */
    public void fail(Long batchId, Map<String, Integer> rejections) {
        contents
            .findById(batchId)
            .filter(batch -> "GENERATING".equals(batch.getGenerationStatus()))
            .ifPresent(batch -> {
                batch.setGenerationStatus("FAILED");
                batch.setContent(mapper.writeValueAsString(Map.of("rejections", rejections)));
                batch.setUpdatedAt(Instant.now());
                contents.save(batch);
            });
    }

    public Long saveDraft(
        Long classId,
        Long batchId,
        ClassAiExamDTO.GenerateRequest input,
        Source source,
        List<CheckedQuestion> generated
    ) {
        User instructor = currentUser();
        StudyClass studyClass = ownedClass(classId, instructor);
        AiGeneratedContent batch = contents
            .findById(batchId)
            .filter(item -> "GENERATING".equals(item.getGenerationStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Lượt tạo đề đã kết thúc"));
        validate(classId, input);
        LearningDocument document = source.documentId() == null ? null : documents.findById(source.documentId()).orElse(null);
        Instant now = Instant.now();

        batch.setGenerationStatus("COMPLETED");
        batch.setSourceVersion(cut(source.version(), 100));
        batch.setDocument(document);
        batch.setContent(mapper.writeValueAsString(new BatchRecord(0, document == null ? source.segments() : List.of())));
        batch.setUpdatedAt(now);
        contents.save(batch);

        Exam exam = exams.saveAndFlush(
            new Exam()
                .studyClass(studyClass)
                .classMaterial(material(classId, input.materialId()))
                .createdBy(instructor)
                .assignedStudent(assignedStudent(classId, input.assignedStudentId()))
                .title(input.title().trim())
                .durationMinutes(input.durationMinutes())
                .passScore(input.passScore())
                .maxAttempts(input.maxAttempt())
                .shuffleQuestions(input.shuffleQuestions())
                .opensAt(input.openAt())
                .closesAt(input.closesAt())
                .status(RecordStatus.DRAFT)
                .isDeleted(false)
                .resultReleaseMode(input.resultReleaseMode())
                .answerReleaseMode(input.answerReleaseMode())
                .version(1L)
                .createdAt(now)
                .assessmentType(input.assessmentType())
                .assessmentConfig(mapper.writeValueAsString(Map.of("aiContentId", batchId)))
                .securityConfig("{}")
        );

        int order = 0;
        for (CheckedQuestion item : generated) addQuestion(exam, batch, instructor, item, document, order++);
        return exam.getId();
    }

    private void addQuestion(
        Exam exam,
        AiGeneratedContent batch,
        User instructor,
        CheckedQuestion item,
        LearningDocument document,
        int order
    ) {
        Instant now = Instant.now();
        AiGeneratedContent content = newContent(QUESTION_TYPE, instructor, Map.of("batchId", batch.getId()));
        content.setGenerationStatus("COMPLETED");
        content.setSourceVersion(batch.getSourceVersion());
        content.setDocument(document);
        content = contents.saveAndFlush(content);
        writeRecord(content, record(item, content.getId(), List.of()));

        GeneratedQuestion value = item.question();
        Question question = questions.saveAndFlush(
            new Question()
                .content(value.content().trim())
                .type("SINGLE_CHOICE")
                .difficulty(value.difficulty())
                .explanation(value.explanation().trim())
                .isDeleted(false)
                .sourceType("AI")
                .visibility("PRIVATE")
                .version(1L)
                .createdAt(now)
                .updatedAt(now)
                .createdBy(instructor)
                .aiContent(content)
                .subject(document == null ? null : document.getSubject())
                .grade(document == null ? null : document.getGrade())
        );
        for (int index = 0; index < value.options().size(); index++) {
            options.save(
                new QuestionOption()
                    .question(question)
                    .orderIndex(index)
                    .content(value.options().get(index).trim())
                    .isCorrect(index == value.correctIndex())
            );
        }
        examQuestions.save(new ExamQuestion().exam(exam).question(question).orderIndex(order).score(BigDecimal.ONE));
    }

    // ==================== Bù câu còn thiếu ====================

    public CompleteTicket beginComplete(Long classId, Long examId) {
        Exam exam = lockDraft(classId, examId, currentUser());
        Map<Integer, Integer> missing = missing(exam);
        if (missing.isEmpty()) return new CompleteTicket(missing, null, null, List.of());
        spendOperation(exam);
        return new CompleteTicket(missing, request(exam), uploadSource(exam), questionContents(examId));
    }

    /** Tính lại phần thiếu dưới khóa, nên hai yêu cầu cùng lúc không làm thừa câu. */
    public void finishComplete(Long classId, Long examId, Source source, List<CheckedQuestion> added) {
        User instructor = currentUser();
        Exam exam = lockDraft(classId, examId, instructor);
        AiGeneratedContent batch = batch(exam);
        LearningDocument document = source.documentId() == null ? null : documents.findById(source.documentId()).orElse(null);
        Map<Integer, Integer> missing = missing(exam);
        Set<String> keys = questionContents(examId)
            .stream()
            .map(ExamQuestionValidator::duplicateKey)
            .collect(Collectors.toCollection(HashSet::new));
        int order = examQuestions
            .findByExamIdOrderByOrderIndexAsc(examId)
            .stream()
            .mapToInt(ExamQuestion::getOrderIndex)
            .max()
            .orElse(-1);
        for (CheckedQuestion item : added) {
            Integer level = item.question().difficulty();
            if (!missing.containsKey(level) || !keys.add(ExamQuestionValidator.duplicateKey(item.question().content()))) continue;
            addQuestion(exam, batch, instructor, item, document, ++order);
            missing.computeIfPresent(level, (key, count) -> count > 1 ? count - 1 : null);
        }
        List<ExamQuestion> links = new ArrayList<>(examQuestions.findByExamIdOrderByOrderIndexAsc(examId));
        links.sort(Comparator.comparing((ExamQuestion link) -> link.getQuestion().getDifficulty()).thenComparing(ExamQuestion::getOrderIndex));
        for (int index = 0; index < links.size(); index++) {
            if (links.get(index).getOrderIndex() != index) examQuestions.save(links.get(index).orderIndex(index));
        }
        exam.setVersion(exam.getVersion() + 1);
        exams.save(exam);
    }

    // ==================== Xem và duyệt ====================

    @Transactional(readOnly = true)
    public ClassAiExamDTO.Review review(Long classId, Long examId) {
        ownedClass(classId, currentUser());
        Exam exam = exams
            .findById(examId)
            .filter(item -> isDraftOf(item, classId))
            .orElseThrow(this::draftNotFound);
        return view(exam);
    }

    public void confirm(Long classId, Long examId, Long questionId) {
        User instructor = currentUser();
        lockDraft(classId, examId, instructor);
        Question question = draftQuestion(examId, questionId);
        AiGeneratedContent content = question.getAiContent();
        if (!ExamAiModels.PASSED.equals(readRecord(content).checkStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Câu hỏi chưa đạt kiểm tra nên chưa thể xác nhận");
        }
        content.setReviewStatus("APPROVED");
        content.setReviewedBy(instructor);
        content.setReviewedAt(Instant.now());
        content.setUpdatedAt(Instant.now());
        contents.save(content);
    }

    public ClassExamDTO.Summary approve(Long classId, Long examId, ClassAiExamDTO.ApproveRequest input) {
        User instructor = currentUser();
        Exam exam = lockDraft(classId, examId, instructor);
        if (input != null && input.openAt() != null) exam.setOpensAt(input.openAt());
        if (input != null && input.closesAt() != null) exam.setClosesAt(input.closesAt());
        requireSchedule(exam.getOpensAt(), exam.getClosesAt());
        assignedStudent(classId, exam.getAssignedStudent() == null ? null : exam.getAssignedStudent().getId());
        String blocker = approvalBlocker(exam);
        if (blocker != null) throw new ResponseStatusException(HttpStatus.CONFLICT, blocker);

        Instant now = Instant.now();
        AiGeneratedContent batch = batch(exam);
        batch.setReviewStatus("APPROVED");
        batch.setReviewedBy(instructor);
        batch.setReviewedAt(now);
        closeBatch(batch, now);
        exam.setStatus(RecordStatus.ACTIVE);
        exam.setVersion(exam.getVersion() + 1);
        return summary(exams.save(exam));
    }

    public void delete(Long classId, Long examId) {
        Exam exam = lockDraft(classId, examId, currentUser());
        Instant now = Instant.now();
        for (ExamQuestion item : examQuestions.findByExamIdOrderByOrderIndexAsc(examId)) {
            Question question = item.getQuestion();
            question.setIsDeleted(true);
            question.setUpdatedAt(now);
            questions.save(question);
        }
        AiGeneratedContent batch = batch(exam);
        batch.setReviewStatus("REJECTED");
        closeBatch(batch, now);
        exam.setIsDeleted(true);
        exam.setVersion(exam.getVersion() + 1);
        exams.save(exam);
    }

    // ==================== Sửa và sinh lại câu ====================

    /** Giáo viên sửa thì kiểm lại bằng code, không gọi AI; mất xác nhận cũ và phải xác nhận lại. */
    public void edit(Long classId, Long examId, Long questionId, ClassAiExamDTO.EditQuestion input) {
        lockDraft(classId, examId, currentUser());
        String error = ExamQuestionValidator.editError(input.content(), input.options(), input.correctIndex(), input.explanation());
        if (error != null) throw bad(error);
        Question question = draftQuestion(examId, questionId);
        writeQuestion(question, input.content(), input.options(), input.correctIndex(), input.explanation());
        AiGeneratedContent content = question.getAiContent();
        QuestionRecord previous = readRecord(content);
        writeRecord(
            content,
            new QuestionRecord(
                previous.source(),
                ExamAiModels.PASSED,
                "Giáo viên đã sửa",
                appendLog(previous.checks(), content.getId(), TEACHER_EDIT, ExamAiModels.PASSED)
            )
        );
    }

    public RegenerateTicket beginRegenerate(Long classId, Long examId, Long questionId) {
        Exam exam = lockDraft(classId, examId, currentUser());
        Question question = draftQuestion(examId, questionId);
        spendOperation(exam);
        // Gồm cả nội dung hiện tại để AI không sinh lại đúng câu cũ.
        List<String> existing = questionContents(examId);
        return new RegenerateTicket(question.getVersion(), question.getDifficulty(), request(exam), uploadSource(exam), existing);
    }

    public void finishRegenerate(Long classId, Long examId, Long questionId, long version, CheckedQuestion replacement) {
        lockDraft(classId, examId, currentUser());
        Question question = draftQuestion(examId, questionId);
        requireVersion(question, version);
        GeneratedQuestion value = replacement.question();
        writeQuestion(question, value.content(), value.options(), value.correctIndex(), value.explanation());
        AiGeneratedContent content = question.getAiContent();
        writeRecord(content, record(replacement, content.getId(), readRecord(content).checks()));
    }

    // ==================== Nội bộ ====================

    private void validate(Long classId, ClassAiExamDTO.GenerateRequest input) {
        Set<Integer> levels = new HashSet<>();
        int sum = 0;
        for (ClassAiExamDTO.BlueprintRow row : input.blueprint()) {
            if (!levels.add(row.difficulty())) throw bad("Mỗi độ khó chỉ khai báo một lần");
            sum += row.count();
        }
        if (sum != input.totalQuestions()) throw bad("Tổng số câu không khớp số câu theo độ khó");
        if (sum > properties.getMaxQuestions()) throw bad("Đề không được vượt quá " + properties.getMaxQuestions() + " câu");
        if ("PRACTICE".equals(input.assessmentType()) && input.maxAttempt() != null) throw bad("Bài luyện tập không giới hạn lượt làm");
        requireSchedule(input.openAt(), input.closesAt());
        material(classId, input.materialId());
        assignedStudent(classId, input.assignedStudentId());
    }

    private void requireSchedule(Instant openAt, Instant closesAt) {
        if (openAt == null || closesAt == null || !openAt.isBefore(closesAt)) throw bad("Giờ đóng đề phải sau giờ mở đề");
        if (!closesAt.isAfter(Instant.now())) throw bad("Giờ đóng đề phải ở tương lai");
    }

    private ClassMaterial material(Long classId, Long materialId) {
        if (materialId == null) return null;
        return materials
            .findById(materialId)
            .filter(item -> Objects.equals(item.getStudyClass().getId(), classId))
            .orElseThrow(() -> bad("Bài học không thuộc lớp này"));
    }

    private User assignedStudent(Long classId, Long studentId) {
        if (studentId == null) return null;
        boolean active = members
            .findByStudyClassIdAndStudentId(classId, studentId)
            .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
            .isPresent();
        if (!active) throw bad("Học sinh chưa tham gia lớp");
        return users.findById(studentId).orElseThrow(() -> bad("Không tìm thấy học sinh"));
    }

    private long usedToday(User instructor) {
        Instant dayStart = LocalDate.now(VIETNAM).atStartOfDay(VIETNAM).toInstant();
        return contents.countUsedGenerations(instructor.getId(), BATCH_TYPE, dayStart, Instant.now().minus(STALE_AFTER));
    }

    private User currentUser() {
        return users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .filter(User::isActivated)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private StudyClass ownedClass(Long classId, User instructor) {
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        if (Boolean.TRUE.equals(studyClass.getIsDeleted()) || !Objects.equals(studyClass.getInstructor().getId(), instructor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không quản lý lớp này");
        }
        return studyClass;
    }

    private boolean isDraftOf(Exam exam, Long classId) {
        return (
            !Boolean.TRUE.equals(exam.getIsDeleted()) &&
            exam.getStatus() == RecordStatus.DRAFT &&
            exam.getStudyClass() != null &&
            Objects.equals(exam.getStudyClass().getId(), classId)
        );
    }

    private Exam lockDraft(Long classId, Long examId, User instructor) {
        ownedClass(classId, instructor);
        return exams
            .findByIdForUpdate(examId)
            .filter(item -> isDraftOf(item, classId))
            .orElseThrow(this::draftNotFound);
    }

    private Question draftQuestion(Long examId, Long questionId) {
        return examQuestions
            .findByExamIdOrderByOrderIndexAsc(examId)
            .stream()
            .map(ExamQuestion::getQuestion)
            .filter(item -> Objects.equals(item.getId(), questionId) && item.getAiContent() != null)
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi trong đề"));
    }

    private void requireVersion(Question question, long version) {
        if (question.getVersion() != version) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Câu hỏi đã được thay đổi, vui lòng tải lại");
        }
    }

    private void spendOperation(Exam exam) {
        AiGeneratedContent batch = batch(exam);
        BatchRecord current = readBatch(batch);
        if (current.usedOperations() >= properties.getMaxQuestionOperations()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Đề này đã hết lượt sinh lại và tạo tiếp bằng AI");
        }
        batch.setContent(mapper.writeValueAsString(new BatchRecord(current.usedOperations() + 1, current.uploadSegments())));
        batch.setUpdatedAt(Instant.now());
        contents.save(batch);
    }

    /** Nội dung file tải lên chỉ cần khi đề còn nháp. */
    private void closeBatch(AiGeneratedContent batch, Instant now) {
        batch.setContent(mapper.writeValueAsString(new BatchRecord(readBatch(batch).usedOperations(), List.of())));
        batch.setUpdatedAt(now);
        contents.save(batch);
    }

    private void writeQuestion(Question question, String content, List<String> values, int correctIndex, String explanation) {
        question.setContent(content.trim());
        question.setExplanation(explanation.trim());
        question.setVersion(question.getVersion() + 1);
        question.setUpdatedAt(Instant.now());
        questions.save(question);
        List<QuestionOption> current = options.findByQuestionIdOrderByOrderIndexAsc(question.getId());
        for (int index = 0; index < values.size(); index++) {
            QuestionOption option = current.get(index);
            option.setContent(values.get(index).trim());
            option.setIsCorrect(index == correctIndex);
            options.save(option);
        }
    }

    private String approvalBlocker(Exam exam) {
        Map<Integer, Integer> expected = blueprint(exam)
            .stream()
            .collect(Collectors.toMap(ClassAiExamDTO.BlueprintRow::difficulty, ClassAiExamDTO.BlueprintRow::count));
        Map<Integer, Integer> actual = new HashMap<>();
        for (ClassAiExamDTO.ReviewQuestion item : reviewQuestions(exam)) {
            actual.merge(item.difficulty(), 1, Integer::sum);
            if (ExamQuestionValidator.structureError(item.options(), item.correctIndex()) != null) return "Đề có câu sai cấu trúc";
            if (!ExamAiModels.PASSED.equals(item.checkStatus())) return "Đề còn câu chưa đạt kiểm tra";
            if (!item.confirmed()) return "Đề còn câu chưa được giáo viên xác nhận";
        }
        return expected.equals(actual) ? null : "Số câu không khớp ma trận đề";
    }

    private List<ClassAiExamDTO.BlueprintRow> blueprint(Exam exam) {
        return request(exam).blueprint();
    }

    private ClassAiExamDTO.GenerateRequest request(Exam exam) {
        return mapper.readValue(batch(exam).getGenerationConfig(), ClassAiExamDTO.GenerateRequest.class);
    }

    private Source uploadSource(Exam exam) {
        if (!"UPLOAD".equals(request(exam).sourceType())) return null;
        AiGeneratedContent batch = batch(exam);
        return new Source(null, exam.getTitle(), batch.getSourceVersion(), List.of(), readBatch(batch).uploadSegments());
    }

    private List<String> questionContents(Long examId) {
        return examQuestions
            .findByExamIdOrderByOrderIndexAsc(examId)
            .stream()
            .map(item -> item.getQuestion().getContent())
            .toList();
    }

    private Map<Integer, Integer> missing(Exam exam) {
        Map<Integer, Integer> missing = new TreeMap<>();
        blueprint(exam).forEach(row -> missing.put(row.difficulty(), row.count()));
        for (ExamQuestion item : examQuestions.findByExamIdOrderByOrderIndexAsc(exam.getId())) {
            missing.computeIfPresent(item.getQuestion().getDifficulty(), (level, count) -> count > 1 ? count - 1 : null);
        }
        return missing;
    }

    private List<ClassAiExamDTO.ReviewQuestion> reviewQuestions(Exam exam) {
        return examQuestions
            .findByExamIdOrderByOrderIndexAsc(exam.getId())
            .stream()
            .map(item -> {
                Question question = item.getQuestion();
                QuestionRecord data = readRecord(question.getAiContent());
                List<QuestionOption> choices = options.findByQuestionIdOrderByOrderIndexAsc(question.getId());
                int correct = -1;
                for (int index = 0; index < choices.size(); index++) {
                    if (Boolean.TRUE.equals(choices.get(index).getIsCorrect())) correct = index;
                }
                return new ClassAiExamDTO.ReviewQuestion(
                    question.getId(),
                    question.getContent(),
                    choices.stream().map(QuestionOption::getContent).toList(),
                    correct,
                    question.getExplanation(),
                    question.getDifficulty(),
                    data.source().label(),
                    data.source().quote() != null ? data.source().quote() : excerpt(data.source().text()),
                    data.source().kind() == null ? "REFERENCE" : data.source().kind().name(),
                    data.checkStatus(),
                    data.checkMessage(),
                    !data.checks().isEmpty() && TEACHER_EDIT.equals(data.checks().getLast().checkType()),
                    "APPROVED".equals(question.getAiContent().getReviewStatus())
                );
            })
            .toList();
    }

    private ClassAiExamDTO.Review view(Exam exam) {
        int remaining = Math.max(0, properties.getMaxQuestionOperations() - readBatch(batch(exam)).usedOperations());
        List<ClassAiExamDTO.BlueprintRow> blueprint = blueprint(exam);
        return new ClassAiExamDTO.Review(
            summary(exam),
            blueprint,
            reviewQuestions(exam),
            remaining,
            approvalBlocker(exam) == null,
            blueprint.stream().mapToInt(ClassAiExamDTO.BlueprintRow::count).sum(),
            missing(exam)
                .entrySet()
                .stream()
                .map(row -> new ClassAiExamDTO.BlueprintRow(row.getKey(), row.getValue()))
                .toList()
        );
    }

    private String excerpt(String text) {
        return text == null || text.length() <= MAX_EXCERPT ? text : text.substring(0, MAX_EXCERPT).strip() + "…";
    }

    private ClassExamDTO.Summary summary(Exam exam) {
        return new ClassExamDTO.Summary(
            exam.getId(),
            exam.getClassMaterial() == null ? null : exam.getClassMaterial().getId(),
            exam.getTitle(),
            exam.getDurationMinutes(),
            exam.getPassScore(),
            exam.getStatus().name(),
            (int) examQuestions.countByExamId(exam.getId()),
            exam.getAssignedStudent() == null ? null : exam.getAssignedStudent().getId(),
            exam.getAssessmentType(),
            exam.getMaxAttempts(),
            exam.getResultReleaseMode(),
            exam.getAnswerReleaseMode(),
            exam.getOpensAt(),
            exam.getClosesAt(),
            exam.getShuffleQuestions()
        );
    }

    private AiGeneratedContent batch(Exam exam) {
        var id = mapper.readTree(exam.getAssessmentConfig()).path("aiContentId");
        return Optional.of(id)
            .filter(node -> node.isIntegralNumber())
            .flatMap(node -> contents.findById(node.asLong()))
            .orElseThrow(this::draftNotFound);
    }

    private AiGeneratedContent newContent(String type, User instructor, Object config) {
        Instant now = Instant.now();
        AiGeneratedContent content = new AiGeneratedContent();
        content.setContentType(type);
        content.setGenerationConfig(mapper.writeValueAsString(config));
        content.setModelName(cut(modelName, 100));
        content.setPromptVersion(ExamQuestionGenerator.PROMPT_VERSION);
        content.setContent("{}");
        content.setVisibility("PRIVATE");
        content.setVersion(1L);
        content.setReviewStatus("PENDING");
        content.setCreatedAt(now);
        content.setUpdatedAt(now);
        content.setCreatedBy(instructor);
        return content;
    }

    private QuestionRecord record(CheckedQuestion item, Long contentId, List<CheckLog> previous) {
        Segment segment = item.segment();
        return new QuestionRecord(
            new SourceRef(
                segment.number(),
                segment.label(),
                segment.page(),
                segment.chunkId(),
                null,
                segment.text(),
                segment.kind() == null ? SourceKind.REFERENCE : segment.kind()
            ),
            status(item.check()),
            item.check().message(),
            appendLog(previous, contentId, ExamAnswerVerifier.CHECK_TYPE, status(item.check()))
        );
    }

    /** Mọi thay đổi nội dung hoặc kết quả kiểm đều làm mất xác nhận cũ của giáo viên. */
    private void writeRecord(AiGeneratedContent content, QuestionRecord value) {
        content.setContent(mapper.writeValueAsString(value));
        content.setReviewStatus("PENDING");
        content.setReviewedBy(null);
        content.setReviewedAt(null);
        content.setUpdatedAt(Instant.now());
        contents.save(content);
    }

    private List<CheckLog> appendLog(List<CheckLog> previous, Long contentId, String checkType, String result) {
        List<CheckLog> logs = new ArrayList<>(previous);
        logs.add(new CheckLog(UUID.randomUUID().toString(), contentId, checkType, result, Instant.now()));
        return logs;
    }

    private String status(CheckResult result) {
        return result.passed() ? ExamAiModels.PASSED : ExamAiModels.FAILED;
    }

    private QuestionRecord readRecord(AiGeneratedContent content) {
        return mapper.readValue(content.getContent(), QuestionRecord.class);
    }

    private BatchRecord readBatch(AiGeneratedContent batch) {
        return mapper.readValue(batch.getContent(), BatchRecord.class);
    }

    private String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException draftNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đề nháp");
    }
}
