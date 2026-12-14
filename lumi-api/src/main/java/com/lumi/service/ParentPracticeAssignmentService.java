package com.lumi.service;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.ClassMemberStatus;
import com.lumi.domain.enumeration.NotificationCategory;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Luồng Phụ huynh xem chủ đề khả dụng từ kho Luyện tập của lớp và giao bài luyện tập cho con.
 */
@Service
@Transactional
public class ParentPracticeAssignmentService {

    private static final Logger LOG = LoggerFactory.getLogger(ParentPracticeAssignmentService.class);
    public static final String SCOPE_PRACTICE = "PRACTICE";
    private static final int MAX_QUESTIONS_PER_ASSIGNMENT = 30;

    public record PracticeBankOption(Long id, String name, int questionCount) {}

    public record TopicAvailability(String key, String name, int availableCount) {}

    public record KnowledgeStat(String key, Long knowledgeNodeId, String name, int correctCount, int wrongCount, int totalCount) {}

    public record SuggestedQuestion(
        Long questionId,
        String content,
        Integer difficulty,
        String topic,
        Long knowledgeNodeId,
        String knowledgeNodeName,
        List<String> options,
        boolean recommended,
        int childWrongCount
    ) {}

    public record PracticeSuggestionsView(
        List<PracticeBankOption> banks,
        List<TopicAvailability> topics,
        List<KnowledgeStat> knowledgeStats,
        List<SuggestedQuestion> questions
    ) {}

    public record TopicSelection(@NotBlank String topicKey, @Min(1) @Max(30) int count) {}

    public record CreatePracticeAssignmentRequest(
        @NotBlank @Size(max = 255) String title,
        @Size(max = 30) List<@NotNull Long> questionIds,
        @Size(max = 30) List<@Valid TopicSelection> topicSelections,
        Long bankId,
        @Min(1) @Max(180) Integer durationMinutes,
        Instant dueAt
    ) {}

    public record ParentPracticeAssignmentView(
        Long assignmentId,
        Long examId,
        String title,
        int questionCount,
        int durationMinutes,
        Instant dueAt,
        Instant createdAt,
        String status, // NOT_STARTED, IN_PROGRESS, COMPLETED
        BigDecimal score,
        Long latestAttemptId,
        Instant submittedAt
    ) {}

    private record PoolEntry(Question question, String topicKey, String topicName, Long knowledgeNodeId, String dedupeKey) {}

    private final UserRepository users;
    private final ParentStudentLinkRepository parentLinks;
    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ExamRepository exams;
    private final ExamQuestionRepository examQuestions;
    private final ExamAttemptRepository attempts;
    private final ExamAnswerRepository answers;
    private final QuestionBankRepository questionBanks;
    private final QuestionRepository questions;
    private final QuestionOptionRepository options;
    private final QuestionKnowledgeLinkRepository knowledgeLinks;
    private final AssignmentRepository assignments;
    private final AssignmentStudentRepository recipients;
    private final NotificationService notificationService;

