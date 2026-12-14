package com.lumi.service;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.ClassMemberStatus;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ClassroomExamService {

    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ClassMaterialRepository materials;
    private final UserRepository users;
    private final ExamRepository exams;
    private final ExamQuestionRepository examQuestions;
    private final QuestionRepository questions;
    private final QuestionOptionRepository options;
    private final ExamAttemptRepository attempts;
    private final ExamAnswerRepository answers;
    private final QuestionBankRepository questionBanks;
    private final QuestionKnowledgeLinkRepository questionKnowledgeLinks;
    private final ExamAccessCodeService accessCodeService;
    private final MonitoringConsentService monitoringConsent;

    public ClassroomExamService(
        StudyClassRepository classes,
        ClassMemberRepository members,
        ClassMaterialRepository materials,
        UserRepository users,
        ExamRepository exams,
        ExamQuestionRepository examQuestions,
        QuestionRepository questions,
        QuestionOptionRepository options,
        ExamAttemptRepository attempts,
        ExamAnswerRepository answers,
        QuestionBankRepository questionBanks,
        QuestionKnowledgeLinkRepository questionKnowledgeLinks,
        ExamAccessCodeService accessCodeService,
        MonitoringConsentService monitoringConsent
    ) {
        this.classes = classes;
        this.members = members;
        this.materials = materials;
        this.users = users;
        this.exams = exams;
        this.examQuestions = examQuestions;
        this.questions = questions;
        this.options = options;
        this.attempts = attempts;
        this.answers = answers;
        this.questionBanks = questionBanks;
        this.questionKnowledgeLinks = questionKnowledgeLinks;
        this.accessCodeService = accessCodeService;
        this.monitoringConsent = monitoringConsent;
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

    private StudyClass joinedClass(Long classId, User student) {
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        if (
            Boolean.TRUE.equals(studyClass.getIsDeleted()) ||
            members
                .findByStudyClassIdAndStudentId(classId, student.getId())
                .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
                .isEmpty()
        ) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chưa được vào lớp");
        }
        return studyClass;
    }

    private Exam classExam(Long classId, Long examId) {
        Exam exam = exams
            .findById(examId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra"));
        if (
            Boolean.TRUE.equals(exam.getIsDeleted()) ||
            exam.getStudyClass() == null ||
            !Objects.equals(exam.getStudyClass().getId(), classId)
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra");
        }
        return exam;
    }

    public static boolean isParentAssignedExam(Exam exam) {
        return (
            exam != null &&
            exam.getStudyClass() != null &&
            exam.getStudyClass().getInstructor() != null &&
            exam.getCreatedBy() != null &&
            !Objects.equals(exam.getCreatedBy().getId(), exam.getStudyClass().getInstructor().getId())
        );
    }

    private Exam instructorOwnedExam(Long classId, Long examId) {
        Exam exam = classExam(classId, examId);
        if (isParentAssignedExam(exam)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra");
        }
        return exam;
    }

    private ClassExamDTO.Summary summary(Exam exam) {
        boolean requiresCode = exam.getAccessCodeEncrypted() != null && !exam.getAccessCodeEncrypted().isBlank();
        String plainCode = requiresCode ? accessCodeService.decrypt(exam.getAccessCodeEncrypted()) : null;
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
            exam.getShuffleQuestions(),
            requiresCode,
            plainCode
        );
    }

    @Transactional(readOnly = true)
    public List<ClassExamDTO.Summary> instructorExams(Long classId) {
        ownedClass(classId, currentUser());
        return exams
            .findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(classId)
            .stream()
            .filter(exam -> !isParentAssignedExam(exam))
            .map(this::summary)
            .toList();
    }

    @Transactional(readOnly = true)
    public ClassExamDTO.Editor instructorExam(Long classId, Long examId) {
        ownedClass(classId, currentUser());
        Exam exam = instructorOwnedExam(classId, examId);
        List<ClassExamDTO.QuestionInput> items = examQuestions
            .findByExamIdOrderByOrderIndexAsc(examId)
            .stream()
            .map(item -> {
                List<QuestionOption> choices = options.findByQuestionIdOrderByOrderIndexAsc(item.getQuestion().getId());
                int correct = -1;
                for (int index = 0; index < choices.size(); index++) {
                    if (Boolean.TRUE.equals(choices.get(index).getIsCorrect())) correct = index;
                }
                return new ClassExamDTO.QuestionInput(
                    item.getQuestion().getContent(),
                    item.getQuestion().getExplanation(),
                    item.getScore(),
                    choices
                        .stream()
                        .map(choice -> new ClassExamDTO.OptionInput(choice.getContent()))
                        .toList(),
                    correct
                );
            })
            .toList();
        return new ClassExamDTO.Editor(summary(exam), items);
    }

    @Transactional(readOnly = true)
    public List<ClassExamDTO.StudentExamSummary> studentExams(Long classId) {
        User student = currentUser();
        StudyClass classroom = joinedClass(classId, student);
        Instant now = Instant.now();

        return exams
            .findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(classId)
            .stream()
            .filter(exam -> {
                // 1. Chỉ lấy đề giao cho cả lớp hoặc giao riêng cho học sinh này
                boolean forStudent =
                    exam.getAssignedStudent() == null || Objects.equals(exam.getAssignedStudent().getId(), student.getId());
                if (!forStudent) return false;

                // 2. Tài liệu đính kèm (nếu có) phải PUBLISHED; đề không gắn tài liệu vẫn hợp
                // lệ
                boolean materialValid = exam.getClassMaterial() == null || "PUBLISHED".equals(exam.getClassMaterial().getStatus());
                // 3. Kiểm tra xem học sinh đã từng có lượt làm nào chưa
                boolean hasHistory = !attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(exam.getId(), student.getId()).isEmpty();

                // 4. Đề còn hiệu lực để làm
                boolean isActive = exam.getStatus() == RecordStatus.ACTIVE;
                boolean notClosed = exam.getClosesAt() == null || exam.getClosesAt().isAfter(now);

                return hasHistory || (isActive && notClosed && materialValid && classroom.getStatus() == RecordStatus.ACTIVE);
            })
            .map(exam -> {
                List<ExamAttempt> userAttempts = attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(exam.getId(), student.getId());
                Long inProgressAttemptId = userAttempts
                    .stream()
                    .filter(
                        item ->
                            "IN_PROGRESS".equals(item.getStatus()) &&
                            !"LOCKED".equals(item.getMonitoringStatus()) &&
                            (item.getDeadlineAt() == null || item.getDeadlineAt().isAfter(now))
                    )
                    .map(ExamAttempt::getId)
                    .findFirst()
                    .orElse(null);
                int usedAttempts = userAttempts.size();
                Integer maxAttempts = exam.getMaxAttempts();
                Integer remainingAttempts = maxAttempts == null ? null : Math.max(0, maxAttempts - usedAttempts);

                // Xác định trạng thái
                String status;
                if (exam.getOpensAt() != null && exam.getOpensAt().isAfter(now)) {
                    status = "UPCOMING";
                } else if (exam.getClosesAt() != null && !exam.getClosesAt().isAfter(now)) {
                    status = "CLOSED";
                } else if (
                    exam.getStatus() != RecordStatus.ACTIVE ||
                    classroom.getStatus() != RecordStatus.ACTIVE ||
                    (exam.getClassMaterial() != null && !"PUBLISHED".equals(exam.getClassMaterial().getStatus()))
                ) {
                    status = "CLOSED";
                } else if (inProgressAttemptId == null && maxAttempts != null && usedAttempts >= maxAttempts) {
                    status = "COMPLETED";
                } else {
                    status = "AVAILABLE";
                }

                return new ClassExamDTO.StudentExamSummary(
                    exam.getId(),
                    exam.getClassMaterial() == null ? null : exam.getClassMaterial().getId(),
                    exam.getTitle(),
                    exam.getDurationMinutes(),
                    exam.getPassScore(),
                    (int) examQuestions.countByExamId(exam.getId()),
                    exam.getAssessmentType(),
                    maxAttempts,
                    usedAttempts,
                    remainingAttempts,
                    exam.getOpensAt(),
                    exam.getClosesAt(),
                    status,
                    inProgressAttemptId,
                    exam.getAccessCodeEncrypted() != null && !exam.getAccessCodeEncrypted().isBlank(),
                    isParentAssignedExam(exam)
                );
            })
            .toList();
    }

    public ClassExamDTO.Summary createExam(Long classId, ClassExamDTO.SaveExam input) {
        User instructor = currentUser();
        StudyClass studyClass = ownedClass(classId, instructor);
        ClassMaterial material = materials
            .findById(input.materialId())
            .filter(item -> Objects.equals(item.getStudyClass().getId(), classId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học không thuộc lớp này"));
        User assignedStudent = null;
        if (input.assignedStudentId() != null) {
            if (
                members
                    .findByStudyClassIdAndStudentId(classId, input.assignedStudentId())
                    .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
                    .isEmpty()
            ) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Học sinh chưa tham gia lớp");
            }
            assignedStudent = users.findById(input.assignedStudentId()).orElseThrow();
        }
        if (
            input
                .questions()
                .stream()
                .anyMatch(question -> question.correctIndex() >= question.options().size())
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đáp án đúng vượt quá số lựa chọn");
        }
        Exam exam = exams.saveAndFlush(
            new Exam()
                .studyClass(studyClass)
                .classMaterial(material)
                .createdBy(instructor)
                .assignedStudent(assignedStudent)
                .title(input.title().trim())
                .durationMinutes(input.durationMinutes())
                .passScore(input.passScore())
                .maxAttempts(3)
                .shuffleQuestions(false)
                .status(RecordStatus.ACTIVE)
                .isDeleted(false)
                .resultReleaseMode("IMMEDIATE")
                .answerReleaseMode("AFTER_SUBMIT")
                .version(1L)
                .createdAt(Instant.now())
                .assessmentType("EXAM")
                .assessmentConfig("{}")
                .securityConfig("{}")
        );
        saveQuestions(exam, instructor, input.questions());
        return summary(exam);
    }

    private List<QuestionBank> resolveSelectedBanks(Long classId, User instructor, Long bankId, List<Long> bankIds, String assessmentType) {
        LinkedHashSet<Long> resolvedIds = new LinkedHashSet<>();
        if (bankIds != null) {
            for (Long id : bankIds) {
                if (id != null) {
                    resolvedIds.add(id);
                }
            }
        }
        if (resolvedIds.isEmpty() && bankId != null) {
            resolvedIds.add(bankId);
        }
        if (resolvedIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất một kho câu hỏi");
        }

        List<QuestionBank> selectedBanks = new ArrayList<>();
        for (Long id : resolvedIds) {
            QuestionBank bank = questionBanks
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ngân hàng câu hỏi"));
            if (!Objects.equals(bank.getInstructor().getId(), instructor.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền dùng ngân hàng này");
            }
            if (bank.getStudyClass() != null && !Objects.equals(bank.getStudyClass().getId(), classId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Kho câu hỏi không thuộc lớp này");
            }
            if (
                assessmentType != null && "PRACTICE".equalsIgnoreCase(assessmentType) && !"PRACTICE".equalsIgnoreCase(bank.getUsageScope())
            ) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Bài luyện tập chỉ được lấy câu hỏi từ kho Luyện tập: " + bank.getName()
                );
            }
            selectedBanks.add(bank);
        }
        return selectedBanks;
    }

    public List<ClassExamDTO.PickedQuestion> generatePreview(Long classId, ClassExamDTO.GeneratePreviewRequest input) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        List<QuestionBank> selectedBanks = resolveSelectedBanks(classId, instructor, input.bankId(), input.bankIds(), null);

        List<Question> allQuestions = new ArrayList<>();
        Map<Long, String> questionTopicMap = new HashMap<>();
        Set<String> seenContentKeys = new HashSet<>();

        for (QuestionBank bank : selectedBanks) {
            List<Question> bankQuestions = questions.findByBankIdAndIsDeletedFalseOrderByCreatedAtDesc(bank.getId());
            List<QuestionKnowledgeLink> links = questionKnowledgeLinks.findByBankId(bank.getId());
            Map<Long, String> bankTopicMap = new HashMap<>();
            for (QuestionKnowledgeLink link : links) {
                if (link.getKnowledgeNode() != null && link.getKnowledgeNode().getTitle() != null) {
                    bankTopicMap.put(link.getQuestion().getId(), link.getKnowledgeNode().getTitle());
                }
            }
            String fallbackTopic = bank.getName() != null && !bank.getName().isBlank() ? bank.getName().trim() : "Chưa phân chủ đề";
            for (Question q : bankQuestions) {
                String dedupeKey = ParentPracticeAssignmentService.dedupeKeyFor(q);
                if (!seenContentKeys.add(dedupeKey)) {
                    continue;
                }
                allQuestions.add(q);
                questionTopicMap.put(q.getId(), bankTopicMap.getOrDefault(q.getId(), fallbackTopic));
            }
        }

        Set<Long> selectedIds = new HashSet<>();
        List<ClassExamDTO.PickedQuestion> picked = new ArrayList<>();

        for (ClassExamDTO.MatrixRow row : input.matrix()) {
            if (row.count() == null || row.count() <= 0) continue;
            List<Question> matching = new ArrayList<>();
            for (Question q : allQuestions) {
                if (selectedIds.contains(q.getId())) continue;
                String qTopic = questionTopicMap.getOrDefault(q.getId(), "Chưa phân chủ đề");
                if (
                    row.topic() != null &&
                    !row.topic().isBlank() &&
                    !row.topic().equalsIgnoreCase("ALL") &&
                    !qTopic.equalsIgnoreCase(row.topic().trim())
                ) {
                    continue;
                }
                if (row.difficulty() != null && !Objects.equals(q.getDifficulty(), row.difficulty())) {
                    continue;
                }
                matching.add(q);
            }

            if (matching.size() < row.count()) {
                String topicLabel =
                    row.topic() == null || row.topic().isBlank() || row.topic().equalsIgnoreCase("ALL") ? "Tất cả chủ đề" : row.topic();
                String diffLabel = row.difficulty() == null ? "Bất kỳ" : "Độ khó " + row.difficulty();
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngân hàng không đủ câu hỏi cho yêu cầu: [" +
                        topicLabel +
                        " - " +
                        diffLabel +
                        "]. Khả dụng: " +
                        matching.size() +
                        " câu, yêu cầu: " +
                        row.count() +
                        " câu."
                );
            }

            Collections.shuffle(matching);
            List<Question> chosen = matching.subList(0, row.count());
            for (Question q : chosen) {
                selectedIds.add(q.getId());
                List<QuestionOption> opts = options.findByQuestionIdOrderByOrderIndexAsc(q.getId());
                int correctIdx = -1;
                List<String> optionContents = new ArrayList<>();
                for (int i = 0; i < opts.size(); i++) {
                    optionContents.add(opts.get(i).getContent());
                    if (Boolean.TRUE.equals(opts.get(i).getIsCorrect())) {
                        correctIdx = i;
                    }
                }
                BigDecimal pts = row.points() != null && row.points().compareTo(BigDecimal.ZERO) > 0 ? row.points() : BigDecimal.ONE;
                picked.add(
                    new ClassExamDTO.PickedQuestion(
                        q.getId(),
                        q.getContent(),
                        q.getDifficulty(),
                        questionTopicMap.getOrDefault(q.getId(), "Chưa phân chủ đề"),
                        pts,
                        optionContents,
                        correctIdx,
                        q.getExplanation()
                    )
                );
            }
        }

        return picked;
    }

    public ClassExamDTO.Summary createExamFromMatrix(Long classId, ClassExamDTO.CreateFromMatrixRequest input) {
        User instructor = currentUser();
        StudyClass studyClass = ownedClass(classId, instructor);
        if (!Set.of("EXAM", "PRACTICE").contains(input.assessmentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại bài kiểm tra không hợp lệ");
        }
        List<QuestionBank> selectedBanks = resolveSelectedBanks(
            classId,
            instructor,
            input.bankId(),
            input.bankIds(),
            input.assessmentType()
        );
        Set<Long> allowedBankIds = new HashSet<>();
        for (QuestionBank bank : selectedBanks) {
            allowedBankIds.add(bank.getId());
        }

        ClassMaterial material = null;
        if (input.materialId() != null) {
            material = materials
                .findById(input.materialId())
                .filter(item -> Objects.equals(item.getStudyClass().getId(), classId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học không thuộc lớp này"));
        }

        User assignedStudent = null;
        if (input.assignedStudentId() != null) {
            if (
                members
                    .findByStudyClassIdAndStudentId(classId, input.assignedStudentId())
                    .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
                    .isEmpty()
            ) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Học sinh chưa tham gia lớp");
            }
            assignedStudent = users.findById(input.assignedStudentId()).orElseThrow();
        }

        if (input.questionIds().isEmpty() || new HashSet<>(input.questionIds()).size() != input.questionIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách câu hỏi phải có câu hỏi và không được trùng");
        }

        if (!input.openAt().isBefore(input.closesAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giờ đóng đề phải sau giờ mở đề");
        }
        boolean enableAccessCode = Boolean.TRUE.equals(input.requiresAccessCode());
        if (enableAccessCode && !"EXAM".equals(input.assessmentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ bài kiểm tra (EXAM) mới được bật mã vào bài");
        }
        if (
            !Set.of("IMMEDIATE", "AFTER_CLOSE").contains(input.resultReleaseMode()) ||
            !Set.of("AFTER_SUBMIT", "AFTER_CLOSE", "NEVER").contains(input.answerReleaseMode())
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cấu hình công bố kết quả không hợp lệ");
        }
        if (input.maxAttempt() != null && (input.maxAttempt() < 1 || input.maxAttempt() > 10)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượt làm phải từ 1 đến 10 hoặc không giới hạn");
        }

        List<Question> pickedQuestions = input
            .questionIds()
            .stream()
            .map(id ->
                questions
                    .findById(id)
                    .filter(
                        item ->
                            !Boolean.TRUE.equals(item.getIsDeleted()) &&
                            item.getBank() != null &&
                            allowedBankIds.contains(item.getBank().getId())
                    )
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc ngân hàng đã chọn"))
            )
            .toList();

        Exam exam = exams.saveAndFlush(
            new Exam()
                .studyClass(studyClass)
                .classMaterial(material)
                .createdBy(instructor)
                .assignedStudent(assignedStudent)
                .title(input.title().trim())
                .durationMinutes(input.durationMinutes())
                .passScore(input.passScore())
                .maxAttempts(input.maxAttempt())
                .shuffleQuestions(input.shuffleQuestions())
                .opensAt(input.openAt())
                .closesAt(input.closesAt())
                .status(RecordStatus.ACTIVE)
                .isDeleted(false)
                .resultReleaseMode(input.resultReleaseMode())
                .answerReleaseMode(input.answerReleaseMode())
                .accessCodeEncrypted(enableAccessCode ? accessCodeService.encrypt(accessCodeService.generateSixDigitCode()) : null)
                .version(1L)
                .createdAt(Instant.now())
                .assessmentType(input.assessmentType())
                .assessmentConfig("{}")
                .securityConfig("{}")
        );

        BigDecimal pts =
            input.pointsPerQuestion() != null && input.pointsPerQuestion().compareTo(BigDecimal.ZERO) > 0
                ? input.pointsPerQuestion()
                : BigDecimal.ONE;

        for (int i = 0; i < pickedQuestions.size(); i++) {
            examQuestions.save(new ExamQuestion().exam(exam).question(pickedQuestions.get(i)).orderIndex(i).score(pts));
        }

        return summary(exam);
    }

    @Transactional(readOnly = true)
    public ClassExamDTO.AssessmentRulesConfig getAssessmentRuleDefaults(String type) {
        String assessmentType = type != null && type.equalsIgnoreCase("PRACTICE") ? "PRACTICE" : "EXAM";

        if ("PRACTICE".equals(assessmentType)) {
            return new ClassExamDTO.AssessmentRulesConfig(
                "PRACTICE",
                0,
                10,
                true,
                0,
                false,
                50,
                "IMMEDIATE",
                "AFTER_SUBMIT",
                List.of("IMMEDIATE"),
                List.of("AFTER_SUBMIT")
            );
        }

        // Mặc định là EXAM (Bài kiểm tra)
        return new ClassExamDTO.AssessmentRulesConfig(
            "EXAM",
            1,
            3,
            false,
            15,
            true,
            50,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            List.of("IMMEDIATE", "AFTER_CLOSE"),
            List.of("AFTER_SUBMIT", "AFTER_CLOSE", "NEVER")
        );
    }

    private void saveQuestions(Exam exam, User instructor, List<ClassExamDTO.QuestionInput> inputQuestions) {
        for (int index = 0; index < inputQuestions.size(); index++) {
            ClassExamDTO.QuestionInput questionInput = inputQuestions.get(index);
            Question question = questions.saveAndFlush(
                new Question()
                    .content(questionInput.content().trim())
                    .type("SINGLE_CHOICE")
                    .explanation(questionInput.explanation())
                    .isDeleted(false)
                    .sourceType("INSTRUCTOR")
                    .visibility("PRIVATE")
                    .version(1L)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .createdBy(instructor)
            );
            examQuestions.save(new ExamQuestion().exam(exam).question(question).orderIndex(index).score(questionInput.points()));
            for (int optionIndex = 0; optionIndex < questionInput.options().size(); optionIndex++) {
                options.save(
                    new QuestionOption()
                        .question(question)
                        .orderIndex(optionIndex)
                        .content(questionInput.options().get(optionIndex).content().trim())
                        .isCorrect(optionIndex == questionInput.correctIndex())
                );
            }
        }
    }

    public ClassExamDTO.Summary updateExam(Long classId, Long examId, ClassExamDTO.UpdateExam input) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        Exam exam = instructorOwnedExam(classId, examId);
        if (!Set.of("ACTIVE", "ARCHIVED").contains(input.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái bài kiểm tra không hợp lệ");
        }
        if (
            input.assignedStudentId() != null &&
            members
                .findByStudyClassIdAndStudentId(classId, input.assignedStudentId())
                .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
                .isEmpty()
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Học sinh chưa tham gia lớp");
        }
        if (!input.openAt().isBefore(input.closesAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giờ đóng đề phải sau giờ mở đề");
        }
        if (
            attempts.existsByExamId(examId) &&
            (input.questions() != null ||
                !Objects.equals(exam.getDurationMinutes(), input.durationMinutes()) ||
                exam.getPassScore().compareTo(input.passScore()) != 0 ||
                (exam.getAssessmentType() != null && !Objects.equals(exam.getAssessmentType(), input.assessmentType())) ||
                (exam.getResultReleaseMode() != null && !Objects.equals(exam.getResultReleaseMode(), input.resultReleaseMode())) ||
                (exam.getAnswerReleaseMode() != null && !Objects.equals(exam.getAnswerReleaseMode(), input.answerReleaseMode())) ||
                !Objects.equals(exam.getMaxAttempts(), input.maxAttempt()) ||
                !Objects.equals(exam.getAssignedStudent() == null ? null : exam.getAssignedStudent().getId(), input.assignedStudentId()))
        ) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Không thể đổi thời gian, điểm đạt hoặc người nhận sau khi học sinh bắt đầu làm bài"
            );
        }
        if (input.questions() != null) {
            if (
                input.questions().isEmpty() ||
                input.questions().size() > 30 ||
                input
                    .questions()
                    .stream()
                    .anyMatch(
                        question ->
                            question.correctIndex() == null ||
                            question.correctIndex() < 0 ||
                            question.correctIndex() >= question.options().size()
                    )
            ) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách câu hỏi không hợp lệ");
            }
            examQuestions.deleteAll(examQuestions.findByExamIdOrderByOrderIndexAsc(examId));
            examQuestions.flush();
            saveQuestions(exam, instructor, input.questions());
        }
        exam.setTitle(input.title().trim());
        exam.setDurationMinutes(input.durationMinutes());
        exam.setPassScore(input.passScore());
        exam.setAssignedStudent(input.assignedStudentId() == null ? null : users.findById(input.assignedStudentId()).orElseThrow());
        exam.setStatus(RecordStatus.valueOf(input.status()));
        exam.setAssessmentType(input.assessmentType());
        exam.setMaxAttempts(input.maxAttempt());
        exam.setResultReleaseMode(input.resultReleaseMode());
        exam.setAnswerReleaseMode(input.answerReleaseMode());
        exam.setShuffleQuestions(Boolean.TRUE.equals(input.shuffleQuestions()));
        exam.setOpensAt(input.openAt());
        exam.setClosesAt(input.closesAt());
        if (input.requiresAccessCode() != null) {
            if (Boolean.TRUE.equals(input.requiresAccessCode())) {
                if (!"EXAM".equals(input.assessmentType())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ bài kiểm tra (EXAM) mới được bật mã vào bài");
                }
                if (exam.getAccessCodeEncrypted() == null || exam.getAccessCodeEncrypted().isBlank()) {
                    exam.setAccessCodeEncrypted(accessCodeService.encrypt(accessCodeService.generateSixDigitCode()));
                }
            } else {
                exam.setAccessCodeEncrypted(null);
            }
        } else if (!"EXAM".equals(input.assessmentType())) {
            exam.setAccessCodeEncrypted(null);
        }
        exam.setVersion(exam.getVersion() + 1);
        return summary(exams.save(exam));
    }

    public ClassExamDTO.Summary updateStatus(Long classId, Long examId, ClassExamDTO.UpdateStatus input) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        Exam exam = instructorOwnedExam(classId, examId);
        if (!Set.of("ACTIVE", "ARCHIVED").contains(input.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái bài kiểm tra không hợp lệ");
        }
        exam.setStatus(RecordStatus.valueOf(input.status()));
        exam.setVersion(exam.getVersion() + 1);
        return summary(exams.save(exam));
    }

    public ClassExamDTO.Summary updateAccessCode(Long classId, Long examId, ClassExamDTO.UpdateAccessCodeRequest input) {
        User instructor = currentUser();
        ownedClass(classId, instructor);
        Exam exam = instructorOwnedExam(classId, examId);
        if (input.requiresAccessCode()) {
            if (!"EXAM".equals(exam.getAssessmentType())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ bài kiểm tra (EXAM) mới được bật mã vào bài");
            }
            if (
                Boolean.TRUE.equals(input.regenerate()) || exam.getAccessCodeEncrypted() == null || exam.getAccessCodeEncrypted().isBlank()
            ) {
                exam.setAccessCodeEncrypted(accessCodeService.encrypt(accessCodeService.generateSixDigitCode()));
            }
        } else {
            exam.setAccessCodeEncrypted(null);
        }
        exam.setVersion(exam.getVersion() + 1);
        return summary(exams.save(exam));
    }

    @Transactional(readOnly = true)
    public List<ClassExamDTO.TopicPracticeQuestion> studentTopicPracticeQuestions(Long classId, String topic) {
        User student = currentUser();
        joinedClass(classId, student);
        String requestedTopic = topic == null ? "" : topic.trim();

        List<QuestionBank> practiceBanks = questionBanks
            .findByStudyClassId(classId)
            .stream()
            .filter(bank -> "PRACTICE".equalsIgnoreCase(bank.getUsageScope()))
            .toList();

        Set<String> seenKeys = new HashSet<>();
        List<ClassExamDTO.TopicPracticeQuestion> result = new ArrayList<>();

        for (QuestionBank bank : practiceBanks) {
            List<Question> bankQuestions = questions.findByBankIdAndIsDeletedFalseOrderByCreatedAtDesc(bank.getId());
            if (bankQuestions.isEmpty()) continue;

            Map<Long, String> questionTopicMap = new HashMap<>();
            for (QuestionKnowledgeLink link : questionKnowledgeLinks.findByBankId(bank.getId())) {
                if (link.getKnowledgeNode() != null && link.getKnowledgeNode().getTitle() != null) {
                    questionTopicMap.put(link.getQuestion().getId(), link.getKnowledgeNode().getTitle().trim());
                }
            }
            String fallbackTopic = bank.getName() != null && !bank.getName().isBlank() ? bank.getName().trim() : "Chưa phân chủ đề";

            for (Question q : bankQuestions) {
                String resolvedTopic = questionTopicMap.getOrDefault(q.getId(), fallbackTopic);
                if (!requestedTopic.isEmpty() && !resolvedTopic.equalsIgnoreCase(requestedTopic)) {
                    continue;
                }
                if (!seenKeys.add(ParentPracticeAssignmentService.dedupeKeyFor(q))) {
                    continue;
                }
                List<QuestionOption> opts = options.findByQuestionIdOrderByOrderIndexAsc(q.getId());
                if (opts.size() < 2) continue;
                List<String> optionTexts = new ArrayList<>(opts.size());
                String correct = null;
                for (QuestionOption opt : opts) {
                    optionTexts.add(opt.getContent());
                    if (Boolean.TRUE.equals(opt.getIsCorrect())) {
                        correct = opt.getContent();
                    }
                }
                if (correct == null) continue;
                result.add(
                    new ClassExamDTO.TopicPracticeQuestion(
                        q.getId(),
                        q.getContent(),
                        optionTexts,
                        correct,
                        q.getExplanation(),
                        resolvedTopic,
                        q.getDifficulty(),
                        bank.getName()
                    )
                );
            }
        }
        return result;
    }

    public ClassExamDTO.AttemptView startAttempt(Long classId, Long examId) {
        return startAttempt(classId, examId, null);
    }

    public ClassExamDTO.AttemptView startAttempt(Long classId, Long examId, String accessCode) {
        User student = currentUser();
        StudyClass classroom = joinedClass(classId, student);
        if (classroom.getStatus() != RecordStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lớp không còn mở lượt làm mới");
        }

        // Cùng khóa tài khoản với luồng thi course, tránh mở hai đề đồng thời.
        users.findForPurchaseAccess(student.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));

        // Khóa bi quan để chống tạo 2 lượt cùng lúc khi học sinh click nhanh
        Exam exam = exams
            .findByIdForUpdate(examId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra"));

        if (
            Boolean.TRUE.equals(exam.getIsDeleted()) ||
            exam.getStudyClass() == null ||
            !Objects.equals(exam.getStudyClass().getId(), classId)
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài kiểm tra");
        }

        Instant now = Instant.now();

        // Kiểm tra quyền và thời gian mở đề
        if (
            exam.getStatus() != RecordStatus.ACTIVE ||
            (exam.getAssignedStudent() != null && !Objects.equals(exam.getAssignedStudent().getId(), student.getId())) ||
            (exam.getOpensAt() != null && exam.getOpensAt().isAfter(now)) ||
            (exam.getClosesAt() != null && !exam.getClosesAt().isAfter(now)) ||
            (exam.getClassMaterial() != null && !"PUBLISHED".equals(exam.getClassMaterial().getStatus()))
        ) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài kiểm tra chưa mở hoặc đã kết thúc");
        }

        // Kiểm tra mã vào bài trước khi trả câu hỏi lượt đang làm hoặc tạo lượt mới
        accessCodeService.verifyForStudent(student.getId(), examId, accessCode, exam.getAccessCodeEncrypted());
        boolean monitoringAllowed = !"PRACTICE".equals(exam.getAssessmentType()) && monitoringConsent.mayMonitor(student.getId());

        List<ExamAttempt> previous = attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId());

        for (ExamAttempt previousAttempt : previous) {
            if (
                "IN_PROGRESS".equals(previousAttempt.getStatus()) &&
                ("LOCKED".equals(previousAttempt.getMonitoringStatus()) ||
                    (previousAttempt.getDeadlineAt() != null && !now.isBefore(previousAttempt.getDeadlineAt())))
            ) {
                ExamAttempt locked = attempts.findByIdForUpdate(previousAttempt.getId()).orElseThrow();
                if ("IN_PROGRESS".equals(locked.getStatus())) {
                    completeAttempt(locked, exam, null, true, now);
                }
            }
        }

        // Kiểm tra xem có lượt nào đang làm dở (IN_PROGRESS) và còn trong thời hạn
        // không
        ExamAttempt attempt = previous
            .stream()
            .filter(
                item ->
                    "IN_PROGRESS".equals(item.getStatus()) &&
                    !"LOCKED".equals(item.getMonitoringStatus()) &&
                    (item.getDeadlineAt() == null || item.getDeadlineAt().isAfter(now))
            )
            .findFirst()
            .orElse(null);

        // Nếu chưa có lượt dở thì tạo lượt mới
        if (attempt == null) {
            if (exam.getMaxAttempts() != null && previous.size() >= exam.getMaxAttempts()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã dùng hết số lần làm bài");
            }

            // Tính deadline chuẩn
            Instant deadline = null;
            if (exam.getDurationMinutes() != null && exam.getDurationMinutes() > 0) {
                deadline = now.plusSeconds(exam.getDurationMinutes() * 60L);
                // Deadline không được vượt quá thời điểm đóng đề
                if (exam.getClosesAt() != null && deadline.isAfter(exam.getClosesAt())) {
                    deadline = exam.getClosesAt();
                }
            } else if (exam.getClosesAt() != null) {
                deadline = exam.getClosesAt();
            }

            attempt = attempts.save(
                new ExamAttempt()
                    .exam(exam)
                    .student(student)
                    .startTime(now)
                    .deadlineAt(deadline)
                    .status("IN_PROGRESS")
                    .rowVersion(0L)
                    .monitoringStatus(monitoringAllowed ? "NONE" : ExamAttempt.MONITORING_DISABLED)
            );
        }

        // Lấy danh sách câu hỏi (chỉ lấy nội dung, điểm và lựa chọn, không có đáp án
        // đúng)
        List<ClassExamDTO.QuestionView> views = new ArrayList<>(
            examQuestions
                .findByExamIdOrderByOrderIndexAsc(examId)
                .stream()
                .map(item ->
                    new ClassExamDTO.QuestionView(
                        item.getQuestion().getId(),
                        item.getQuestion().getContent(),
                        item.getScore(),
                        options
                            .findByQuestionIdOrderByOrderIndexAsc(item.getQuestion().getId())
                            .stream()
                            .map(option -> new ClassExamDTO.Option(option.getId(), option.getContent()))
                            .toList()
                    )
                )
                .toList()
        );

        // Đảo câu hỏi nếu giáo viên bật shuffleQuestions
        if (Boolean.TRUE.equals(exam.getShuffleQuestions())) {
            Collections.shuffle(views, new java.util.Random(attempt.getId()));
        }

        // Lấy danh sách câu trả lời đã lưu trước đó của lượt này
        List<ClassExamDTO.AnswerInput> savedAnswers = answers
            .findByAttemptId(attempt.getId())
            .stream()
            .map(ans -> new ClassExamDTO.AnswerInput(ans.getQuestion().getId(), ans.getOption() == null ? null : ans.getOption().getId()))
            .toList();

        // Tính số lượt còn lại sau lượt này
        int totalUsed = previous.contains(attempt) ? previous.size() : previous.size() + 1;
        Integer remaining = exam.getMaxAttempts() == null ? null : Math.max(0, exam.getMaxAttempts() - totalUsed);

        return new ClassExamDTO.AttemptView(
            attempt.getId(),
            examId,
            attempt.getDeadlineAt(),
            views,
            savedAnswers,
            remaining,
            "PRACTICE".equals(exam.getAssessmentType()) ? "PRACTICE" : "EXAM",
            monitoringAllowed && !ExamAttempt.MONITORING_DISABLED.equals(attempt.getMonitoringStatus())
        );
    }

    public ClassExamDTO.Result submit(Long classId, Long examId, Long attemptId, ClassExamDTO.SubmitExam input) {
        User student = currentUser();
        joinedClass(classId, student);
        Exam exam = classExam(classId, examId);
        ExamAttempt attempt = attempts
            .findByIdForUpdate(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));
        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài");
        }
        if (isCompleted(attempt)) {
            return studentResultView(attempt, exam);
        }
        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài không còn ở trạng thái đang làm");
        }
        Instant now = Instant.now();
        boolean expired =
            "LOCKED".equals(attempt.getMonitoringStatus()) || (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt()));
        List<ClassExamDTO.AnswerInput> submittedAnswers = expired || input == null ? null : input.answers();
        completeAttempt(attempt, exam, submittedAnswers, expired, now);
        return studentResultView(attempt, exam);
    }

    private boolean isCompleted(ExamAttempt attempt) {
        return "SUBMITTED".equals(attempt.getStatus()) || "AUTO_SUBMITTED".equals(attempt.getStatus());
    }

    public void forceCompleteAttempt(ExamAttempt attempt) {
        if (attempt == null || !"IN_PROGRESS".equals(attempt.getStatus())) {
            return;
        }
        completeAttempt(attempt, attempt.getExam(), null, true, Instant.now());
    }

    private void completeAttempt(
        ExamAttempt attempt,
        Exam exam,
        List<ClassExamDTO.AnswerInput> submittedAnswers,
        boolean autoSubmitted,
        Instant now
    ) {
        List<ExamQuestion> examItems = examQuestions.findByExamIdOrderByOrderIndexAsc(exam.getId());
        Map<Long, ExamQuestion> examItemsByQuestion = new HashMap<>();
        for (ExamQuestion item : examItems) {
            examItemsByQuestion.put(item.getQuestion().getId(), item);
        }

        List<ExamAnswer> savedRows = answers.findByAttemptId(attempt.getId());
        Map<Long, ExamAnswer> savedByQuestion = new HashMap<>();
        for (ExamAnswer row : savedRows) {
            if (savedByQuestion.put(row.getQuestion().getId(), row) != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu đáp án của lượt làm bị trùng");
            }
        }

        Map<Long, Long> selectedIds = new HashMap<>();
        if (submittedAnswers == null) {
            for (ExamAnswer row : savedRows) {
                selectedIds.put(row.getQuestion().getId(), row.getOption() == null ? null : row.getOption().getId());
            }
        } else {
            if (submittedAnswers.size() > examItemsByQuestion.size()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số đáp án vượt quá số câu của đề");
            }
            for (ClassExamDTO.AnswerInput answer : submittedAnswers) {
                if (!examItemsByQuestion.containsKey(answer.questionId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc đề");
                }
                if (selectedIds.containsKey(answer.questionId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi được trả lời nhiều lần");
                }
                selectedIds.put(answer.questionId(), answer.optionId());
            }
        }

        Map<Long, QuestionOption> selectedOptions = new HashMap<>();
        BigDecimal earned = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (ExamQuestion item : examItems) {
            Long questionId = item.getQuestion().getId();
            Long optionId = selectedIds.get(questionId);
            QuestionOption selected = null;
            if (optionId != null) {
                selected = options
                    .findByQuestionIdOrderByOrderIndexAsc(questionId)
                    .stream()
                    .filter(option -> Objects.equals(option.getId(), optionId))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lựa chọn không thuộc câu hỏi"));
            }
            selectedOptions.put(questionId, selected);
            total = total.add(item.getScore());
            if (selected != null && Boolean.TRUE.equals(selected.getIsCorrect())) {
                earned = earned.add(item.getScore());
            }
        }

        List<ExamAnswer> gradedRows = new ArrayList<>();
        for (ExamQuestion item : examItems) {
            Long questionId = item.getQuestion().getId();
            QuestionOption selected = selectedOptions.get(questionId);
            boolean correct = selected != null && Boolean.TRUE.equals(selected.getIsCorrect());
            ExamAnswer row = savedByQuestion.get(questionId);
            if (row == null) {
                row = new ExamAnswer().attempt(attempt).question(item.getQuestion()).rowVersion(0L);
            } else {
                row.setRowVersion((row.getRowVersion() == null ? 0L : row.getRowVersion()) + 1);
            }
            row.setOption(selected);
            row.setIsCorrect(correct);
            row.setScore(correct ? item.getScore() : BigDecimal.ZERO);
            row.setUpdatedAt(now);
            gradedRows.add(row);
        }
        answers.saveAll(gradedRows);

        attempt.setScore(
            total.signum() == 0 ? BigDecimal.ZERO : earned.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP)
        );
        attempt.setStatus(autoSubmitted ? "AUTO_SUBMITTED" : "SUBMITTED");
        attempt.setSubmittedAt(now);
        attempt.setEndTime(now);
        attempt.setRowVersion((attempt.getRowVersion() == null ? 0L : attempt.getRowVersion()) + 1);
        attempts.save(attempt);
    }

    @Transactional
    public ClassExamDTO.SaveDraftResult saveDraftAnswers(Long classId, Long examId, Long attemptId, ClassExamDTO.Submit input) {
        User student = currentUser();
        joinedClass(classId, student);
        Exam exam = classExam(classId, examId);
        var now = Instant.now();
        ExamAttempt attempt = attempts
            .findByIdForUpdate(attemptId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài"));

        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài");
        }
        if (
            !"IN_PROGRESS".equals(attempt.getStatus()) ||
            "LOCKED".equals(attempt.getMonitoringStatus()) ||
            (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt()))
        ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt làm bài đã kết thúc hoặc bị khóa");
        }

        // lấy danh sách câu bộ câu hỏi
        List<ExamQuestion> examItems = examQuestions.findByExamIdOrderByOrderIndexAsc(examId);
        Set<Long> allowedQuestionIds = examItems
            .stream()
            .map(item -> item.getQuestion().getId())
            .collect(Collectors.toSet());

        if (input.answers().size() > allowedQuestionIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quá số câu của đề");
        }

        // kiểm tra câu hỏi có bị trùng hay không
        Set<Long> seen = new HashSet<>();

        for (ClassExamDTO.AnswerInput answer : input.answers()) {
            if (!seen.add(answer.questionId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "questionId bị trùng");
            }
            if (!allowedQuestionIds.contains(answer.questionId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc đề");
            }
        }
        // kiểm tra option có thuộc question không
        Map<Long, QuestionOption> selectedOptions = new HashMap<>();

        for (ClassExamDTO.AnswerInput answerInput : input.answers()) {
            if (answerInput.optionId() == null) {
                continue;
            }

            QuestionOption selected = options
                .findByQuestionIdOrderByOrderIndexAsc(answerInput.questionId())
                .stream()
                .filter(option -> Objects.equals(option.getId(), answerInput.optionId()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lựa chọn không thuộc câu hỏi"));

            selectedOptions.put(answerInput.questionId(), selected);
        }

        // lấy bản nháp đã lưu ở trong exam_answers
        List<ExamAnswer> existingAnswers = answers.findByAttemptId(attemptId);
        Map<Long, ExamAnswer> existingByQuestion = new HashMap<>();

        for (ExamAnswer existing : existingAnswers) {
            Long questionId = existing.getQuestion().getId();

            if (existingByQuestion.put(questionId, existing) != null) {
                // Trường hợp DB đã có dữ liệu trùng từ trước.
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu đáp án của lượt làm bị trùng");
            }
        }

        // 8. Câu không còn trong request PUT sẽ bị xóa.
        List<ExamAnswer> rowsToDelete = existingAnswers
            .stream()
            .filter(existing -> !seen.contains(existing.getQuestion().getId()))
            .toList();

        // 9. Câu có trong request được cập nhật hoặc tạo mới.
        List<ExamAnswer> rowsToSave = new ArrayList<>();

        for (ClassExamDTO.AnswerInput answerInput : input.answers()) {
            Long questionId = answerInput.questionId();

            ExamAnswer row = existingByQuestion.get(questionId);

            if (row == null) {
                row = new ExamAnswer()
                    .attempt(attempt)
                    .question(questions.findById(questionId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)))
                    .rowVersion(0L);
            } else {
                long answerVersion = row.getRowVersion() == null ? 0L : row.getRowVersion();

                row.setRowVersion(answerVersion + 1);
            }

            row.setOption(selectedOptions.get(questionId));
            row.setUpdatedAt(now);

            // Chỉ lưu bản nháp; chưa chấm điểm.
            row.setIsCorrect(null);
            row.setScore(null);

            rowsToSave.add(row);
        }

        answers.deleteAll(rowsToDelete);
        answers.saveAll(rowsToSave);

        // 10. Cập nhật metadata của lượt làm.
        attempt.setLastSavedAt(now);
        attempts.save(attempt);

        return new ClassExamDTO.SaveDraftResult(rowsToSave.size(), now);
    }

    @Transactional
    public ClassExamDTO.Result studentResult(Long classId, Long examId, Long attemptId) {
        User student = currentUser();
        joinedClass(classId, student);
        Exam exam = classExam(classId, examId);
        ExamAttempt attempt = attempts.findByIdForUpdate(attemptId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Objects.equals(attempt.getExam().getId(), examId) || !Objects.equals(attempt.getStudent().getId(), student.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt làm bài");
        }
        if ("IN_PROGRESS".equals(attempt.getStatus())) {
            Instant now = Instant.now();
            if (attempt.getDeadlineAt() != null && !now.isBefore(attempt.getDeadlineAt())) {
                completeAttempt(attempt, exam, null, true, now);
            } else {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Bài làm chưa hoàn tất");
            }
        }
        if (!isCompleted(attempt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bài làm chưa có kết quả");
        }
        return studentResultView(attempt, exam);
    }

    @Transactional
    public List<ClassExamDTO.Result> studentResults(Long classId, Long examId) {
        User student = currentUser();
        joinedClass(classId, student);
        Exam exam = classExam(classId, examId);
        List<ClassExamDTO.Result> results = new ArrayList<>();
        for (ExamAttempt item : attempts.findByExamIdAndStudentIdOrderByStartTimeDesc(examId, student.getId())) {
            ExamAttempt attempt = item;
            if ("IN_PROGRESS".equals(item.getStatus())) {
                Instant now = Instant.now();
                if (item.getDeadlineAt() != null && !now.isBefore(item.getDeadlineAt())) {
                    attempt = attempts.findByIdForUpdate(item.getId()).orElseThrow();
                    if ("IN_PROGRESS".equals(attempt.getStatus())) {
                        completeAttempt(attempt, exam, null, true, now);
                    }
                }
            }
            if (isCompleted(attempt)) {
                results.add(studentResultView(attempt, exam));
            }
        }
        return results;
    }

    static boolean isScoreReleased(ExamAttempt attempt, Exam exam, Instant now) {
        Instant releaseAt = scoreReleaseTime(attempt, exam);
        return attempt.getSubmittedAt() != null && attempt.getScore() != null && releaseAt != null && !now.isBefore(releaseAt);
    }

    private static Instant scoreReleaseTime(ExamAttempt attempt, Exam exam) {
        if ("AFTER_CLOSE".equals(exam.getResultReleaseMode())) return exam.getClosesAt();
        if (exam.getResultReleaseMode() == null || "IMMEDIATE".equals(exam.getResultReleaseMode())) return attempt.getSubmittedAt();
        return null;
    }

    private ClassExamDTO.Result studentResultView(ExamAttempt attempt, Exam exam) {
        Instant now = Instant.now();
        Instant resultAvailableAt = scoreReleaseTime(attempt, exam);
        boolean scoreVisible = isScoreReleased(attempt, exam, now);
        Instant answersAvailableAt = switch (exam.getAnswerReleaseMode()) {
            case "AFTER_SUBMIT" -> attempt.getSubmittedAt();
            case "AFTER_CLOSE" -> exam.getClosesAt();
            case "NEVER" -> null;
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Cấu hình công bố đáp án không hợp lệ");
        };
        boolean feedbackVisible = scoreVisible && answersAvailableAt != null && !now.isBefore(answersAvailableAt);
        List<ClassExamDTO.Feedback> feedback = feedbackVisible ? buildStudentFeedback(attempt) : List.of();
        return new ClassExamDTO.Result(
            attempt.getId(),
            attempt.getStatus(),
            scoreVisible ? attempt.getScore() : null,
            scoreVisible ? attempt.getScore().compareTo(exam.getPassScore()) >= 0 : null,
            attempt.getSubmittedAt(),
            resultAvailableAt,
            answersAvailableAt,
            feedback,
            scoreVisible ? attempt.getInstructorFeedback() : null
        );
    }

    private List<ClassExamDTO.Feedback> buildStudentFeedback(ExamAttempt attempt) {
        List<ExamAnswer> attemptAnswers = answers.findByAttemptId(attempt.getId());
        List<Long> questionIds = attemptAnswers
            .stream()
            .map(a -> a.getQuestion().getId())
            .distinct()
            .toList();
        Map<Long, String> topicByQuestion = new HashMap<>();
        if (!questionIds.isEmpty()) {
            List<QuestionKnowledgeLink> links = questionKnowledgeLinks.findByQuestionIdInWithNode(questionIds);
            if (links != null) {
                for (QuestionKnowledgeLink link : links) {
                    if (link.getQuestion() != null && link.getKnowledgeNode() != null && link.getKnowledgeNode().getTitle() != null) {
                        topicByQuestion.putIfAbsent(link.getQuestion().getId(), link.getKnowledgeNode().getTitle());
                    }
                }
            }
        }
        return attemptAnswers
            .stream()
            .map(answer -> {
                Question q = answer.getQuestion();
                List<QuestionOption> choices = options.findByQuestionIdOrderByOrderIndexAsc(q.getId());
                String correct = choices
                    .stream()
                    .filter(option -> Boolean.TRUE.equals(option.getIsCorrect()))
                    .map(QuestionOption::getContent)
                    .findFirst()
                    .orElse("");
                return new ClassExamDTO.Feedback(
                    q.getId(),
                    q.getContent(),
                    answer.getOption() == null ? null : answer.getOption().getContent(),
                    correct,
                    Boolean.TRUE.equals(answer.getIsCorrect()),
                    q.getExplanation(),
                    choices.stream().map(QuestionOption::getContent).toList(),
                    topicByQuestion.get(q.getId()),
                    q.getDifficulty()
                );
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public ClassExamDTO.Progress progress(Long classId) {
        ownedClass(classId, currentUser());
        List<Exam> classExams = exams
            .findByStudyClassIdAndIsDeletedFalseOrderByCreatedAtDesc(classId)
            .stream()
            .filter(exam -> !isParentAssignedExam(exam))
            .toList();
        List<ExamAttempt> submitted = attempts.findByExamStudyClassIdAndStatusIn(classId, List.of("SUBMITTED", "AUTO_SUBMITTED"));
        List<ClassExamDTO.StudentProgress> students = members
            .findByStudyClassIdOrderByRequestedAtAsc(classId)
            .stream()
            .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
            .map(member -> {
                User student = member.getStudent();
                Map<Long, ExamAttempt> latest = submitted
                    .stream()
                    .filter(attempt -> Objects.equals(attempt.getStudent().getId(), student.getId()))
                    .filter(attempt ->
                        classExams
                            .stream()
                            .anyMatch(
                                exam ->
                                    Objects.equals(exam.getId(), attempt.getExam().getId()) &&
                                    (exam.getAssignedStudent() == null ||
                                        Objects.equals(exam.getAssignedStudent().getId(), student.getId()))
                            )
                    )
                    .collect(
                        Collectors.toMap(
                            attempt -> attempt.getExam().getId(),
                            attempt -> attempt,
                            (left, right) -> left.getSubmittedAt().isAfter(right.getSubmittedAt()) ? left : right
                        )
                    );
                BigDecimal average = latest.isEmpty()
                    ? BigDecimal.ZERO
                    : latest
                          .values()
                          .stream()
                          .map(ExamAttempt::getScore)
                          .reduce(BigDecimal.ZERO, BigDecimal::add)
                          .divide(BigDecimal.valueOf(latest.size()), 2, RoundingMode.HALF_UP);
                List<ClassExamDTO.WeakTopic> weakTopics = summarizeWeakTopics(classId, latest.values());
                String name = (
                    (student.getFirstName() == null ? "" : student.getFirstName()) +
                    " " +
                    (student.getLastName() == null ? "" : student.getLastName())
                ).trim();
                int assigned = (int) classExams
                    .stream()
                    .filter(exam -> exam.getAssignedStudent() == null || Objects.equals(exam.getAssignedStudent().getId(), student.getId()))
                    .count();
                return new ClassExamDTO.StudentProgress(
                    student.getId(),
                    name.isBlank() ? student.getLogin() : name,
                    latest.size(),
                    assigned,
                    average,
                    weakTopics,
                    member.getInstructorRemark(),
                    member.getRemarkUpdatedAt()
                );
            })
            .toList();
        List<ClassExamDTO.StudentProgress> completedStudents = students
            .stream()
            .filter(student -> student.completedExams() > 0)
            .toList();
        BigDecimal classAverage = completedStudents.isEmpty()
            ? BigDecimal.ZERO
            : completedStudents
                  .stream()
                  .map(ClassExamDTO.StudentProgress::averageScore)
                  .reduce(BigDecimal.ZERO, BigDecimal::add)
                  .divide(BigDecimal.valueOf(completedStudents.size()), 2, RoundingMode.HALF_UP);
        return new ClassExamDTO.Progress(students, classAverage, classExams.size());
    }

    private List<ClassExamDTO.WeakTopic> summarizeWeakTopics(Long classId, Collection<ExamAttempt> latest) {
        if (latest.isEmpty()) return List.of();
        var gradedAnswers = answers
            .findWithQuestionByAttemptIds(latest.stream().map(ExamAttempt::getId).toList())
            .stream()
            .filter(answer -> answer.getIsCorrect() != null)
            .toList();
        if (gradedAnswers.isEmpty()) return List.of();

        var questionIds = gradedAnswers
            .stream()
            .map(answer -> answer.getQuestion().getId())
            .distinct()
            .toList();
        Map<Long, KnowledgeNode> topicByQuestion = new HashMap<>();
        for (var link : questionKnowledgeLinks.findByQuestionIdInWithNode(questionIds)) {
            var node = link.getKnowledgeNode();
            if (node == null || node.getTitle() == null || node.getTitle().isBlank()) continue;
            if (node.getStudyClass() != null && !Objects.equals(node.getStudyClass().getId(), classId)) continue;
            topicByQuestion.merge(link.getQuestion().getId(), node, (first, second) -> {
                if ((first.getStudyClass() == null) != (second.getStudyClass() == null)) {
                    return first.getStudyClass() == null ? second : first;
                }
                return first.getId() <= second.getId() ? first : second;
            });
        }
        Map<String, ClassExamDTO.WeakTopic> totals = new HashMap<>();
        for (var answer : gradedAnswers) {
            var node = topicByQuestion.get(answer.getQuestion().getId());
            if (node == null) continue;
            String title = node.getTitle().strip();
            totals.compute(title.toLowerCase(Locale.ROOT), (key, previous) ->
                new ClassExamDTO.WeakTopic(
                    previous == null ? title : previous.topic(),
                    (previous == null ? 0 : previous.correctCount()) + (Boolean.TRUE.equals(answer.getIsCorrect()) ? 1 : 0),
                    (previous == null ? 0 : previous.totalCount()) + 1
                )
            );
        }
        return totals
            .values()
            .stream()
            .filter(topic -> 5L * topic.correctCount() < 3L * topic.totalCount())
            .sorted(
                Comparator.comparingDouble(
                    (ClassExamDTO.WeakTopic topic) -> (double) topic.correctCount() / topic.totalCount()
                ).thenComparing(ClassExamDTO.WeakTopic::topic)
            )
            .toList();
    }
}
