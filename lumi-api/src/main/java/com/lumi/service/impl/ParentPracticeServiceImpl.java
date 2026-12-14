package com.lumi.service.impl;

import com.lumi.domain.Exam;
import com.lumi.domain.ExamAnswer;
import com.lumi.domain.ExamAttempt;
import com.lumi.domain.ExamQuestion;
import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.Question;
import com.lumi.domain.QuestionKnowledgeLink;
import com.lumi.domain.QuestionOption;
import com.lumi.domain.StudentKnowledgeProgress;
import com.lumi.domain.Subject;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.ExamAnswerRepository;
import com.lumi.repository.ExamAttemptRepository;
import com.lumi.repository.ExamQuestionRepository;
import com.lumi.repository.ExamRepository;
import com.lumi.repository.KnowledgeNodeRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.QuestionKnowledgeLinkRepository;
import com.lumi.repository.QuestionOptionRepository;
import com.lumi.repository.QuestionRepository;
import com.lumi.repository.StudentKnowledgeProgressRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.ParentPracticeService;
import com.lumi.service.dto.ParentPracticeDTO;
import com.lumi.service.storage.CourseFileValidator;
import com.lumi.service.storage.CourseObjectStorage;
import com.lumi.service.util.ParentPracticeHelper;
import com.lumi.service.util.ParentPracticeHelper.PracticeConfig;
import com.lumi.service.util.PracticeMasteryCalculator;
import com.lumi.service.util.PracticeMasteryCalculator.DifficultyTier;
import com.lumi.service.util.PracticeMasteryCalculator.EvaluatedCluster;
import com.lumi.service.util.PracticeMasteryCalculator.MasteryComputation;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Transactional
public class ParentPracticeServiceImpl implements ParentPracticeService {

    public static final String ASSESSMENT_TYPE_PARENT_PRACTICE = "PARENT_PRACTICE";
    private static final BigDecimal DEFAULT_PASS_SCORE = BigDecimal.valueOf(80);
    private static final BigDecimal QUESTION_SCORE = BigDecimal.ONE;

    private final UserRepository userRepository;
    private final ParentStudentLinkRepository parentStudentLinkRepository;
    private final SubjectRepository subjectRepository;
    private final KnowledgeNodeRepository knowledgeNodeRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;
    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final ExamAnswerRepository examAnswerRepository;
    private final StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;
    private final CourseFileValidator courseFileValidator;
    private final CourseObjectStorage courseObjectStorage;
    private final ObjectMapper objectMapper;

    private record ActorContext(User currentUser, boolean isParent, boolean isStudent, User targetStudent) {}

    // ==================== Public Service Methods ====================

    // resource - [GET /api/roadmap/parent-practices/tags] | UI: /roadmap (Modal giao bài - tìm kiếm tag kiến thức theo môn)
    // Lấy danh sách đơn vị kiến thức của môn học (bỏ qua node chương) để phụ huynh gắn tag cho bài luyện tập
    @Override
    @Transactional(readOnly = true)
    public List<ParentPracticeDTO.TagOption> listSubjectTags(Long subjectId) {
        if (subjectId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu môn học.");
        }
        return knowledgeNodeRepository
            .findAllWithSubjectBySubjectId(subjectId)
            .stream()
            .filter(n -> n.getType() == null || !"CHAPTER".equalsIgnoreCase(n.getType()))
            .sorted(
                Comparator.comparing((KnowledgeNode n) -> n.getGrade() != null ? n.getGrade().getLevel() : 99)
                    .thenComparing(n -> n.getSemester() != null && n.getSemester() == 2 ? 2 : 1)
                    .thenComparing(n -> n.getOrderIndex() != null ? n.getOrderIndex() : 9999)
                    .thenComparing(KnowledgeNode::getId)
            )
            // Gọi helper ánh xạ từng KnowledgeNode sang DTO TagOption gọn nhẹ
            .map(ParentPracticeHelper::toTagOption)
            .toList();
    }

    // resource - [GET /api/roadmap/parent-practices/question-bank] | UI: /roadmap (Modal giao bài - tab Ngân hàng câu hỏi)
    // Tìm câu hỏi trắc nghiệm từ ngân hàng câu hỏi theo tag kiến thức, độ khó, từ khóa và keyset cursor (id < lastId)
    @Override
    @Transactional(readOnly = true)
    public ParentPracticeDTO.BankQuestionPage searchQuestionBank(
        Long subjectId,
        List<Long> nodeIds,
        String difficultyTier,
        String keyword,
        Long lastId,
        Integer size
    ) {
        // Xác thực người dùng hiện tại trước khi truy vấn ngân hàng câu hỏi
        requireCurrentUser();
        Set<Long> cleanNodeIds = ParentPracticeHelper.sanitizeIds(nodeIds);
        // xử lý scroll questionbank trong modal parent tạo câu hỏi
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, 50);
        Long cursorId = lastId != null && lastId > 0 ? lastId : null;
        String tierFilter =
            difficultyTier == null || difficultyTier.isBlank() || "ALL".equalsIgnoreCase(difficultyTier)
                ? null
                : difficultyTier.trim().toUpperCase(Locale.ROOT);
        String keywordPattern = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
        PageRequest pageReq = PageRequest.of(0, pageSize + 1);

        List<Question> rawQuestions;
        if (!cleanNodeIds.isEmpty()) {
            rawQuestions = questionRepository.findMcqQuestionsByKnowledgeNodeIds(
                cleanNodeIds,
                cursorId,
                tierFilter,
                keywordPattern,
                pageReq
            );
        } else if (subjectId != null) {
            rawQuestions = questionRepository.findMcqQuestionsBySubjectId(subjectId, cursorId, tierFilter, keywordPattern, pageReq);
        } else {
            return ParentPracticeDTO.BankQuestionPage.builder().items(List.of()).nextCursor(null).hasMore(false).build();
        }

        if (rawQuestions.isEmpty()) {
            return ParentPracticeDTO.BankQuestionPage.builder().items(List.of()).nextCursor(null).hasMore(false).build();
        }