    public ParentPracticeAssignmentService(
        UserRepository users,
        ParentStudentLinkRepository parentLinks,
        StudyClassRepository classes,
        ClassMemberRepository members,
        ExamRepository exams,
        ExamQuestionRepository examQuestions,
        ExamAttemptRepository attempts,
        ExamAnswerRepository answers,
        QuestionBankRepository questionBanks,
        QuestionRepository questions,
        QuestionOptionRepository options,
        QuestionKnowledgeLinkRepository knowledgeLinks,
        AssignmentRepository assignments,
        AssignmentStudentRepository recipients,
        NotificationService notificationService
    ) {
        this.users = users;
        this.parentLinks = parentLinks;
        this.classes = classes;
        this.members = members;
        this.exams = exams;
        this.examQuestions = examQuestions;
        this.attempts = attempts;
        this.answers = answers;
        this.questionBanks = questionBanks;
        this.questions = questions;
        this.options = options;
        this.knowledgeLinks = knowledgeLinks;
        this.assignments = assignments;
        this.recipients = recipients;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public PracticeSuggestionsView suggestions(Long studentId, Long classId, Long bankId) {
        User parent = currentParent();
        User student = requireLinkedChild(parent, studentId);
        StudyClass studyClass = requireActiveChildClass(student, classId);

        List<QuestionBank> practiceBanks = loadOpenPracticeBanks(studyClass);
        List<PracticeBankOption> bankOptions = practiceBanks
            .stream()
            .map(b -> new PracticeBankOption(b.getId(), b.getName(), countSupportedQuestionsInBank(b)))
            .toList();

        List<PoolEntry> uniquePool = loadDeduplicatedPracticePool(practiceBanks, bankId);

        // Gom theo chủ đề (đã khử trùng)
        Map<String, List<PoolEntry>> byTopic = new LinkedHashMap<>();
        for (PoolEntry entry : uniquePool) {
            byTopic.computeIfAbsent(entry.topicKey(), k -> new ArrayList<>()).add(entry);
        }

        List<TopicAvailability> topics = byTopic
            .entrySet()
            .stream()
            .map(e -> new TopicAvailability(e.getKey(), e.getValue().get(0).topicName(), e.getValue().size()))
            .sorted(Comparator.comparing(TopicAvailability::name, String.CASE_INSENSITIVE_ORDER))
            .toList();

        List<SuggestedQuestion> suggestedQuestions = uniquePool
            .stream()
            .map(entry -> {
                Question q = entry.question();
                List<String> optionTexts = options
                    .findByQuestionIdOrderByOrderIndexAsc(q.getId())
                    .stream()
                    .map(QuestionOption::getContent)
                    .toList();
                return new SuggestedQuestion(
                    q.getId(),
                    q.getContent(),
                    q.getDifficulty(),
                    entry.topicName(),
                    entry.knowledgeNodeId(),
                    entry.topicName(),
                    optionTexts,
                    false,
                    0
                );
            })
            .toList();

        return new PracticeSuggestionsView(bankOptions, topics, List.of(), suggestedQuestions);
    }

    public ParentPracticeAssignmentView createPracticeAssignment(Long studentId, Long classId, CreatePracticeAssignmentRequest input) {
        User parent = currentParent();
        User student = requireLinkedChild(parent, studentId);
        StudyClass studyClass = requireActiveChildClass(student, classId);
        if (studyClass.getStatus() != RecordStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lớp học không còn ở trạng thái hoạt động");
        }

        int durationMinutes = input.durationMinutes() == null ? 30 : input.durationMinutes();
        Instant now = Instant.now();
        if (input.dueAt() != null && !input.dueAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hạn nộp phải ở thời điểm trong tương lai");
        }

        // Chỉ lấy nguồn từ các kho Luyện tập (usage_scope = PRACTICE) đang mở của đúng lớp
        List<QuestionBank> practiceBanks = loadOpenPracticeBanks(studyClass);
        List<PoolEntry> uniquePool = loadDeduplicatedPracticePool(practiceBanks, input.bankId());

        List<Question> selectedQuestions;
        if (input.topicSelections() != null && !input.topicSelections().isEmpty()) {
            selectedQuestions = pickByTopicSelections(uniquePool, input.topicSelections());
        } else if (input.questionIds() != null && !input.questionIds().isEmpty()) {
            selectedQuestions = pickByQuestionIds(uniquePool, input.questionIds());
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hãy chọn ít nhất 1 chủ đề hoặc 1 câu hỏi để giao cho con");
        }

        if (selectedQuestions.isEmpty() || selectedQuestions.size() > MAX_QUESTIONS_PER_ASSIGNMENT) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Mỗi bài luyện tập cần từ 1 đến " + MAX_QUESTIONS_PER_ASSIGNMENT + " câu hỏi"
            );
        }

        String title = input.title().trim();
        Exam exam = exams.saveAndFlush(
            new Exam()
                .studyClass(studyClass)
                .createdBy(parent)
                .assignedStudent(student)
                .title(title)
                .durationMinutes(durationMinutes)
                .passScore(new BigDecimal("50"))
                .maxAttempts(1)
                .shuffleQuestions(false)
                .opensAt(now)
                .closesAt(input.dueAt())
                .status(RecordStatus.ACTIVE)
                .isDeleted(false)
                .resultReleaseMode("IMMEDIATE")
                .answerReleaseMode("AFTER_SUBMIT")
                .accessCodeEncrypted(null)
                .version(1L)
                .createdAt(now)
                .assessmentType("PRACTICE")
                .assessmentConfig("{}")
                .securityConfig("{}")
        );

        for (int i = 0; i < selectedQuestions.size(); i++) {
            examQuestions.save(new ExamQuestion().exam(exam).question(selectedQuestions.get(i)).orderIndex(i).score(BigDecimal.ONE));
        }
        examQuestions.flush();

        Assignment assignment = assignments.saveAndFlush(
            new Assignment()
                .studyClass(studyClass)
                .assignedBy(parent)
                .exam(exam)
                .title(title)
                .instructions("Bài luyện tập do phụ huynh giao (" + selectedQuestions.size() + " câu · " + durationMinutes + " phút).")
                .dueAt(input.dueAt())
                .maxScore(new BigDecimal("100"))
                .allowLate(false)
                .isDeleted(false)
                .status("PUBLISHED")
                .createdAt(now)
                .updatedAt(now)
        );

        recipients.saveAndFlush(new AssignmentStudent().assignment(assignment).student(student));

        try {
            notificationService.createAndSendNotification(
                student,
                "Phụ huynh đã giao bài luyện tập mới",
                "Phụ huynh vừa giao bài \"" + title + "\" trong lớp " + studyClass.getName() + ".",
                NotificationCategory.CLASSROOM,
                "PARENT_PRACTICE_ASSIGNED",
                "/student/classes/" + classId,
                "ASSIGNMENT",
                assignment.getId()
            );
        } catch (Exception ex) {
            LOG.warn("Không gửi được thông báo bài luyện tập phụ huynh giao tới học sinh {}: {}", studentId, ex.getMessage());
        }