        boolean hasMore = rawQuestions.size() > pageSize;
        List<Question> slice = hasMore ? rawQuestions.subList(0, pageSize) : rawQuestions;
        Long nextCursor = slice.get(slice.size() - 1).getId();

        List<Long> qIds = slice.stream().map(Question::getId).toList();
        // Tải hàng loạt danh sách đáp án và tag kiến thức để tránh N+1 query
        Map<Long, List<QuestionOption>> optionsByQ = loadOptionsByQuestionIds(qIds);
        Map<Long, List<KnowledgeNode>> nodesByQ = loadNodesByQuestionIds(qIds);

        // Khử trùng theo chữ ký (nội dung + bộ đáp án đã sắp xếp), gom các câu giống hệt nhau thành 1 nhóm
        Map<String, List<Question>> groupedByFp = new LinkedHashMap<>();
        List<Long> validSliceIds = new ArrayList<>();
        for (Question q : slice) {
            List<QuestionOption> opts = optionsByQ.getOrDefault(q.getId(), List.of());
            if (opts.size() < 2) continue;
            validSliceIds.add(q.getId());
            String fp = ParentPracticeHelper.buildQuestionFingerprint(q.getContent(), opts);
            groupedByFp.computeIfAbsent(fp, k -> new ArrayList<>()).add(q);
        }

        // Tải trước câu hỏi tương tự của cả nhóm trùng trong 1 query để tính similarCount chính xác
        Map<Long, List<Question>> similarsByParentId = new HashMap<>();
        Map<Long, List<QuestionOption>> similarOptsById = Map.of();
        if (!validSliceIds.isEmpty()) {
            List<Question> allSimilars = questionRepository.findByPreviousQuestionIdInAndIsDeletedFalseOrderByCreatedAtAsc(validSliceIds);
            if (!allSimilars.isEmpty()) {
                List<Long> simIds = allSimilars.stream().map(Question::getId).toList();
                similarOptsById = loadOptionsByQuestionIds(simIds);
                for (Question sq : allSimilars) {
                    if (sq.getPreviousQuestion() != null && sq.getPreviousQuestion().getId() != null) {
                        similarsByParentId.computeIfAbsent(sq.getPreviousQuestion().getId(), k -> new ArrayList<>()).add(sq);
                    }
                }
            }
        }

        List<ParentPracticeDTO.BankQuestionItem> result = new ArrayList<>(groupedByFp.size());
        for (List<Question> group : groupedByFp.values()) {
            Question rep = group.get(0);
            List<Long> groupIds = group.stream().map(Question::getId).toList();
            Set<String> seenSimFp = new HashSet<>();
            for (Long gId : groupIds) {
                for (Question sq : similarsByParentId.getOrDefault(gId, List.of())) {
                    List<QuestionOption> sOpts = similarOptsById.getOrDefault(sq.getId(), List.of());
                    if (sOpts.size() < 2) continue;
                    seenSimFp.add(ParentPracticeHelper.buildQuestionFingerprint(sq.getContent(), sOpts));
                }
            }
            result.add(
                buildBankQuestionItem(
                    rep,
                    optionsByQ.getOrDefault(rep.getId(), List.of()),
                    nodesByQ.getOrDefault(rep.getId(), List.of()),
                    groupIds,
                    seenSimFp.size()
                )
            );
        }
        return ParentPracticeDTO.BankQuestionPage.builder().items(result).nextCursor(nextCursor).hasMore(hasMore).build();
    }

    // resource - [GET /api/roadmap/parent-practices/question-bank/similar] | UI: /roadmap (Modal giao bài - nút Xem câu tương tự)
    // Lấy danh sách câu hỏi tương tự (đã khử trùng) thuộc một nhóm câu hỏi gốc
    @Override
    @Transactional(readOnly = true)
    public List<ParentPracticeDTO.BankQuestionItem> getSimilarQuestions(List<Long> parentQuestionIds) {
        requireCurrentUser();
        Set<Long> cleanIds = ParentPracticeHelper.sanitizeIds(parentQuestionIds);
        if (cleanIds.isEmpty()) return List.of();

        List<Question> similars = questionRepository.findByPreviousQuestionIdInAndIsDeletedFalseOrderByCreatedAtAsc(cleanIds);
        if (similars.isEmpty()) return List.of();

        List<Long> simIds = similars.stream().map(Question::getId).toList();
        Map<Long, List<QuestionOption>> optionsByQ = loadOptionsByQuestionIds(simIds);
        Map<Long, List<KnowledgeNode>> nodesByQ = loadNodesByQuestionIds(simIds);

        Set<String> seenFp = new HashSet<>();
        List<ParentPracticeDTO.BankQuestionItem> result = new ArrayList<>();
        for (Question sq : similars) {
            List<QuestionOption> opts = optionsByQ.getOrDefault(sq.getId(), List.of());
            if (opts.size() < 2) continue;
            String fp = ParentPracticeHelper.buildQuestionFingerprint(sq.getContent(), opts);
            if (!seenFp.add(fp)) continue;

            result.add(buildBankQuestionItem(sq, opts, nodesByQ.getOrDefault(sq.getId(), List.of()), List.of(sq.getId()), 0));
        }
        return result;
    }

    private ParentPracticeDTO.BankQuestionItem buildBankQuestionItem(
        Question q,
        List<QuestionOption> opts,
        List<KnowledgeNode> nodes,
        List<Long> groupQuestionIds,
        int similarCount
    ) {
        DifficultyTier tier = PracticeMasteryCalculator.resolveDifficultyTier(q.getDifficulty());
        return ParentPracticeDTO.BankQuestionItem.builder()
            .id(q.getId())
            .content(ParentPracticeHelper.resolveCloudImageContent(q.getContent(), courseObjectStorage))
            .difficulty(q.getDifficulty())
            .difficultyTier(tier.name())
            .tags(nodes.stream().map(ParentPracticeHelper::toTagOption).toList())
            .options(
                opts
                    .stream()
                    .map(o -> ParentPracticeHelper.toOptionView(o, true))
                    .toList()
            )
            .groupQuestionIds(groupQuestionIds)
            .similarCount(similarCount)
            .build();
    }

    // resource - [POST /api/roadmap/parent-practices/images] | UI: /roadmap (Modal giao bài - tải ảnh câu hỏi lên cloud R2)
    // Xác thực tệp ảnh (tối đa 5MB), tải lên Cloudflare R2 và trả về URL lưu DB cùng presigned URL xem trước
    @Override
    public ParentPracticeDTO.UploadedImageResponse uploadQuestionImage(MultipartFile file) {
        ActorContext ctx = resolveActorContext(null);
        if (!ctx.isParent()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ tài khoản phụ huynh mới được tải ảnh câu hỏi.");
        }
        if (file != null && file.getSize() > 5 * 1024 * 1024L) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh câu hỏi không được vượt quá 5 MB.");
        }
        try (var validated = courseFileValidator.validate(file, CourseFileValidator.Kind.THUMBNAIL)) {
            var uploaded = courseObjectStorage.uploadParentQuestionImage(
                ctx.currentUser().getId(),
                validated.path(),
                validated.name(),
                validated.mimeType()
            );
            String previewUrl = courseObjectStorage.access(uploaded.url(), uploaded.fileName(), false).url();
            return ParentPracticeDTO.UploadedImageResponse.builder()
                .storageUrl(uploaded.url())
                .previewUrl(previewUrl)
                .fileName(uploaded.fileName())
                .build();
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể xử lý ảnh câu hỏi.", failure);
        }
    }

    // resource - [POST /api/roadmap/parent-practices] | UI: /roadmap (Modal giao bài - lưu đề luyện tập cho con)
    // Tạo đề luyện tập trắc nghiệm (PARENT_PRACTICE) từ ngân hàng câu hỏi hoặc câu hỏi tự tạo và gán cho học sinh
    @Override
    public ParentPracticeDTO.PracticeSummary createParentPractice(ParentPracticeDTO.CreatePracticeRequest req) {
        // Kiểm tra quyền phụ huynh và quan hệ liên kết với học sinh được giao bài
        ActorContext ctx = resolveActorContext(req.getStudentId());
        if (!ctx.isParent()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ tài khoản phụ huynh mới được giao bài tập cho con.");
        }

        Subject subject = subjectRepository
            .findById(req.getSubjectId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không tìm thấy môn học."));

        Set<Long> selectedNodeIds = ParentPracticeHelper.sanitizeIds(req.getKnowledgeNodeIds());
        if (selectedNodeIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất 1 đơn vị kiến thức cho bài tập.");
        }
        Map<Long, KnowledgeNode> selectedNodesMap = resolveRequiredNodes(req.getKnowledgeNodeIds());
        Instant now = Instant.now();
        List<Question> orderedQuestions = resolveOrderedQuestions(req, ctx.currentUser(), subject, selectedNodesMap, now);

        int duration = req.getDurationMinutes() != null ? req.getDurationMinutes() : Math.max(15, orderedQuestions.size() * 2);
        String focus = ParentPracticeHelper.normalizeFocusType(req.getFocusType());
        String configJson = ParentPracticeHelper.writePracticeConfig(
            objectMapper,
            new PracticeConfig(subject.getId(), focus, List.copyOf(selectedNodesMap.keySet()))
        );

        Exam exam = new Exam()
            .title(req.getTitle().trim())
            .durationMinutes(duration)
            .passScore(DEFAULT_PASS_SCORE)
            .shuffleQuestions(false)
            .status(RecordStatus.ACTIVE)
            .isDeleted(false)
            .opensAt(now)
            .closesAt(req.getClosesAt())
            .resultReleaseMode("IMMEDIATE")
            .answerReleaseMode("IMMEDIATE")
            .version(1L)
            .createdAt(now)
            .assessmentType(ASSESSMENT_TYPE_PARENT_PRACTICE)
            .assessmentConfig(configJson)
            .securityConfig("{}")
            .createdBy(ctx.currentUser())
            .assignedStudent(ctx.targetStudent());

        Exam savedExam = examRepository.save(exam);
        saveExamQuestions(savedExam, orderedQuestions);

        // Đóng gói thông tin tóm tắt bài tập vừa tạo trả về cho giao diện
        return buildSummaries(List.of(savedExam), ctx.targetStudent()).get(0);
    }

    // resource - [GET /api/roadmap/parent-practices/{examId}/edit] | UI: /roadmap (Nạp dữ liệu đề đã giao vào Modal sửa đề)
    // Lấy đầy đủ tag kiến thức, câu hỏi ngân hàng và câu hỏi thủ công (kèm ảnh & câu tương tự) để phụ huynh chỉnh sửa
    @Override
    @Transactional(readOnly = true)
    public ParentPracticeDTO.EditPracticeResponse getPracticeForEdit(Long examId) {
        Exam exam = requireOwnedParentPracticeExam(examId);
        PracticeConfig cfg = ParentPracticeHelper.parsePracticeConfig(objectMapper, exam.getAssessmentConfig());
        boolean locked = examAttemptRepository.existsByExamId(exam.getId());

        List<ParentPracticeDTO.TagOption> tags = cfg.knowledgeNodeIds().isEmpty()
            ? List.of()
            : knowledgeNodeRepository.findAllById(cfg.knowledgeNodeIds()).stream().map(ParentPracticeHelper::toTagOption).toList();

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        List<Long> qIds = examQuestions
            .stream()
            .map(eq -> eq.getQuestion().getId())
            .toList();
        Map<Long, List<QuestionOption>> optionsByQ = loadOptionsByQuestionIds(qIds);
        Map<Long, List<KnowledgeNode>> nodesByQ = loadNodesByQuestionIds(qIds);

        List<Long> manualIds = examQuestions
            .stream()
            .map(ExamQuestion::getQuestion)
            .filter(q -> "PARENT".equalsIgnoreCase(q.getSourceType()))
            .map(Question::getId)
            .toList();
        Map<Long, List<Question>> similarsByParent = new HashMap<>();
        Map<Long, List<QuestionOption>> similarOptsById = Map.of();
        if (!manualIds.isEmpty()) {
            List<Question> similars = questionRepository.findByPreviousQuestionIdInAndIsDeletedFalseOrderByCreatedAtAsc(manualIds);
            if (!similars.isEmpty()) {
                similarOptsById = loadOptionsByQuestionIds(similars.stream().map(Question::getId).toList());
                for (Question sq : similars) {
                    if (sq.getPreviousQuestion() != null) {
                        similarsByParent.computeIfAbsent(sq.getPreviousQuestion().getId(), k -> new ArrayList<>()).add(sq);
                    }
                }
            }
        }

        List<ParentPracticeDTO.BankQuestionItem> bankQuestions = new ArrayList<>();
        List<ParentPracticeDTO.EditManualQuestionView> manualQuestions = new ArrayList<>();

        for (ExamQuestion eq : examQuestions) {
            Question q = eq.getQuestion();
            List<QuestionOption> opts = optionsByQ.getOrDefault(q.getId(), List.of());
            if ("PARENT".equalsIgnoreCase(q.getSourceType())) {
                List<ParentPracticeDTO.EditManualQuestionView> simViews = new ArrayList<>();
                for (Question sq : similarsByParent.getOrDefault(q.getId(), List.of())) {
                    simViews.add(toEditManualQuestionView(sq, similarOptsById.getOrDefault(sq.getId(), List.of()), List.of()));
                }
                manualQuestions.add(toEditManualQuestionView(q, opts, simViews));
            } else {
                bankQuestions.add(buildBankQuestionItem(q, opts, nodesByQ.getOrDefault(q.getId(), List.of()), List.of(q.getId()), 0));
            }
        }

        return ParentPracticeDTO.EditPracticeResponse.builder()
            .examId(exam.getId())
            .studentId(exam.getAssignedStudent().getId())
            .subjectId(cfg.subjectId())
            .title(exam.getTitle())
            .focusType(cfg.focusType())
            .durationMinutes(exam.getDurationMinutes())
            .closesAt(exam.getClosesAt())
            .locked(locked)
            .tags(tags)
            .bankQuestions(bankQuestions)
            .manualQuestions(manualQuestions)
            .build();
    }

    // resource - [PUT /api/roadmap/parent-practices/{examId}] | UI: /roadmap (Lưu chỉnh sửa bài luyện tập đã giao)
    // Cập nhật tiêu đề, thời lượng, tag kiến thức và danh sách câu hỏi khi học sinh chưa bắt đầu làm bài
    @Override
    public ParentPracticeDTO.PracticeSummary updateParentPractice(Long examId, ParentPracticeDTO.CreatePracticeRequest req) {
        Exam exam = requireOwnedParentPracticeExam(examId);
        if (examAttemptRepository.existsByExamId(exam.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Học sinh đã làm bài tập này nên không thể chỉnh sửa đề.");
        }

        ActorContext ctx = resolveActorContext(exam.getAssignedStudent().getId());
        Subject subject = subjectRepository
            .findById(req.getSubjectId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không tìm thấy môn học."));

        Map<Long, KnowledgeNode> selectedNodesMap = resolveRequiredNodes(req.getKnowledgeNodeIds());
        Instant now = Instant.now();
        List<Question> orderedQuestions = resolveOrderedQuestions(req, ctx.currentUser(), subject, selectedNodesMap, now);

        int duration = req.getDurationMinutes() != null ? req.getDurationMinutes() : Math.max(15, orderedQuestions.size() * 2);
        String focus = ParentPracticeHelper.normalizeFocusType(req.getFocusType());
        String configJson = ParentPracticeHelper.writePracticeConfig(
            objectMapper,
            new PracticeConfig(subject.getId(), focus, List.copyOf(selectedNodesMap.keySet()))
        );

        exam.setTitle(req.getTitle().trim());
        exam.setDurationMinutes(duration);
        exam.setClosesAt(req.getClosesAt());
        exam.setAssessmentConfig(configJson);
        exam.setVersion(exam.getVersion() != null ? exam.getVersion() + 1 : 1L);
        Exam savedExam = examRepository.save(exam);

        examQuestionRepository.deleteByExamId(savedExam.getId());
        saveExamQuestions(savedExam, orderedQuestions);

        return buildSummaries(List.of(savedExam), ctx.targetStudent()).get(0);
    }

    private Map<Long, KnowledgeNode> resolveRequiredNodes(List<Long> nodeIds) {
        Set<Long> selectedNodeIds = ParentPracticeHelper.sanitizeIds(nodeIds);
        if (selectedNodeIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất 1 đơn vị kiến thức cho bài tập.");
        }
        Map<Long, KnowledgeNode> selectedNodesMap = knowledgeNodeRepository
            .findAllById(selectedNodeIds)
            .stream()
            .collect(Collectors.toMap(KnowledgeNode::getId, n -> n, (a, b) -> a, LinkedHashMap::new));
        if (selectedNodesMap.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không tìm thấy đơn vị kiến thức hợp lệ.");
        }
        return selectedNodesMap;
    }

    private List<Question> resolveOrderedQuestions(
        ParentPracticeDTO.CreatePracticeRequest req,
        User creator,
        Subject subject,
        Map<Long, KnowledgeNode> selectedNodesMap,
        Instant now
    ) {
        List<Question> orderedQuestions = new ArrayList<>();
        Set<Long> seenQuestionIds = new LinkedHashSet<>();

        Set<Long> bankIds = ParentPracticeHelper.sanitizeIds(req.getBankQuestionIds());
        if (!bankIds.isEmpty()) {
            Map<Long, Question> found = questionRepository
                .findAllById(bankIds)
                .stream()
                .filter(q -> !Boolean.TRUE.equals(q.getIsDeleted()))
                .collect(Collectors.toMap(Question::getId, q -> q));
            for (Long qId : bankIds) {
                Question q = found.get(qId);
                if (q != null && seenQuestionIds.add(q.getId())) {
                    orderedQuestions.add(q);
                }
            }
        }

        if (req.getManualQuestions() != null) {
            for (ParentPracticeDTO.ManualQuestionInput mq : req.getManualQuestions()) {
                Question savedQ = createManualMcqQuestion(mq, creator, subject, selectedNodesMap.values(), null, now);
                orderedQuestions.add(savedQ);
            }
        }

        if (orderedQuestions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn hoặc tạo ít nhất 1 câu hỏi trắc nghiệm.");
        }
        ensureQuestionsLinkedToNodes(orderedQuestions, selectedNodesMap.values());
        return orderedQuestions;
    }

    private void saveExamQuestions(Exam exam, List<Question> orderedQuestions) {
        for (int i = 0; i < orderedQuestions.size(); i++) {
            ExamQuestion eq = new ExamQuestion()
                .exam(exam)
                .question(orderedQuestions.get(i))
                .orderIndex(i + 1)
                .score(QUESTION_SCORE);
            examQuestionRepository.save(eq);
        }
    }

    private Exam requireOwnedParentPracticeExam(Long examId) {
        Exam exam = requireParentPracticeExam(examId);
        User current = requireCurrentUser();
        if (exam.getCreatedBy() == null || !Objects.equals(exam.getCreatedBy().getId(), current.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền chỉnh sửa bài tập này.");
        }
        return exam;
    }

    private ParentPracticeDTO.EditManualQuestionView toEditManualQuestionView(
        Question q,
        List<QuestionOption> opts,
        List<ParentPracticeDTO.EditManualQuestionView> similarViews
    ) {
        ParentPracticeHelper.ExtractedQuestionContent extracted = ParentPracticeHelper.extractCloudImageContent(
            q.getContent(),
            courseObjectStorage
        );
        return ParentPracticeDTO.EditManualQuestionView.builder()
            .text(extracted.text())
            .image(extracted.image())
            .difficulty(q.getDifficulty() != null ? q.getDifficulty() : 2)
            .explanation(q.getExplanation())
            .options(
                opts
                    .stream()
                    .map(o ->
                        ParentPracticeDTO.ManualOptionInput.builder()
                            .content(o.getContent())
                            .correct(Boolean.TRUE.equals(o.getIsCorrect()))
                            .build()
                    )
                    .toList()
            )
            .similarQuestions(similarViews)
            .build();
    }

    // resource - [GET /api/roadmap/parent-practices] | UI: /roadmap (Khung danh sách bài tập phụ huynh giao)
    // Lấy danh sách bài tập luyện tập phụ huynh đã giao cho học sinh theo môn học
    @Override
    @Transactional(readOnly = true)
    public List<ParentPracticeDTO.PracticeSummary> listPractices(Long requestedStudentId, Long subjectId) {
        ActorContext ctx = resolveActorContext(requestedStudentId);
        List<Exam> exams = examRepository.findParentPracticesByStudentId(ctx.targetStudent().getId());
        if (exams.isEmpty()) return List.of();

        List<Exam> filtered =
            subjectId == null
                ? exams
                : exams
                      .stream()
                      .filter(e ->
                          Objects.equals(
                              ParentPracticeHelper.parsePracticeConfig(objectMapper, e.getAssessmentConfig()).subjectId(),
                              subjectId
                          )
                      )
                      .toList();

        return buildSummaries(filtered, ctx.targetStudent());
    }

    // resource - [GET /api/roadmap/parent-practices/{examId}] | UI: /roadmap (Modal làm bài / xem kết quả bài tập)
    // Lấy chi tiết câu hỏi của bài luyện tập (chế độ QUIZ ẩn đáp án đúng cho học sinh, RESULT hiện đáp án & bài làm)
    @Override
    @Transactional(readOnly = true)
    public ParentPracticeDTO.PracticeDetailResponse getPracticeDetail(Long examId, String mode) {
        // Kiểm tra đề hợp lệ thuộc loại PARENT_PRACTICE và quyền truy cập của học sinh/phụ huynh
        Exam exam = requireParentPracticeExam(examId);
        User student = exam.getAssignedStudent();
        ActorContext ctx = resolveActorContext(student.getId());

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        List<Long> qIds = examQuestions
            .stream()
            .map(eq -> eq.getQuestion().getId())
            .toList();
        Map<Long, List<QuestionOption>> optionsByQ = loadOptionsByQuestionIds(qIds);

        List<ExamAttempt> attempts = examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(exam.getId(), student.getId());
        ExamAttempt latestSubmitted = attempts
            .stream()
            .filter(a -> "SUBMITTED".equalsIgnoreCase(a.getStatus()) || a.getScore() != null)
            .findFirst()
            .orElse(null);

        boolean wantsResult = "RESULT".equalsIgnoreCase(mode);
        boolean revealAnswers = ctx.isParent() || (wantsResult && latestSubmitted != null);

        Map<Long, ExamAnswer> answerByQ = new HashMap<>();
        if (latestSubmitted != null && (ctx.isParent() || wantsResult)) {
            for (ExamAnswer ans : examAnswerRepository.findByAttemptId(latestSubmitted.getId())) {
                if (ans.getQuestion() != null) {
                    answerByQ.put(ans.getQuestion().getId(), ans);
                }
            }
        }

        List<ParentPracticeDTO.PracticeQuestionView> questionViews = new ArrayList<>();
        for (ExamQuestion eq : examQuestions) {
            Question q = eq.getQuestion();
            ExamAnswer ans = answerByQ.get(q.getId());
            List<ParentPracticeDTO.OptionView> opts = optionsByQ
                .getOrDefault(q.getId(), List.of())
                .stream()
                .map(o -> ParentPracticeHelper.toOptionView(o, revealAnswers))
                .toList();

            questionViews.add(
                ParentPracticeDTO.PracticeQuestionView.builder()
                    .questionId(q.getId())
                    .orderIndex(eq.getOrderIndex())
                    .content(ParentPracticeHelper.resolveCloudImageContent(q.getContent(), courseObjectStorage))
                    .difficulty(q.getDifficulty())
                    .explanation(revealAnswers ? q.getExplanation() : null)
                    .options(opts)
                    .selectedOptionId(ans != null && ans.getOption() != null ? ans.getOption().getId() : null)
                    .isCorrect(revealAnswers && ans != null ? ans.getIsCorrect() : null)
                    .build()
            );
        }

        ParentPracticeDTO.PracticeSummary summary = buildSummaries(List.of(exam), student).get(0);
        return ParentPracticeDTO.PracticeDetailResponse.builder()
            .summary(summary)
            .hasAttempt(latestSubmitted != null)
            .revealAnswers(revealAnswers)
            .questions(questionViews)
            .build();
    }

    // resource - [POST /api/roadmap/parent-practices/{examId}/submit] | UI: /roadmap (Nút Nộp bài & Xem điểm)
    // Chấm điểm tự động bài làm của học sinh, lưu ExamAttempt/ExamAnswer và đồng bộ lại % thành thạo lên Roadmap
    @Override
    public ParentPracticeDTO.PracticeDetailResponse submitPractice(Long examId, ParentPracticeDTO.SubmitPracticeRequest req) {
        Exam exam = requireParentPracticeExam(examId);
        User current = requireCurrentUser();
        if (!Objects.equals(exam.getAssignedStudent().getId(), current.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ học sinh được giao bài mới có thể nộp bài tập này.");
        }

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByOrderIndexAsc(exam.getId());
        if (examQuestions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài tập chưa có câu hỏi.");
        }

        List<Long> qIds = examQuestions
            .stream()
            .map(eq -> eq.getQuestion().getId())
            .toList();
        Map<Long, List<QuestionOption>> optionsByQ = loadOptionsByQuestionIds(qIds);

        Map<Long, Long> selectedByQuestionId = new HashMap<>();
        if (req.getAnswers() != null) {
            for (ParentPracticeDTO.AnswerInput a : req.getAnswers()) {
                if (a.getQuestionId() != null && a.getOptionId() != null) {
                    selectedByQuestionId.put(a.getQuestionId(), a.getOptionId());
                }
            }
        }

        Instant now = Instant.now();
        int durationMins = exam.getDurationMinutes() != null ? exam.getDurationMinutes() : 30;
        ExamAttempt attempt = new ExamAttempt()
            .exam(exam)
            .student(current)
            .startTime(now)
            .endTime(now)
            .submittedAt(now)
            .lastSavedAt(now)
            .deadlineAt(now.plus(Duration.ofMinutes(durationMins)))
            .status("SUBMITTED")
            .monitoringStatus("NONE")
            .rowVersion(1L);
        attempt = examAttemptRepository.save(attempt);

        int correctCount = 0;
        List<ExamAnswer> savedAnswers = new ArrayList<>();

        for (ExamQuestion eq : examQuestions) {
            Question q = eq.getQuestion();
            Long chosenOptionId = selectedByQuestionId.get(q.getId());
            List<QuestionOption> opts = optionsByQ.getOrDefault(q.getId(), List.of());
            QuestionOption chosenOption = opts
                .stream()
                .filter(o -> Objects.equals(o.getId(), chosenOptionId))
                .findFirst()
                .orElse(null);

            boolean isCorrect = chosenOption != null && Boolean.TRUE.equals(chosenOption.getIsCorrect());
            if (isCorrect) correctCount++;

            ExamAnswer ans = new ExamAnswer()
                .attempt(attempt)
                .question(q)
                .option(chosenOption)
                .isCorrect(isCorrect)
                .score(isCorrect ? eq.getScore() : BigDecimal.ZERO)
                .updatedAt(now)
                .rowVersion(1L);
            savedAnswers.add(examAnswerRepository.save(ans));
        }

        BigDecimal scorePercent = BigDecimal.valueOf(correctCount)
            .multiply(PracticeMasteryCalculator.HUNDRED)
            .divide(BigDecimal.valueOf(examQuestions.size()), 2, RoundingMode.HALF_UP);
        attempt.setScore(scorePercent);
        examAttemptRepository.save(attempt);

        // Tính lại mức độ hiểu (50/35/15 + Bayes) cho các tag kiến thức bị ảnh hưởng và lưu vào StudentKnowledgeProgress
        syncStudentKnowledgeProgress(current, qIds, savedAnswers, now);

        return getPracticeDetail(examId, "RESULT");
    }

    // ==================== Private Persistence & Context Helpers ====================

    // Tạo câu hỏi trắc nghiệm thủ công (và các câu tương tự đi kèm nếu có) và gắn liên kết tới các tag kiến thức đã chọn
    private Question createManualMcqQuestion(
        ParentPracticeDTO.ManualQuestionInput input,
        User creator,
        Subject subject,
        Collection<KnowledgeNode> linkedNodes,
        Question previousQuestion,
        Instant now
    ) {
        ParentPracticeHelper.validateNoInlineBase64Image(input.getContent());
        long correctCount = input.getOptions().stream().filter(ParentPracticeDTO.ManualOptionInput::isCorrect).count();
        if (correctCount == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mỗi câu hỏi tự tạo cần chọn ít nhất 1 đáp án đúng.");
        }

        int diff = input.getDifficulty() != null ? input.getDifficulty() : 2;
        Question q = new Question()
            .content(input.getContent().trim())
            .type("MCQ")
            .difficulty(diff)
            .explanation(input.getExplanation() != null ? input.getExplanation().trim() : null)
            .isDeleted(false)
            .sourceType("PARENT")
            .visibility("PRIVATE")
            .version(1L)
            .createdAt(now)
            .updatedAt(now)
            .createdBy(creator)
            .subject(subject)
            .previousQuestion(previousQuestion);
        Question savedQ = questionRepository.save(q);

        for (int i = 0; i < input.getOptions().size(); i++) {
            ParentPracticeDTO.ManualOptionInput opt = input.getOptions().get(i);
            QuestionOption qo = new QuestionOption()
                .question(savedQ)
                .content(opt.getContent().trim())
                .isCorrect(opt.isCorrect())
                .orderIndex(i);
            questionOptionRepository.save(qo);
        }

        for (KnowledgeNode node : linkedNodes) {
            questionKnowledgeLinkRepository.save(new QuestionKnowledgeLink().question(savedQ).knowledgeNode(node).weight(BigDecimal.ONE));
        }

        if (previousQuestion == null && input.getSimilarQuestions() != null && !input.getSimilarQuestions().isEmpty()) {
            for (ParentPracticeDTO.ManualQuestionInput sim : input.getSimilarQuestions()) {
                createManualMcqQuestion(sim, creator, subject, linkedNodes, savedQ, now);
            }
        }
        return savedQ;
    }

    // Gắn bổ sung tag kiến thức của đề vào các câu hỏi ngân hàng chưa có liên kết tag
    private void ensureQuestionsLinkedToNodes(List<Question> questions, Collection<KnowledgeNode> fallbackNodes) {
        if (questions.isEmpty() || fallbackNodes.isEmpty()) return;
        List<Long> qIds = questions.stream().map(Question::getId).toList();
        Set<Long> alreadyLinkedQuestionIds = questionKnowledgeLinkRepository
            .findByQuestionIdInWithNode(qIds)
            .stream()
            .map(l -> l.getQuestion().getId())
            .collect(Collectors.toSet());

        for (Question q : questions) {
            if (!alreadyLinkedQuestionIds.contains(q.getId())) {
                for (KnowledgeNode node : fallbackNodes) {
                    questionKnowledgeLinkRepository.save(
                        new QuestionKnowledgeLink().question(q).knowledgeNode(node).weight(BigDecimal.ONE)
                    );
                }
            }
        }
    }

    // Tính lại điểm mastery & Bayesian cho các node kiến thức liên quan sau khi học sinh nộp bài
    private void syncStudentKnowledgeProgress(User student, List<Long> questionIds, List<ExamAnswer> newAnswers, Instant now) {
        Map<Long, List<KnowledgeNode>> nodesByQ = loadNodesByQuestionIds(questionIds);
        Map<Long, KnowledgeNode> affectedNodes = new LinkedHashMap<>();
        for (List<KnowledgeNode> list : nodesByQ.values()) {
            for (KnowledgeNode kn : list) {
                affectedNodes.putIfAbsent(kn.getId(), kn);
            }
        }
        if (affectedNodes.isEmpty()) return;

        List<ExamAnswer> dbAnswers = examAnswerRepository.findGradedLearningAnswersByStudentId(student.getId());
        List<ExamAnswer> merged = PracticeMasteryCalculator.mergeAnswers(dbAnswers, newAnswers);
        List<EvaluatedCluster> clusters = PracticeMasteryCalculator.evaluateLatestClusters(merged, Map.of());

        Set<Long> allQIds = new LinkedHashSet<>();
        for (EvaluatedCluster c : clusters) {
            allQIds.addAll(c.answeredQuestionIds());
        }
        Map<Long, Set<Long>> qToNodeIds = new HashMap<>();
        for (QuestionKnowledgeLink link : questionKnowledgeLinkRepository.findByQuestionIdInWithNode(allQIds)) {
            if (link.getQuestion() != null && link.getKnowledgeNode() != null) {
                qToNodeIds.computeIfAbsent(link.getQuestion().getId(), k -> new LinkedHashSet<>()).add(link.getKnowledgeNode().getId());
            }
        }

        Map<Long, List<EvaluatedCluster>> clustersByNode = new HashMap<>();
        for (EvaluatedCluster c : clusters) {
            Set<Long> knIds = new LinkedHashSet<>();
            for (Long qId : c.answeredQuestionIds()) {
                knIds.addAll(qToNodeIds.getOrDefault(qId, Set.of()));
            }
            for (Long knId : knIds) {
                clustersByNode.computeIfAbsent(knId, k -> new ArrayList<>()).add(c);
            }
        }

        // lưu điểm tiến độ vào DB
        for (KnowledgeNode kn : affectedNodes.values()) {
            MasteryComputation comp = PracticeMasteryCalculator.computeTieredMastery(clustersByNode.getOrDefault(kn.getId(), List.of()));
            StudentKnowledgeProgress progress = studentKnowledgeProgressRepository
                .findFirstByStudentIdAndKnowledgeNodeId(student.getId(), kn.getId())
                .orElseGet(() -> {
                    StudentKnowledgeProgress p = new StudentKnowledgeProgress();
                    p.setStudent(student);
                    p.setKnowledgeNode(kn);
                    return p;
                });
            progress.setCalculationVersion(PracticeMasteryCalculator.CALCULATION_VERSION);
            progress.setMasteryScore(comp.masteryScore());
            progress.setBayesianMasteryScore(comp.bayesianMasteryScore());
            progress.setEvidenceCount(comp.totalClusters());
            progress.setUpdatedAt(now);
            studentKnowledgeProgressRepository.save(progress);
        }
    }

    // Tổng hợp danh sách PracticeSummary (số câu, số lượt làm, điểm gần nhất/cao nhất, tag kiến thức)
    private List<ParentPracticeDTO.PracticeSummary> buildSummaries(List<Exam> exams, User student) {
        if (exams.isEmpty()) return List.of();
        List<Long> examIds = exams.stream().map(Exam::getId).toList();

        Map<Long, Long> qCountByExam = examQuestionRepository
            .countCourseAssessmentQuestions(examIds)
            .stream()
            .collect(
                Collectors.toMap(
                    ExamQuestionRepository.AssessmentQuestionCount::getExamId,
                    ExamQuestionRepository.AssessmentQuestionCount::getQuestionCount
                )
            );

        Map<Long, List<ExamAttempt>> attemptsByExam = examAttemptRepository
            .findByExamIdInAndStudentIdOrderByStartTimeDesc(examIds, student.getId())
            .stream()
            .filter(a -> "SUBMITTED".equalsIgnoreCase(a.getStatus()) || a.getScore() != null)
            .collect(Collectors.groupingBy(a -> a.getExam().getId()));

        Map<Long, PracticeConfig> configByExam = new HashMap<>();
        Set<Long> allConfigNodeIds = new LinkedHashSet<>();
        for (Exam e : exams) {
            PracticeConfig cfg = ParentPracticeHelper.parsePracticeConfig(objectMapper, e.getAssessmentConfig());
            configByExam.put(e.getId(), cfg);
            allConfigNodeIds.addAll(cfg.knowledgeNodeIds());
        }

        Map<Long, KnowledgeNode> nodeMap = allConfigNodeIds.isEmpty()
            ? Map.of()
            : knowledgeNodeRepository
                  .findAllById(allConfigNodeIds)
                  .stream()
                  .collect(Collectors.toMap(KnowledgeNode::getId, n -> n));

        List<ParentPracticeDTO.PracticeSummary> list = new ArrayList<>();
        for (Exam e : exams) {
            PracticeConfig cfg = configByExam.get(e.getId());
            List<ExamAttempt> submitted = attemptsByExam.getOrDefault(e.getId(), List.of());
            ExamAttempt latest = submitted.isEmpty() ? null : submitted.get(0);
            BigDecimal best = submitted
                .stream()
                .map(ExamAttempt::getScore)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);

            List<ParentPracticeDTO.TagOption> tags = cfg
                .knowledgeNodeIds()
                .stream()
                .map(nodeMap::get)
                .filter(Objects::nonNull)
                .map(ParentPracticeHelper::toTagOption)
                .toList();

            list.add(
                ParentPracticeDTO.PracticeSummary.builder()
                    .examId(e.getId())
                    .title(e.getTitle())
                    .subjectId(cfg.subjectId())
                    .focusType(cfg.focusType())
                    .questionCount(qCountByExam.getOrDefault(e.getId(), 0L).intValue())
                    .durationMinutes(e.getDurationMinutes())
                    .createdAt(e.getCreatedAt())
                    .closesAt(e.getClosesAt())
                    .parentName(ParentPracticeHelper.displayName(e.getCreatedBy()))
                    .studentName(ParentPracticeHelper.displayName(student))
                    .tags(tags)
                    .attemptCount(submitted.size())
                    .latestScore(latest != null ? latest.getScore() : null)
                    .bestScore(best)
                    .latestSubmittedAt(latest != null ? latest.getSubmittedAt() : null)
                    .build()
            );
        }
        return list;
    }

    // Kiểm tra và lấy đề bài PARENT_PRACTICE hợp lệ theo examId
    private Exam requireParentPracticeExam(Long examId) {
        Exam exam = examRepository
            .findOneWithEagerRelationships(examId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài tập luyện tập."));
        if (Boolean.TRUE.equals(exam.getIsDeleted()) || !ASSESSMENT_TYPE_PARENT_PRACTICE.equals(exam.getAssessmentType())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài tập phụ huynh giao.");
        }
        if (exam.getAssignedStudent() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài tập chưa gắn học sinh.");
        }
        return exam;
    }

    // Lấy thông tin User đang đăng nhập hiện tại từ SecurityContext
    private User requireCurrentUser() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.")
        );
        return userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản."));
    }

    // Xác định ngữ cảnh người thao tác (phụ huynh hay học sinh) và kiểm tra quyền liên kết với học sinh mục tiêu
    private ActorContext resolveActorContext(Long requestedStudentId) {
        User current = requireCurrentUser();
        Set<String> roles = current
            .getAuthorities()
            .stream()
            .map(a -> a.getName())
            .collect(Collectors.toSet());
        boolean isStudent = roles.contains(AuthoritiesConstants.STUDENT);
        boolean isParent = roles.contains(AuthoritiesConstants.PARENT);

        if (isStudent && (requestedStudentId == null || Objects.equals(requestedStudentId, current.getId()))) {
            return new ActorContext(current, false, true, current);
        }

        if (isParent) {
            List<ParentStudentLink> links = parentStudentLinkRepository.findByParentIdWithStudent(current.getId());
            Map<Long, User> linkedChildren = new LinkedHashMap<>();
            for (ParentStudentLink link : links) {
                if ("LINKED".equals(link.getStatus()) && link.getRevokedAt() == null && link.getStudent() != null) {
                    linkedChildren.putIfAbsent(link.getStudent().getId(), link.getStudent());
                }
            }
            if (linkedChildren.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phụ huynh chưa liên kết tài khoản con.");
            }
            Long targetId = requestedStudentId != null ? requestedStudentId : linkedChildren.keySet().iterator().next();
            User child = linkedChildren.get(targetId);
            if (child == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập bài tập của học sinh này.");
            }
            return new ActorContext(current, true, false, child);
        }

        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này.");
    }

    // Tải danh sách lựa chọn đáp án theo tập ID câu hỏi
    private Map<Long, List<QuestionOption>> loadOptionsByQuestionIds(Collection<Long> qIds) {
        if (qIds == null || qIds.isEmpty()) return Map.of();
        return questionOptionRepository
            .findByQuestionIdInOrderByOrderIndexAsc(qIds)
            .stream()
            .collect(Collectors.groupingBy(o -> o.getQuestion().getId(), LinkedHashMap::new, Collectors.toList()));
    }

    // Tải danh sách tag kiến thức gắn với tập ID câu hỏi
    private Map<Long, List<KnowledgeNode>> loadNodesByQuestionIds(Collection<Long> qIds) {
        if (qIds == null || qIds.isEmpty()) return Map.of();
        Map<Long, List<KnowledgeNode>> map = new HashMap<>();
        for (QuestionKnowledgeLink l : questionKnowledgeLinkRepository.findByQuestionIdInWithNode(qIds)) {
            if (l.getQuestion() != null && l.getKnowledgeNode() != null) {
                map.computeIfAbsent(l.getQuestion().getId(), k -> new ArrayList<>()).add(l.getKnowledgeNode());
            }
        }
        return map;
    }
}