        return new ParentPracticeAssignmentView(
            assignment.getId(),
            exam.getId(),
            assignment.getTitle(),
            selectedQuestions.size(),
            durationMinutes,
            assignment.getDueAt(),
            assignment.getCreatedAt(),
            "NOT_STARTED",
            null,
            null,
            null
        );
    }

    @Transactional(readOnly = true)
    public List<ParentPracticeAssignmentView> listPracticeAssignments(Long studentId, Long classId) {
        User parent = currentParent();
        User student = requireLinkedChild(parent, studentId);
        requireActiveChildClass(student, classId);

        List<Assignment> parentAssignments = assignments
            .findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(classId)
            .stream()
            .filter(
                a ->
                    a.getExam() != null &&
                    a.getAssignedBy() != null &&
                    Objects.equals(a.getAssignedBy().getId(), parent.getId()) &&
                    recipients.existsByAssignmentIdAndStudentId(a.getId(), student.getId())
            )
            .toList();

        return parentAssignments
            .stream()
            .map(a -> {
                Exam exam = a.getExam();
                List<ExamAttempt> childAttempts = attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(exam.getId(), student.getId());
                ExamAttempt latest = childAttempts.isEmpty() ? null : childAttempts.get(0);
                String status = "NOT_STARTED";
                BigDecimal score = null;
                Long attemptId = null;
                Instant submittedAt = null;
                if (latest != null) {
                    attemptId = latest.getId();
                    if ("SUBMITTED".equals(latest.getStatus()) || "AUTO_SUBMITTED".equals(latest.getStatus())) {
                        status = "COMPLETED";
                        score = latest.getScore();
                        submittedAt = latest.getSubmittedAt();
                    } else if ("IN_PROGRESS".equals(latest.getStatus())) {
                        status = "IN_PROGRESS";
                    }
                }
                return new ParentPracticeAssignmentView(
                    a.getId(),
                    exam.getId(),
                    a.getTitle(),
                    (int) examQuestions.countByExamId(exam.getId()),
                    exam.getDurationMinutes(),
                    a.getDueAt(),
                    a.getCreatedAt(),
                    status,
                    score,
                    attemptId,
                    submittedAt
                );
            })
            .toList();
    }

    private List<Question> pickByTopicSelections(List<PoolEntry> uniquePool, List<TopicSelection> selections) {
        Map<String, Integer> requestedByTopic = new LinkedHashMap<>();
        int totalRequested = 0;
        for (TopicSelection sel : selections) {
            String key = sel.topicKey().trim();
            if (requestedByTopic.containsKey(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không được chọn trùng cùng một chủ đề trong 2 dòng");
            }
            requestedByTopic.put(key, sel.count());
            totalRequested += sel.count();
        }
        if (totalRequested > MAX_QUESTIONS_PER_ASSIGNMENT) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Tổng số câu mỗi bài luyện tập tối đa " + MAX_QUESTIONS_PER_ASSIGNMENT + " câu"
            );
        }

        Map<String, List<PoolEntry>> poolByTopic = uniquePool
            .stream()
            .collect(Collectors.groupingBy(PoolEntry::topicKey, LinkedHashMap::new, Collectors.toList()));

        List<Question> picked = new ArrayList<>();
        Set<String> usedDedupeKeys = new HashSet<>();
        for (Map.Entry<String, Integer> entry : requestedByTopic.entrySet()) {
            String topicKey = entry.getKey();
            int needed = entry.getValue();
            List<PoolEntry> available = poolByTopic
                .getOrDefault(topicKey, List.of())
                .stream()
                .filter(p -> !usedDedupeKeys.contains(p.dedupeKey()))
                .toList();
            if (available.size() < needed) {
                String label = available.isEmpty() ? topicKey : available.get(0).topicName();
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Chủ đề \"" + label + "\" hiện chỉ còn " + available.size() + " câu khả dụng. Vui lòng điều chỉnh số câu."
                );
            }
            List<PoolEntry> shuffled = new ArrayList<>(available);
            Collections.shuffle(shuffled);
            for (int i = 0; i < needed; i++) {
                PoolEntry chosen = shuffled.get(i);
                picked.add(chosen.question());
                usedDedupeKeys.add(chosen.dedupeKey());
            }
        }
        return picked;
    }

    private List<Question> pickByQuestionIds(List<PoolEntry> uniquePool, List<Long> questionIds) {
        if (new HashSet<>(questionIds).size() != questionIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách câu hỏi không được trùng lặp");
        }
        Map<Long, Question> allowedById = uniquePool
            .stream()
            .collect(Collectors.toMap(p -> p.question().getId(), PoolEntry::question, (left, right) -> left));
        List<Question> selected = new ArrayList<>();
        for (Long qId : questionIds) {
            Question question = allowedById.get(qId);
            if (question == null) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Câu hỏi #" + qId + " không thuộc kho luyện tập đang mở của lớp này"
                );
            }
            selected.add(question);
        }
        return selected;
    }

    /**
     * Chỉ lấy các kho có class_id == lớp hiện tại và usage_scope == PRACTICE.
     */
    private List<QuestionBank> loadOpenPracticeBanks(StudyClass studyClass) {
        Long classId = studyClass.getId();
        Long instructorId = studyClass.getInstructor().getId();
        return questionBanks
            .findAccessibleBanks(instructorId, classId)
            .stream()
            .filter(
                b ->
                    b.getStudyClass() != null &&
                    Objects.equals(b.getStudyClass().getId(), classId) &&
                    SCOPE_PRACTICE.equalsIgnoreCase(b.getUsageScope())
            )
            .toList();
    }

    private int countSupportedQuestionsInBank(QuestionBank bank) {
        return (int) questions
            .findByBankIdAndIsDeletedFalseOrderByCreatedAtDesc(bank.getId())
            .stream()
            .filter(this::isSupportedChoiceQuestion)
            .count();
    }

    private List<PoolEntry> loadDeduplicatedPracticePool(List<QuestionBank> practiceBanks, Long bankIdFilter) {
        List<QuestionBank> sourceBanks = practiceBanks;
        if (bankIdFilter != null) {
            sourceBanks = practiceBanks
                .stream()
                .filter(b -> Objects.equals(b.getId(), bankIdFilter))
                .toList();
            if (sourceBanks.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kho câu hỏi không thuộc kho luyện tập đang mở của lớp");
            }
        }

        List<Question> rawQuestions = new ArrayList<>();
        for (QuestionBank bank : sourceBanks) {
            for (Question q : questions.findByBankIdAndIsDeletedFalseOrderByCreatedAtDesc(bank.getId())) {
                if (isSupportedChoiceQuestion(q)) {
                    rawQuestions.add(q);
                }
            }
        }
        if (rawQuestions.isEmpty()) {
            return List.of();
        }

        Set<Long> qIds = rawQuestions.stream().map(Question::getId).collect(Collectors.toSet());
        Map<Long, QuestionKnowledgeLink> linkByQuestionId = knowledgeLinks
            .findByQuestionIdInWithNode(qIds)
            .stream()
            .filter(link -> link.getQuestion() != null && link.getKnowledgeNode() != null)
            .collect(Collectors.toMap(link -> link.getQuestion().getId(), Function.identity(), (left, right) -> left));

        // Khử trùng theo content_hash (hoặc nội dung chuẩn hóa)
        LinkedHashMap<String, PoolEntry> uniqueByContent = new LinkedHashMap<>();
        for (Question q : rawQuestions) {
            String dedupeKey = dedupeKeyFor(q);
            if (uniqueByContent.containsKey(dedupeKey)) {
                continue;
            }
            QuestionKnowledgeLink link = linkByQuestionId.get(q.getId());
            String topicKey;
            String topicName;
            Long nodeId = null;
            if (
                link != null &&
                link.getKnowledgeNode() != null &&
                link.getKnowledgeNode().getTitle() != null &&
                !link.getKnowledgeNode().getTitle().isBlank()
            ) {
                nodeId = link.getKnowledgeNode().getId();
                topicName = link.getKnowledgeNode().getTitle().trim();
                topicKey = "topic:" + normalizeText(topicName);
            } else {
                // Câu chưa có chủ đề -> nhóm động theo tên kho
                topicName = q.getBank() != null ? q.getBank().getName() : "Chưa phân chủ đề";
                topicKey = "bank:" + (q.getBank() != null ? q.getBank().getId() : 0L);
            }
            uniqueByContent.put(dedupeKey, new PoolEntry(q, topicKey, topicName, nodeId, dedupeKey));
        }

        return new ArrayList<>(uniqueByContent.values());
    }

    public static String dedupeKeyFor(Question question) {
        if (question.getContentHash() != null && !question.getContentHash().isBlank()) {
            return question.getContentHash();
        }
        return normalizeText(question.getContent());
    }

    public static String normalizeText(String raw) {
        if (raw == null) return "";
        return Normalizer.normalize(raw, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private boolean isSupportedChoiceQuestion(Question question) {
        if (question.getType() != null && !"SINGLE_CHOICE".equalsIgnoreCase(question.getType())) {
            return false;
        }
        List<QuestionOption> opts = options.findByQuestionIdOrderByOrderIndexAsc(question.getId());
        return opts.size() >= 2 && opts.stream().anyMatch(o -> Boolean.TRUE.equals(o.getIsCorrect()));
    }

    private User currentParent() {
        return users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .filter(User::isActivated)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private User requireLinkedChild(User parent, Long studentId) {
        return parentLinks
            .findByParentIdWithStudent(parent.getId())
            .stream()
            .filter(link -> "LINKED".equals(link.getStatus()) && link.getRevokedAt() == null && link.getStudent() != null)
            .map(ParentStudentLink::getStudent)
            .filter(
                student ->
                    student.isActivated() &&
                    Objects.equals(student.getId(), studentId) &&
                    student
                        .getAuthorities()
                        .stream()
                        .anyMatch(role -> AuthoritiesConstants.STUDENT.equals(role.getName()))
            )
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Học sinh chưa được liên kết hợp lệ với phụ huynh này"));
    }

    private StudyClass requireActiveChildClass(User student, Long classId) {
        StudyClass studyClass = classes
            .findById(classId)
            .filter(c -> !Boolean.TRUE.equals(c.getIsDeleted()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp học"));
        boolean active = members
            .findByStudyClassIdAndStudentId(classId, student.getId())
            .filter(m -> ClassMemberStatus.ACTIVE.name().equals(m.getStatus()))
            .isPresent();
        if (!active) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Học sinh hiện không phải thành viên đang hoạt động của lớp này");
        }
        return studyClass;
    }
}
