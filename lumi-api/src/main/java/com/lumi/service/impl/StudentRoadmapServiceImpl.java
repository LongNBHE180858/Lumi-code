package com.lumi.service.impl;

import com.lumi.domain.Course;
import com.lumi.domain.ExamAnswer;
import com.lumi.domain.Grade;
import com.lumi.domain.KnowledgeEdge;
import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.Lesson;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.Question;
import com.lumi.domain.QuestionKnowledgeLink;
import com.lumi.domain.StudentKnowledgeProgress;
import com.lumi.domain.StudentRoadmapAnalysis;
import com.lumi.domain.Subject;
import com.lumi.domain.User;
import com.lumi.repository.CourseEnrollmentRepository;
import com.lumi.repository.ExamAnswerRepository;
import com.lumi.repository.GradeRepository;
import com.lumi.repository.KnowledgeEdgeRepository;
import com.lumi.repository.KnowledgeNodeRepository;
import com.lumi.repository.LessonRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.QuestionKnowledgeLinkRepository;
import com.lumi.repository.StudentKnowledgeProgressRepository;
import com.lumi.repository.StudentRoadmapAnalysisRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.KnowledgeGraphService;
import com.lumi.service.StudentRoadmapService;
import com.lumi.service.dto.KnowledgeGraphEdgeDTO;
import com.lumi.service.dto.StudentRoadmapDTO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true)
@PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'ROLE_PARENT')")
public class StudentRoadmapServiceImpl implements StudentRoadmapService {

    private static final Logger LOG = LoggerFactory.getLogger(StudentRoadmapServiceImpl.class);

    // config tính điểm câu hỏi Easy - Medium - Hardng
    private static final BigDecimal WEIGHT_EASY = BigDecimal.valueOf(50);
    private static final BigDecimal WEIGHT_MEDIUM = BigDecimal.valueOf(35);
    private static final BigDecimal WEIGHT_HARD = BigDecimal.valueOf(15);

    // config tính điểm câu hỏi chính và tương tự
    private static final BigDecimal FULL_CREDIT = new BigDecimal("1.00");
    private static final BigDecimal SIMILAR_RECOVERY_CREDIT = new BigDecimal("0.80");
    private static final BigDecimal ZERO_CREDIT = new BigDecimal("0.00");

    private static final BigDecimal BAYES_PRIOR_SAMPLES_M = BigDecimal.valueOf(5);
    private static final BigDecimal BAYES_PRIOR_MEAN_C = new BigDecimal("0.50");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MASTERY_THRESHOLD = BigDecimal.valueOf(80);
    private static final BigDecimal WEAK_THRESHOLD = BigDecimal.valueOf(70);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Pattern THINK_BLOCK_PATTERN = Pattern.compile("(?is)<think>.*?</think>");

    private static final String ROADMAP_AI_SYSTEM_PROMPT =
        "Bạn là chuyên gia cố vấn học tập cá nhân hóa của nền tảng giáo dục LUMI (Chương trình GDPT 2018 từ Lớp 1 đến Lớp 9).\n" +
        "Dựa trên hồ sơ năng lực thực tế của học sinh (đã tính theo trọng số Dễ 50% - Trung bình 35% - Khó 15%, làm mượt Bayes m=5, C=0.5 và quan hệ tiên quyết), " +
        "hãy phân tích điểm mạnh, nguyên nhân lỗ hổng kiến thức và lý do ưu tiên ôn tập cho từng bước.\n" +
        "Quy tắc bắt buộc:\n" +
        "1. Chỉ sử dụng đúng số liệu % và số câu trong dữ liệu đầu vào, tuyệt đối không tự bịa thêm con số hay tên bài học ngoài danh sách.\n" +
        "2. Phân biệt rõ bản chất lỗ hổng dựa trên phân bố Dễ/TB/Khó và độ tin cậy (số câu đã làm).\n" +
        "3. Chỉ trả về duy nhất 1 JSON object hợp lệ (không dùng markdown code fence), đúng cấu trúc:\n" +
        "{\"overallSummary\":\"...\",\"strengths\":[\"...\"],\"weaknesses\":[\"...\"],\"stepReasons\":[\"...\"]}\n" +
        "trong đó mảng stepReasons có đúng số phần tử và thứ tự tương ứng với candidateSteps.";

    private final UserRepository userRepository;
    private final ParentStudentLinkRepository parentStudentLinkRepository;
    private final SubjectRepository subjectRepository;
    private final GradeRepository gradeRepository;
    private final KnowledgeNodeRepository knowledgeNodeRepository;
    private final KnowledgeEdgeRepository knowledgeEdgeRepository;
    private final StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;
    private final ExamAnswerRepository examAnswerRepository;
    private final QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;
    private final LessonRepository lessonRepository;
    private final CourseEnrollmentRepository courseEnrollmentRepository;
    private final StudentRoadmapAnalysisRepository studentRoadmapAnalysisRepository;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    private final boolean aiEnabled;
    private final String aiBaseUrl;
    private final String aiApiKey;
    private final String aiModel;

    public StudentRoadmapServiceImpl(
        UserRepository userRepository,
        ParentStudentLinkRepository parentStudentLinkRepository,
        SubjectRepository subjectRepository,
        GradeRepository gradeRepository,
        KnowledgeNodeRepository knowledgeNodeRepository,
        KnowledgeEdgeRepository knowledgeEdgeRepository,
        StudentKnowledgeProgressRepository studentKnowledgeProgressRepository,
        ExamAnswerRepository examAnswerRepository,
        QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository,
        LessonRepository lessonRepository,
        CourseEnrollmentRepository courseEnrollmentRepository,
        KnowledgeGraphService knowledgeGraphService,
        ObjectMapper objectMapper,
        String aiBaseUrl,
        String aiApiKey,
        String aiModel
    ) {
        this(
            userRepository,
            parentStudentLinkRepository,
            subjectRepository,
            gradeRepository,
            knowledgeNodeRepository,
            knowledgeEdgeRepository,
            studentKnowledgeProgressRepository,
            examAnswerRepository,
            questionKnowledgeLinkRepository,
            lessonRepository,
            courseEnrollmentRepository,
            knowledgeGraphService,
            null,
            objectMapper,
            true,
            aiBaseUrl,
            aiApiKey,
            aiModel,
            180000
        );
    }

    @Autowired
    public StudentRoadmapServiceImpl(
        UserRepository userRepository,
        ParentStudentLinkRepository parentStudentLinkRepository,
        SubjectRepository subjectRepository,
        GradeRepository gradeRepository,
        KnowledgeNodeRepository knowledgeNodeRepository,
        KnowledgeEdgeRepository knowledgeEdgeRepository,
        StudentKnowledgeProgressRepository studentKnowledgeProgressRepository,
        ExamAnswerRepository examAnswerRepository,
        QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository,
        LessonRepository lessonRepository,
        CourseEnrollmentRepository courseEnrollmentRepository,
        KnowledgeGraphService knowledgeGraphService,
        StudentRoadmapAnalysisRepository studentRoadmapAnalysisRepository,
        ObjectMapper objectMapper,
        @Value("${lumi.ai.roadmap.enabled:true}") boolean aiEnabled,
        @Value("${lumi.ai.roadmap.base-url:${lumi.ai.summary.base-url:${spring.ai.openai.base-url:}}}") String aiBaseUrl,
        @Value(
            "${lumi.ai.roadmap.api-key:${lumi.ai.summary.api-key:${LUMI_AI_API_KEY:${GEMINI_API_KEY:${spring.ai.openai.api-key:disabled}}}}}"
        ) String aiApiKey,
        @Value("${lumi.ai.roadmap.model:qwen3-8b-roadmap}") String aiModel,
        @Value("${lumi.ai.roadmap.read-timeout-ms:180000}") int readTimeoutMs
    ) {
        this.userRepository = userRepository;
        this.parentStudentLinkRepository = parentStudentLinkRepository;
        this.subjectRepository = subjectRepository;
        this.gradeRepository = gradeRepository;
        this.knowledgeNodeRepository = knowledgeNodeRepository;
        this.knowledgeEdgeRepository = knowledgeEdgeRepository;
        this.studentKnowledgeProgressRepository = studentKnowledgeProgressRepository;
        this.examAnswerRepository = examAnswerRepository;
        this.questionKnowledgeLinkRepository = questionKnowledgeLinkRepository;
        this.lessonRepository = lessonRepository;
        this.courseEnrollmentRepository = courseEnrollmentRepository;
        this.studentRoadmapAnalysisRepository = studentRoadmapAnalysisRepository;
        this.objectMapper = objectMapper;
        this.aiEnabled = aiEnabled;
        this.aiBaseUrl = aiBaseUrl;
        this.aiApiKey = aiApiKey;
        this.aiModel = aiModel;

        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(10000);
        rf.setReadTimeout(Math.max(10000, readTimeoutMs));
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    private enum DifficultyTier {
        EASY,
        MEDIUM,
        HARD,
    }

    private static final class AttemptClusterBucket {

        final Long attemptId;
        boolean mainCorrect;
        boolean anySimilarCorrect;
        Instant latestAt = Instant.EPOCH;
        Lesson lesson;

        AttemptClusterBucket(Long attemptId) {
            this.attemptId = attemptId;
        }

        void record(ExamAnswer ans, boolean isSimilar) {
            boolean correct = Boolean.TRUE.equals(ans.getIsCorrect());
            if (isSimilar) {
                if (correct) this.anySimilarCorrect = true;
            } else if (correct) {
                this.mainCorrect = true;
            }
            Instant ts = ans.getUpdatedAt();
            if (ts == null && ans.getAttempt() != null) ts = ans.getAttempt().getStartTime();
            if (ts != null && ts.isAfter(this.latestAt)) this.latestAt = ts;
            if (this.lesson == null && ans.getAttempt() != null && ans.getAttempt().getExam() != null) {
                this.lesson = ans.getAttempt().getExam().getLesson();
            }
        }

        BigDecimal resolveCredit() {
            if (mainCorrect) return FULL_CREDIT;
            if (anySimilarCorrect) return SIMILAR_RECOVERY_CREDIT;
            return ZERO_CREDIT;
        }
    }

    private record EvaluatedCluster(
        Long rootQuestionId,
        Set<Long> answeredQuestionIds,
        DifficultyTier tier,
        BigDecimal credit,
        Lesson lesson
    ) {}

    private record DynamicNodeStats(
        BigDecimal masteryScore,
        BigDecimal bayesianMasteryScore,
        int totalClusters,
        int easyCount,
        int mediumCount,
        int hardCount,
        BigDecimal easyCredit,
        BigDecimal mediumCredit,
        BigDecimal hardCredit,
        String confidenceLevel
    ) {}

    private record ViewerContext(
        String viewerRole,
        User selectedStudentEntity,
        StudentRoadmapDTO.StudentOption selectedStudent,
        List<StudentRoadmapDTO.StudentOption> linkedStudents
    ) {}

    private record TagWithContext(
        StudentRoadmapDTO.KnowledgeTagItem tag,
        Long gradeId,
        int gradeLevel,
        int semester,
        String chapterTitle,
        Set<Long> chapterNodeIds
    ) {}

    private record ResolvedStepLesson(StudentRoadmapDTO.RelatedLessonItem item, String matchType, int relatedCourseCount) {}

    // ==================== Public Service Methods ====================

    // resource - [GET /api/roadmap/context] | UI: /roadmap (Thanh chọn học sinh & bộ lọc môn học)
    // Lấy ngữ cảnh ban đầu cho màn hình lộ trình học (vai trò người xem, danh sách học sinh, danh sách môn học)
    @Override
    public StudentRoadmapDTO.RoadmapContextResponse getRoadmapContext(Long requestedStudentId) {
        // Gọi hàm xác định ngữ cảnh người xem để lấy thông tin học sinh và danh sách liên kết
        ViewerContext viewer = resolveViewerContext(requestedStudentId, true);
        // Gọi hàm tải danh sách môn học khả dụng để trả về cho giao diện chọn môn
        List<StudentRoadmapDTO.SubjectOption> subjects = loadAvailableSubjects();
        Long defaultSubjectId = subjects.isEmpty() ? null : subjects.get(0).getId();

        return StudentRoadmapDTO.RoadmapContextResponse.builder()
            .viewerRole(viewer.viewerRole())
            .selectedStudent(viewer.selectedStudent())
            .linkedStudents(viewer.linkedStudents())
            .subjects(subjects)
            .defaultSubjectId(defaultSubjectId)
            .build();
    }

    // resource - [GET /api/roadmap/tree] | UI: /roadmap (Cây lộ trình kiến thức theo lớp/học kỳ/chương)
    // Lấy cây lộ trình học tập theo môn học (chỉ hiển thị các tag kiến thức đã luyện tập)
    @Override
    @Transactional
    public StudentRoadmapDTO.RoadmapTreeResponse getRoadmapTree(Long subjectId, Long requestedStudentId) {
        // Gọi hàm dựng cây lộ trình đầy đủ với chế độ ẩn các tag chưa luyện tập
        return buildRoadmapTreeInternal(subjectId, requestedStudentId, true);
    }

    // resource - [GET /api/roadmap/nodes/{nodeId}/detail] | UI: /roadmap (Drawer/Modal chi tiết khi click vào 1 tag)
    // Lấy thông tin chi tiết của một đơn vị kiến thức (tag), gồm điểm thành thạo và các kiến thức tiên quyết
    @Override
    public StudentRoadmapDTO.TagDetailResponse getTagDetail(Long nodeId, Long requestedStudentId) {
        if (nodeId == null || nodeId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã đơn vị kiến thức không hợp lệ.");
        }
        // Gọi hàm xác định ngữ cảnh người xem để kiểm tra quyền và lấy học sinh mục tiêu
        ViewerContext viewer = resolveViewerContext(requestedStudentId, false);
        User student = viewer.selectedStudentEntity();

        KnowledgeNode node = knowledgeNodeRepository
            .findById(nodeId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn vị kiến thức."));

        Long subjectId = node.getSubject() != null ? node.getSubject().getId() : null;
        List<KnowledgeEdge> edges = subjectId != null ? knowledgeEdgeRepository.findAllBySubjectId(subjectId) : List.of();
        Map<Long, List<Long>> prereqIdsByTarget = new HashMap<>();
        String chapterTitle = null;
        for (KnowledgeEdge e : edges) {
            if (e.getFromNode() == null || e.getToNode() == null) continue;
            if (Objects.equals(e.getToNode().getId(), nodeId)) {
                String rel = e.getRelationType();
                if (rel != null && rel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)) {
                    // Lấy tên chương chứa đơn vị kiến thức này từ cạnh CONTAINS để hiển thị tiêu đề chương trên giao diện
                    chapterTitle = e.getFromNode().getTitle();
                } else {
                    prereqIdsByTarget.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(e.getFromNode().getId());
                }
            }
        }

        Map<Long, KnowledgeNode> prereqMap = prereqIdsByTarget.containsKey(nodeId)
            ? knowledgeNodeRepository
                  .findAllById(prereqIdsByTarget.get(nodeId))
                  .stream()
                  .collect(Collectors.toMap(KnowledgeNode::getId, n -> n, (a, b) -> a))
            : Map.of();

        StudentKnowledgeProgress progress = studentKnowledgeProgressRepository
            .findFirstByStudentIdAndKnowledgeNodeId(student.getId(), nodeId)
            .orElse(null);
        // Gọi hàm tính thống kê động từ lịch sử làm bài của học sinh
        Map<Long, DynamicNodeStats> dynamicStats = computeDynamicStatsByNodeId(student.getId());

        // Gọi hàm dựng DTO KnowledgeTagItem để tổng hợp điểm thành thạo và thông tin chi tiết của tag
        StudentRoadmapDTO.KnowledgeTagItem tagItem = buildKnowledgeTagItem(
            node,
            progress,
            dynamicStats.get(nodeId),
            prereqIdsByTarget.getOrDefault(nodeId, List.of()),
            prereqMap
        );

        List<Lesson> lessons = lessonRepository.findActivePublishedLessonsByKnowledgeNodeIds(List.of(nodeId));
        List<StudentRoadmapDTO.RelatedLessonItem> relatedLessons = new ArrayList<>();
        Set<Long> checkedCourseIds = new HashSet<>();
        Set<Long> enrolledCourseIds = new HashSet<>();

        for (Lesson lesson : lessons) {
            Course c = lesson.getChapter().getCourse();
            if (checkedCourseIds.add(c.getId())) {
                if (courseEnrollmentRepository.existsByStudentIdAndCourseId(student.getId(), c.getId())) {
                    enrolledCourseIds.add(c.getId());
                }
            }
            // Đóng gói thông tin bài học và khóa học liên quan (kèm trạng thái đã ghi danh) vào danh sách gợi ý học tập
            relatedLessons.add(
                StudentRoadmapDTO.RelatedLessonItem.builder()
                    .courseId(c.getId())
                    .courseTitle(c.getTitle())
                    .systemCourse(Boolean.TRUE.equals(c.getIsSystemCourse()))
                    .lessonId(lesson.getId())
                    .lessonTitle(lesson.getTitle())
                    .enrolled(enrolledCourseIds.contains(c.getId()))
                    .build()
            );
        }

        // Trích xuất cấp lớp (1-9) từ node kiến thức để trả về ngữ cảnh khối lớp của tag
        Integer gradeLevel = node.getGrade() != null ? node.getGrade().getLevel() : null;
        return StudentRoadmapDTO.TagDetailResponse.builder()
            .tag(tagItem)
            .gradeLevel(gradeLevel)
            // Gọi hàm chuẩn hóa học kỳ về 1 hoặc 2 cho tag chi tiết
            .semester(normalizeSemester(node.getSemester()))
            .chapterTitle(chapterTitle)
            .relatedLessons(relatedLessons)
            .build();
    }

    // resource - [POST /api/roadmap/ai-analysis] | UI: /roadmap (Nút & khung phân tích lộ trình AI)
    // Phân tích lộ trình học tập của học sinh (tính toán dữ liệu nền, gọi AI nếu có và lưu lịch sử)
    @Override
    @Transactional
    public StudentRoadmapDTO.AiRoadmapAnalysisResponse analyzeRoadmap(StudentRoadmapDTO.AiRoadmapAnalysisRequest request) {
        if (request == null || request.getSubjectId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu thông tin môn học cần phân tích.");
        }
        // Gọi hàm dựng cây lộ trình đầy đủ (bao gồm cả tag chưa học) để phục vụ phân tích toàn diện
        StudentRoadmapDTO.RoadmapTreeResponse tree = buildRoadmapTreeInternal(request.getSubjectId(), request.getStudentId(), false);
        // Gọi hàm xác định ngữ cảnh người xem để lấy entity học sinh phục vụ tìm bài học và lưu lịch sử
        ViewerContext viewer = resolveViewerContext(request.getStudentId(), false);
        Long studentId = viewer.selectedStudentEntity().getId();

        Integer filterGrade = request.getGradeLevel();
        List<StudentRoadmapDTO.GradeNode> scopedGrades =
            filterGrade != null
                ? tree
                      .getGrades()
                      .stream()
                      .filter(g -> g.getGradeLevel() == filterGrade)
                      .toList()
                : tree.getGrades();

        // Tạo chuỗi tiêu đề phạm vi phân tích (theo lớp cụ thể hoặc toàn cấp 1-9) để hiển thị và đưa vào prompt AI
        String scopeTitle = tree.getSubjectName() + (filterGrade != null ? " · Lớp " + filterGrade : " · Toàn cấp (Lớp 1 - Lớp 9)");

        List<TagWithContext> allTags = new ArrayList<>();
        for (StudentRoadmapDTO.GradeNode g : scopedGrades) {
            for (StudentRoadmapDTO.SemesterNode s : g.getSemesters()) {
                for (StudentRoadmapDTO.ChapterNode ch : s.getChapters()) {
                    Set<Long> chapterNodeIds = new LinkedHashSet<>();
                    if (ch.getChapterNodeId() != null) {
                        chapterNodeIds.add(ch.getChapterNodeId());
                    }
                    for (StudentRoadmapDTO.KnowledgeTagItem item : ch.getTags()) {
                        if (item.getNodeId() != null) {
                            chapterNodeIds.add(item.getNodeId());
                        }
                    }
                    for (StudentRoadmapDTO.KnowledgeTagItem t : ch.getTags()) {
                        // Phẳng hóa các tag kiến thức từ cây lộ trình kèm ngữ cảnh lớp/học kỳ/chương để lọc điểm mạnh, yếu và bước gợi ý
                        allTags.add(
                            new TagWithContext(t, g.getGradeId(), g.getGradeLevel(), s.getSemester(), ch.getTitle(), chapterNodeIds)
                        );
                    }
                }
            }
        }

        List<TagWithContext> practicedTags = allTags
            .stream()
            .filter(tc -> tc.tag().getMasteryScore() != null)
            .toList();
        List<TagWithContext> strongTags = practicedTags
            .stream()
            .filter(tc -> tc.tag().getMasteryScore().compareTo(MASTERY_THRESHOLD) >= 0)
            .sorted(Comparator.comparing((TagWithContext tc) -> tc.tag().getMasteryScore()).reversed())
            .toList();
        List<TagWithContext> weakTags = practicedTags
            .stream()
            .filter(tc -> tc.tag().getMasteryScore().compareTo(MASTERY_THRESHOLD) < 0)
            .sorted(
                Comparator.comparing((TagWithContext tc) ->
                    tc.tag().getBayesianMasteryScore() != null ? tc.tag().getBayesianMasteryScore() : tc.tag().getMasteryScore()
                )
            )
            .toList();
        List<TagWithContext> unpracticedTags = allTags
            .stream()
            .filter(tc -> tc.tag().getMasteryScore() == null)
            .toList();

        // Chọn tối đa 4 tag yếu nhất và 1-2 tag chưa học tiếp theo làm danh sách bước đề xuất ôn tập ưu tiên
        List<TagWithContext> candidateStepTags = new ArrayList<>();
        for (TagWithContext wt : weakTags) {
            if (candidateStepTags.size() < 4) candidateStepTags.add(wt);
        }
        int maxExplore = weakTags.isEmpty() ? 2 : 1;
        int addedExplore = 0;
        for (TagWithContext ut : unpracticedTags) {
            if (candidateStepTags.size() >= 5 || addedExplore >= maxExplore) break;
            candidateStepTags.add(ut);
            addedExplore++;
        }

        Map<Long, ResolvedStepLesson> stepLessonByNodeId = resolveStepLessons(candidateStepTags, request.getSubjectId(), studentId);

        List<StudentRoadmapDTO.AnalysisTagRef> strengthTagRefs = strongTags.stream().limit(5).map(this::toAnalysisTagRef).toList();
        List<StudentRoadmapDTO.AnalysisTagRef> weaknessTagRefs = weakTags.stream().limit(5).map(this::toAnalysisTagRef).toList();

        // Gọi hàm xây dựng bản phân tích theo quy tắc cố định để làm baseline (và fallback nếu AI lỗi)
        StudentRoadmapDTO.AiRoadmapAnalysisResponse baseline = buildDeterministicAnalysis(
            tree,
            scopeTitle,
            allTags.size(),
            practicedTags.size(),
            strongTags
                .stream()
                .map(
                    tc ->
                        "Lớp " +
                        tc.gradeLevel() +
                        " - HK" +
                        tc.semester() +
                        ": " +
                        tc.tag().getTitle() +
                        " (" +
                        formatDecimal(tc.tag().getMasteryScore()) +
                        "%)"
                )
                .limit(5)
                .toList(),
            weakTags
                .stream()
                .map(
                    tc ->
                        "Lớp " +
                        tc.gradeLevel() +
                        " - HK" +
                        tc.semester() +
                        ": " +
                        tc.tag().getTitle() +
                        " (Đạt " +
                        formatDecimal(tc.tag().getMasteryScore()) +
                        "%, đã làm " +
                        tc.tag().getEvidenceCount() +
                        " câu)"
                )
                .limit(5)
                .toList(),
            strengthTagRefs,
            weaknessTagRefs,
            candidateStepTags
                .stream()
                .map(tc -> {
                    ResolvedStepLesson resolved = stepLessonByNodeId.get(tc.tag().getNodeId());
                    StudentRoadmapDTO.RelatedLessonItem lessonRef = resolved != null ? resolved.item() : null;
                    boolean isWeak = tc.tag().getMasteryScore() != null;
                    String actionType = isWeak
                        ? tc.tag().getMasteryScore().compareTo(WEAK_THRESHOLD) < 0
                            ? "REMEDIATE"
                            : "CONSOLIDATE"
                        : "EXPLORE";
                    String reason = isWeak
                        ? String.format(
                              "Mức hiểu hiện tại đạt %s%% trên %d câu hỏi (điểm tin cậy Bayes %s%%). Nên ôn lại lý thuyết và luyện thêm để nâng lên tối thiểu 80%%.",
                              formatDecimal(tc.tag().getMasteryScore()),
                              tc.tag().getEvidenceCount(),
                              formatDecimal(
                                  tc.tag().getBayesianMasteryScore() != null
                                      ? tc.tag().getBayesianMasteryScore()
                                      : tc.tag().getMasteryScore()
                              )
                          )
                        : "Đơn vị kiến thức kế tiếp trong lộ trình chương trình chưa được luyện tập.";
                    return StudentRoadmapDTO.RecommendedStep.builder()
                        .nodeId(tc.tag().getNodeId())
                        .nodeTitle(tc.tag().getTitle())
                        .gradeId(tc.gradeId())
                        .gradeLevel(tc.gradeLevel())
                        .semester(tc.semester())
                        .currentMastery(tc.tag().getMasteryScore())
                        .actionType(actionType)
                        .reason(reason)
                        .suggestedCourseId(lessonRef != null ? lessonRef.getCourseId() : null)
                        .suggestedCourseTitle(lessonRef != null ? lessonRef.getCourseTitle() : null)
                        .suggestedLessonId(lessonRef != null ? lessonRef.getLessonId() : null)
                        .suggestedLessonTitle(lessonRef != null ? lessonRef.getLessonTitle() : null)
                        .enrolled(lessonRef != null && lessonRef.isEnrolled())
                        .courseMatchType(resolved != null ? resolved.matchType() : null)
                        .relatedCourseCount(resolved != null ? resolved.relatedCourseCount() : 0)
                        .build();
                })
                .toList()
        );

        StudentRoadmapDTO.AiRoadmapAnalysisResponse result = baseline;
        // Gọi hàm kiểm tra cấu hình AI endpoint trước khi gửi yêu cầu phân tích bằng LLM
        if (!practicedTags.isEmpty() && isAiEndpointConfigured()) {
            try {
                // Gọi hàm gọi LLM để nâng cấp bản phân tích baseline bằng nhận xét AI
                result = callLlmForRoadmapAnalysis(baseline, practicedTags, scopeTitle, tree.getStudent().getDisplayName());
            } catch (Exception ex) {
                LOG.warn("AI Roadmap LLM unavailable, using deterministic diagnostic report: {}", ex.getMessage());
            }
        }

        // Gắn lại thông tin môn học, khối lớp đang lọc và tên mô hình thực tế trước khi lưu và trả về
        result.setSubjectId(request.getSubjectId());
        result.setGradeLevel(filterGrade);
        result.setModelName(result.isAiPowered() ? aiModel : "deterministic-rule");

        if (!practicedTags.isEmpty()) {
            // Gọi hàm lưu lịch sử phân tích xuống DB để học sinh/phụ huynh xem lại sau
            persistAnalysisHistory(viewer.selectedStudentEntity(), request.getSubjectId(), filterGrade, result);
        }

        return result;
    }

    // resource - [GET /api/roadmap/ai-analysis/history] | UI: /roadmap (Tab/Danh sách lịch sử phân tích AI)
    // Lấy danh sách lịch sử các lần phân tích lộ trình của học sinh theo môn học và khoảng thời gian
    @Override
    public List<StudentRoadmapDTO.AiRoadmapAnalysisResponse> getAnalysisHistory(
        Long subjectId,
        Long studentId,
        String period,
        LocalDate date
    ) {
        if (subjectId == null || subjectId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn môn học hợp lệ.");
        }
        if (studentRoadmapAnalysisRepository == null) {
            return List.of();
        }
        // Gọi hàm xác định ngữ cảnh người xem để lấy ID học sinh cần tra cứu lịch sử
        ViewerContext viewer = resolveViewerContext(studentId, false);
        Long targetStudentId = viewer.selectedStudentEntity().getId();

        // Gọi hàm quy đổi bộ lọc thời gian sang khoảng [start, end] để truy vấn lịch sử
        Instant[] range = resolveDateRange(period, date);
        // Truy vấn tối đa 50 bản ghi lịch sử phân tích gần nhất theo học sinh, môn học và khoảng thời gian đã lọc
        List<StudentRoadmapAnalysis> rows =
            range[0] == null || range[1] == null
                ? studentRoadmapAnalysisRepository.findByStudentIdAndSubjectIdOrderByCreatedAtDescIdDesc(
                      targetStudentId,
                      subjectId,
                      PageRequest.of(0, 50)
                  )
                : studentRoadmapAnalysisRepository.findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
                      targetStudentId,
                      subjectId,
                      range[0],
                      range[1],
                      PageRequest.of(0, 50)
                  );

        List<StudentRoadmapDTO.AiRoadmapAnalysisResponse> out = new ArrayList<>(rows.size());
        for (StudentRoadmapAnalysis row : rows) {
            // Chuyển đổi từng bản ghi lịch sử từ DB sang DTO và đưa vào danh sách kết quả trả về cho giao diện
            out.add(deserializeHistoryRow(row, subjectId));
        }
        return out;
    }

    // ==================== Viewer Context & Common Lookups ====================

    // Hàm xác định ngữ cảnh người xem hiện tại (học sinh tự xem hay phụ huynh xem cho con) và kiểm tra quyền truy cập
    private ViewerContext resolveViewerContext(Long requestedStudentId, boolean allowEmptyParentLinks) {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.")
        );
        User currentUser = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản hiện tại."));

        Set<String> authorities = currentUser
            .getAuthorities()
            .stream()
            .map(a -> a.getName())
            .collect(Collectors.toSet());

        boolean isStudent = authorities.contains(AuthoritiesConstants.STUDENT);
        boolean isParent = authorities.contains(AuthoritiesConstants.PARENT);

        if (isStudent && (requestedStudentId == null || Objects.equals(requestedStudentId, currentUser.getId()))) {
            // Gọi hàm chuyển đổi User hiện tại sang DTO StudentOption cho học sinh tự xem
            StudentRoadmapDTO.StudentOption selfOpt = toStudentOption(currentUser, null);
            return new ViewerContext("STUDENT", currentUser, selfOpt, List.of(selfOpt));
        }

        if (isParent) {
            List<ParentStudentLink> links = parentStudentLinkRepository.findByParentIdWithStudent(currentUser.getId());
            Map<Long, StudentRoadmapDTO.StudentOption> optionByStudentId = new LinkedHashMap<>();
            Map<Long, User> entityByStudentId = new LinkedHashMap<>();

            for (ParentStudentLink link : links) {
                if (!"LINKED".equals(link.getStatus()) || link.getRevokedAt() != null) continue;
                User child = link.getStudent();
                if (child == null || child.getId() == null || !child.isActivated()) continue;
                entityByStudentId.putIfAbsent(child.getId(), child);
                // Gọi hàm chuyển đổi thông tin học sinh liên kết sang DTO StudentOption cho phụ huynh
                optionByStudentId.putIfAbsent(child.getId(), toStudentOption(child, link.getRelationshipType()));
            }

            List<StudentRoadmapDTO.StudentOption> linkedList = List.copyOf(optionByStudentId.values());
            if (linkedList.isEmpty()) {
                if (allowEmptyParentLinks) {
                    return new ViewerContext("PARENT", null, null, List.of());
                }
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tài khoản phụ huynh chưa liên kết với học sinh nào. Vui lòng liên kết tài khoản con trước."
                );
            }

            Long targetId = requestedStudentId != null ? requestedStudentId : linkedList.get(0).getStudentId();
            User targetChild = entityByStudentId.get(targetId);
            if (targetChild == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem lộ trình của học sinh này.");
            }
            return new ViewerContext("PARENT", targetChild, optionByStudentId.get(targetId), linkedList);
        }

        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập lộ trình này.");
    }

    // Hàm chuyển đổi entity User sang DTO StudentOption để hiển thị thông tin học sinh
    private StudentRoadmapDTO.StudentOption toStudentOption(User user, String relationshipType) {
        String fullName = (
            (user.getFirstName() != null ? user.getFirstName() : "") +
            " " +
            (user.getLastName() != null ? user.getLastName() : "")
        ).trim();
        String display = !fullName.isEmpty() ? fullName : user.getLogin();
        return StudentRoadmapDTO.StudentOption.builder()
            .studentId(user.getId())
            .login(user.getLogin())
            .displayName(display)
            .email(user.getEmail())
            .relationshipType(relationshipType)
            .build();
    }

    // Hàm tải danh sách các môn học hợp lệ và chuyển đổi sang DTO SubjectOption
    private List<StudentRoadmapDTO.SubjectOption> loadAvailableSubjects() {
        return subjectRepository
            .findAll()
            .stream()
            .filter(s -> s.getName() != null && !s.getName().isBlank())
            .sorted(Comparator.comparing(Subject::getId))
            .map(s -> StudentRoadmapDTO.SubjectOption.builder().id(s.getId()).name(s.getName()).description(s.getDescription()).build())
            .toList();
    }

    // Hàm quy đổi bộ lọc thời gian (ALL, DAY, WEEK, MONTH, YEAR) sang khoảng thời gian [start, end] theo giờ Việt Nam
    private Instant[] resolveDateRange(String period, LocalDate date) {
        if (period == null || period.isBlank() || "ALL".equalsIgnoreCase(period.trim())) {
            return new Instant[] { null, null };
        }
        LocalDate anchor = date != null ? date : LocalDate.now(VIETNAM_ZONE);
        String norm = period.trim().toUpperCase();
        ZonedDateTime start;
        ZonedDateTime end;
        switch (norm) {
            case "DAY" -> {
                start = anchor.atStartOfDay(VIETNAM_ZONE);
                end = start.plusDays(1);
            }
            case "WEEK" -> {
                LocalDate monday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                start = monday.atStartOfDay(VIETNAM_ZONE);
                end = start.plusWeeks(1);
            }
            case "MONTH" -> {
                LocalDate first = anchor.withDayOfMonth(1);
                start = first.atStartOfDay(VIETNAM_ZONE);
                end = start.plusMonths(1);
            }
            case "YEAR" -> {
                LocalDate jan1 = anchor.withDayOfYear(1);
                start = jan1.atStartOfDay(VIETNAM_ZONE);
                end = start.plusYears(1);
            }
            default -> throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Bộ lọc thời gian phải là ALL, DAY, WEEK, MONTH hoặc YEAR."
            );
        }
        return new Instant[] { start.toInstant(), end.toInstant() };
    }

    // ==================== Roadmap Tree & Chapter Building ====================

    // Hàm dựng cây lộ trình học tập đầy đủ theo khối lớp -> học kỳ -> chương -> tag kiến thức
    private StudentRoadmapDTO.RoadmapTreeResponse buildRoadmapTreeInternal(
        Long subjectId,
        Long requestedStudentId,
        boolean hideUnpracticed
    ) {
        if (subjectId == null || subjectId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn môn học hợp lệ.");
        }
        // Gọi hàm xác định ngữ cảnh người xem để kiểm tra quyền và lấy học sinh mục tiêu
        ViewerContext viewer = resolveViewerContext(requestedStudentId, false);
        User student = viewer.selectedStudentEntity();

        // Truy vấn thông tin môn học theo mã được chọn để lấy mã và tên môn trả về cho giao diện
        Subject subject = subjectRepository
            .findById(subjectId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học."));

        List<KnowledgeNode> nodes = knowledgeNodeRepository.findAllWithSubjectBySubjectId(subjectId);

        List<Grade> allGrades = gradeRepository
            .findAllByOrderByLevelAsc()
            .stream()
            .filter(g -> g.getLevel() != null && g.getLevel() >= 1 && g.getLevel() <= 9)
            .toList();

        List<KnowledgeEdge> edges = knowledgeEdgeRepository.findAllBySubjectId(subjectId);
        Set<Long> subjectNodeIds = nodes.stream().map(KnowledgeNode::getId).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<Long, List<Long>> childIdsByParent = new LinkedHashMap<>();
        Set<Long> hasParentSet = new HashSet<>();
        Map<Long, List<Long>> prereqIdsByTarget = new LinkedHashMap<>();

        for (KnowledgeEdge e : edges) {
            if (e.getFromNode() == null || e.getToNode() == null) continue;
            Long fromId = e.getFromNode().getId();
            Long toId = e.getToNode().getId();
            if (!subjectNodeIds.contains(fromId) || !subjectNodeIds.contains(toId)) continue;

            String rel = e.getRelationType();
            if (rel != null && rel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)) {
                childIdsByParent.computeIfAbsent(fromId, k -> new ArrayList<>()).add(toId);
                hasParentSet.add(toId);
            } else if (rel == null || rel.isBlank() || rel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE)) {
                prereqIdsByTarget.computeIfAbsent(toId, k -> new ArrayList<>()).add(fromId);
            }
        }

        Map<Long, KnowledgeNode> nodeById = nodes
            .stream()
            .filter(n -> n.getId() != null)
            .collect(Collectors.toMap(KnowledgeNode::getId, n -> n, (a, b) -> a, LinkedHashMap::new));

        Map<Long, StudentKnowledgeProgress> progressByNodeId = subjectNodeIds.isEmpty()
            ? Map.of()
            : studentKnowledgeProgressRepository
                  .findAllByStudentIdAndKnowledgeNodeIdIn(student.getId(), subjectNodeIds)
                  .stream()
                  .filter(p -> p.getKnowledgeNode() != null && p.getKnowledgeNode().getId() != null)
                  .collect(Collectors.toMap(p -> p.getKnowledgeNode().getId(), p -> p, (a, b) -> a));

        // Gọi hàm tính toán thống kê động theo từng node để bổ sung dữ liệu luyện tập mới nhất
        Map<Long, DynamicNodeStats> dynamicStatsByNodeId = computeDynamicStatsByNodeId(student.getId());

        Comparator<KnowledgeNode> nodeOrderComparator = Comparator.comparing(
            KnowledgeNode::getOrderIndex,
            Comparator.nullsLast(Integer::compareTo)
        ).thenComparing(KnowledgeNode::getId, Comparator.nullsLast(Long::compareTo));

        // Group nodes by gradeLevel (1..9)
        Map<Integer, List<KnowledgeNode>> nodesByGradeLevel = new HashMap<>();
        for (KnowledgeNode n : nodes) {
            int level = n.getGrade() != null && n.getGrade().getLevel() != null ? n.getGrade().getLevel() : 0;
            if (level >= 1 && level <= 9) {
                nodesByGradeLevel.computeIfAbsent(level, k -> new ArrayList<>()).add(n);
            }
        }

        // Ánh xạ danh sách khối lớp theo cấp độ (1-9) để tra cứu mã và tên lớp cho từng nút khối lớp
        Map<Integer, Grade> gradeEntityByLevel = allGrades.stream().collect(Collectors.toMap(Grade::getLevel, g -> g, (a, b) -> a));

        List<StudentRoadmapDTO.GradeNode> gradeNodes = new ArrayList<>();
        List<StudentRoadmapDTO.KnowledgeTagItem> allSubjectLeafTags = new ArrayList<>();

        for (int level = 1; level <= 9; level++) {
            Grade gradeEntity = gradeEntityByLevel.get(level);
            List<KnowledgeNode> gradeRawNodes = nodesByGradeLevel.getOrDefault(level, List.of());
            List<StudentRoadmapDTO.SemesterNode> semesterNodes = new ArrayList<>();
            List<StudentRoadmapDTO.KnowledgeTagItem> allGradeLeafTags = new ArrayList<>();

            for (int sem = 1; sem <= 2; sem++) {
                final int targetSem = sem;
                // Gọi hàm chuẩn hóa học kỳ để lọc các node thuộc học kỳ đang xét
                List<KnowledgeNode> semNodes = gradeRawNodes
                    .stream()
                    .filter(n -> normalizeSemester(n.getSemester()) == targetSem)
                    .sorted(nodeOrderComparator)
                    .toList();

                // Gọi hàm dựng danh sách chương và tag kiến thức cho học kỳ hiện tại
                List<StudentRoadmapDTO.ChapterNode> chapterNodes = buildSemesterChapters(
                    semNodes,
                    nodeById,
                    childIdsByParent,
                    hasParentSet,
                    prereqIdsByTarget,
                    progressByNodeId,
                    dynamicStatsByNodeId,
                    nodeOrderComparator,
                    hideUnpracticed
                );

                // Gom các tag kiến thức lá thuộc học kỳ hiện tại để tính thống kê học kỳ và bỏ qua học kỳ chưa có dữ liệu
                List<StudentRoadmapDTO.KnowledgeTagItem> semLeafTags = chapterNodes
                    .stream()
                    .flatMap(ch -> ch.getTags().stream())
                    .toList();
                if (semLeafTags.isEmpty()) {
                    continue;
                }
                // Dồn các tag kiến thức của từng học kỳ vào danh sách tổng hợp của khối lớp để tính thống kê cấp lớp
                allGradeLeafTags.addAll(semLeafTags);

                // Đóng gói thông tin học kỳ (nhãn, thống kê, danh sách chương) vào danh sách học kỳ của khối lớp
                semesterNodes.add(
                    StudentRoadmapDTO.SemesterNode.builder()
                        .semester(sem)
                        .label("Học kỳ " + sem)
                        // Gọi hàm tính thống kê tổng hợp cho toàn bộ tag trong học kỳ
                        .stats(computeTreeStats(semLeafTags))
                        .chapters(chapterNodes)
                        .build()
                );
            }

            if (allGradeLeafTags.isEmpty()) {
                continue;
            }

            // Dồn toàn bộ tag kiến thức từ các khối lớp có dữ liệu vào danh sách chung toàn môn để tính thống kê tổng quan
            allSubjectLeafTags.addAll(allGradeLeafTags);
            // Đóng gói thông tin khối lớp (tên lớp, thống kê cấp lớp và danh sách học kỳ) vào danh sách các khối lớp trên cây lộ trình
            gradeNodes.add(
                StudentRoadmapDTO.GradeNode.builder()
                    .gradeId(gradeEntity != null ? gradeEntity.getId() : null)
                    .gradeLevel(level)
                    .gradeName(gradeEntity != null && gradeEntity.getName() != null ? gradeEntity.getName() : "Lớp " + level)
                    // Gọi hàm tính thống kê tổng hợp cho toàn bộ tag trong khối lớp
                    .stats(computeTreeStats(allGradeLeafTags))
                    .semesters(semesterNodes)
                    .build()
            );
        }

        return StudentRoadmapDTO.RoadmapTreeResponse.builder()
            .student(viewer.selectedStudent())
            .subjectId(subject.getId())
            .subjectName(subject.getName())
            // Gọi hàm tính thống kê tổng hợp cho toàn bộ môn học
            .overallStats(computeTreeStats(allSubjectLeafTags))
            .grades(gradeNodes)
            .build();
    }

    // Hàm dựng danh sách các chương và các tag kiến thức thuộc một học kỳ
    private List<StudentRoadmapDTO.ChapterNode> buildSemesterChapters(
        List<KnowledgeNode> semNodes,
        Map<Long, KnowledgeNode> nodeById,
        Map<Long, List<Long>> childIdsByParent,
        Set<Long> hasParentSet,
        Map<Long, List<Long>> prereqIdsByTarget,
        Map<Long, StudentKnowledgeProgress> progressByNodeId,
        Map<Long, DynamicNodeStats> dynamicStatsByNodeId,
        Comparator<KnowledgeNode> nodeOrderComparator,
        boolean hideUnpracticed
    ) {
        if (semNodes.isEmpty()) return List.of();
        Set<Long> semNodeIds = semNodes.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());

        // Gọi hàm kiểm tra node chứa để lọc ra danh sách các chương trong học kỳ
        List<KnowledgeNode> chapterContainers = semNodes
            .stream()
            .filter(n -> isChapterContainer(n, childIdsByParent))
            .sorted(nodeOrderComparator)
            .toList();

        Set<Long> assignedLeafIds = new HashSet<>();
        List<StudentRoadmapDTO.ChapterNode> chapters = new ArrayList<>();

        for (KnowledgeNode chNode : chapterContainers) {
            List<Long> rawChildIds = childIdsByParent.getOrDefault(chNode.getId(), List.of());
            // Gọi hàm kiểm tra node chứa để chỉ lấy các node lá (bỏ qua node chương con)
            List<KnowledgeNode> childNodes = rawChildIds
                .stream()
                .map(nodeById::get)
                .filter(Objects::nonNull)
                .filter(child -> !isChapterContainer(child, childIdsByParent))
                .sorted(nodeOrderComparator)
                .toList();

            List<StudentRoadmapDTO.KnowledgeTagItem> tagItems = new ArrayList<>();
            for (KnowledgeNode leaf : childNodes) {
                assignedLeafIds.add(leaf.getId());
                // Gọi hàm dựng DTO KnowledgeTagItem cho từng node lá thuộc chương
                StudentRoadmapDTO.KnowledgeTagItem item = buildKnowledgeTagItem(
                    leaf,
                    progressByNodeId.get(leaf.getId()),
                    dynamicStatsByNodeId.get(leaf.getId()),
                    prereqIdsByTarget.getOrDefault(leaf.getId(), List.of()),
                    nodeById
                );
                if (!hideUnpracticed || item.getMasteryScore() != null) {
                    // Đưa các tag kiến thức đạt điều kiện hiển thị vào danh sách tag của chương
                    tagItems.add(item);
                }
            }

            if (!tagItems.isEmpty()) {
                // Đóng gói thông tin chương (mã, tên, thống kê cấp chương và danh sách tag) vào danh sách chương của học kỳ
                chapters.add(
                    StudentRoadmapDTO.ChapterNode.builder()
                        .chapterNodeId(chNode.getId())
                        .code(chNode.getCode())
                        .title(chNode.getTitle())
                        .orderIndex(chNode.getOrderIndex())
                        // Gọi hàm tính thống kê tổng hợp cho các tag trong chương này
                        .stats(computeTreeStats(tagItems))
                        .tags(tagItems)
                        .build()
                );
            }
        }

        // Gọi hàm kiểm tra node chứa để gom các node lá độc lập chưa thuộc chương nào trong học kỳ
        List<KnowledgeNode> orphanLeaves = semNodes
            .stream()
            .filter(n -> !isChapterContainer(n, childIdsByParent) && !assignedLeafIds.contains(n.getId()))
            .filter(n -> !hasParentSet.contains(n.getId()) || semNodeIds.contains(n.getId()))
            .sorted(nodeOrderComparator)
            .toList();

        if (!orphanLeaves.isEmpty()) {
            // Gọi hàm dựng DTO KnowledgeTagItem cho các node lá độc lập
            List<StudentRoadmapDTO.KnowledgeTagItem> orphanItems = orphanLeaves
                .stream()
                .map(leaf ->
                    buildKnowledgeTagItem(
                        leaf,
                        progressByNodeId.get(leaf.getId()),
                        dynamicStatsByNodeId.get(leaf.getId()),
                        prereqIdsByTarget.getOrDefault(leaf.getId(), List.of()),
                        nodeById
                    )
                )
                .filter(item -> !hideUnpracticed || item.getMasteryScore() != null)
                .toList();
            if (!orphanItems.isEmpty()) {
                // Gom các tag độc lập chưa thuộc chương nào vào nhóm "Chủ đề kiến thức chung" của học kỳ
                chapters.add(
                    StudentRoadmapDTO.ChapterNode.builder()
                        .chapterNodeId(null)
                        .code("GENERAL")
                        .title("Chủ đề kiến thức chung")
                        .orderIndex(Integer.MAX_VALUE)
                        // Gọi hàm tính thống kê tổng hợp cho nhóm kiến thức chung
                        .stats(computeTreeStats(orphanItems))
                        .tags(orphanItems)
                        .build()
                );
            }
        }

        return chapters;
    }

    // Hàm kiểm tra một KnowledgeNode có phải là node chứa (chương/chủ đề) hay là tag kiến thức lá
    private boolean isChapterContainer(KnowledgeNode node, Map<Long, List<Long>> childIdsByParent) {
        String type = node.getType() != null ? node.getType().trim().toUpperCase() : "";
        if ("TOPIC".equals(type) || "CHAPTER".equals(type) || "UNIT".equals(type)) {
            return true;
        }
        List<Long> children = childIdsByParent.get(node.getId());
        return children != null && !children.isEmpty();
    }

    // Hàm dựng DTO KnowledgeTagItem từ node kiến thức, tiến độ đã lưu và thống kê động
    private StudentRoadmapDTO.KnowledgeTagItem buildKnowledgeTagItem(
        KnowledgeNode node,
        StudentKnowledgeProgress progress,
        DynamicNodeStats dynamic,
        List<Long> prereqIds,
        Map<Long, KnowledgeNode> nodeById
    ) {
        BigDecimal mastery =
            progress != null && progress.getMasteryScore() != null
                ? progress.getMasteryScore()
                : dynamic != null
                  ? dynamic.masteryScore()
                  : null;
        BigDecimal bayesian =
            progress != null && progress.getBayesianMasteryScore() != null
                ? progress.getBayesianMasteryScore()
                : dynamic != null
                  ? dynamic.bayesianMasteryScore()
                  : null;
        // Tính phần trăm kiến thức còn thiếu hụt so với mốc 100% để hiển thị mức độ cần bù đắp
        BigDecimal deficit = mastery != null ? HUNDRED.subtract(mastery).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP) : null;

        int evidenceCount =
            dynamic != null && dynamic.totalClusters() > 0
                ? dynamic.totalClusters()
                : progress != null && progress.getEvidenceCount() != null
                  ? progress.getEvidenceCount()
                  : 0;

        // Xác định mức độ tin cậy của dữ liệu đánh giá dựa trên tổng số câu và độ phủ các tầng câu hỏi
        String confidenceLevel =
            mastery == null
                ? "UNPRACTICED"
                : dynamic != null
                  ? dynamic.confidenceLevel()
                  : evidenceCount >= 20
                    ? "HIGH"
                    : evidenceCount >= 5
                      ? "DEVELOPING"
                      : "NEW";

        // Ánh xạ danh sách mã bài tiên quyết sang tên bài học tương ứng để hiển thị cho người học
        List<String> prereqTitles = prereqIds.stream().map(nodeById::get).filter(Objects::nonNull).map(KnowledgeNode::getTitle).toList();

        return StudentRoadmapDTO.KnowledgeTagItem.builder()
            .nodeId(node.getId())
            .code(node.getCode())
            .title(node.getTitle())
            .description(node.getDescription())
            .type(node.getType())
            .orderIndex(node.getOrderIndex())
            .masteryScore(mastery)
            .bayesianMasteryScore(bayesian)
            .deficitPercentage(deficit)
            .evidenceCount(evidenceCount)
            .easyCount(dynamic != null ? dynamic.easyCount() : null)
            .mediumCount(dynamic != null ? dynamic.mediumCount() : null)
            .hardCount(dynamic != null ? dynamic.hardCount() : null)
            .easyCredit(dynamic != null ? dynamic.easyCredit() : null)
            .mediumCredit(dynamic != null ? dynamic.mediumCredit() : null)
            .hardCredit(dynamic != null ? dynamic.hardCredit() : null)
            .confidenceLevel(confidenceLevel)
            .prerequisiteNodeIds(prereqIds)
            .prerequisiteTitles(prereqTitles)
            .build();
    }

    // Hàm tính thống kê tổng hợp (điểm mastery trung bình, độ thiếu hụt, độ phủ) cho một tập tag kiến thức
    /**
     * Cộng rồi chia đều trên các tag đã luyện tập, đồng thời thống kê riêng độ phủ (practicedTagCount / totalTagCount)
     * để không làm méo % của các bài học sinh chưa học tới.
     */
    private StudentRoadmapDTO.TreeStats computeTreeStats(Collection<StudentRoadmapDTO.KnowledgeTagItem> tags) {
        if (tags == null || tags.isEmpty()) {
            return StudentRoadmapDTO.TreeStats.builder()
                .averageMastery(null)
                .deficitPercentage(null)
                .practicedTagCount(0)
                .totalTagCount(0)
                .masteredTagCount(0)
                .totalEvidenceCount(0)
                .build();
        }

        int totalTagCount = tags.size();
        int practicedCount = 0;
        int masteredCount = 0;
        int totalEvidence = 0;
        BigDecimal sumMastery = BigDecimal.ZERO;

        // Cộng dồn tổng số câu hỏi, số tag đã luyện tập, số tag đạt chuẩn thành thạo (>= 80%) và tổng điểm mastery
        for (StudentRoadmapDTO.KnowledgeTagItem t : tags) {
            totalEvidence += t.getEvidenceCount();
            if (t.getMasteryScore() != null) {
                practicedCount++;
                sumMastery = sumMastery.add(t.getMasteryScore());
                if (t.getMasteryScore().compareTo(MASTERY_THRESHOLD) >= 0) {
                    masteredCount++;
                }
            }
        }

        // Tính điểm thành thạo trung bình trên các tag đã luyện tập và phần trăm thiếu hụt tương ứng
        BigDecimal avgMastery = practicedCount == 0 ? null : sumMastery.divide(BigDecimal.valueOf(practicedCount), 2, RoundingMode.HALF_UP);
        BigDecimal deficit =
            avgMastery == null ? null : HUNDRED.subtract(avgMastery).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        return StudentRoadmapDTO.TreeStats.builder()
            .averageMastery(avgMastery)
            .deficitPercentage(deficit)
            .practicedTagCount(practicedCount)
            .totalTagCount(totalTagCount)
            .masteredTagCount(masteredCount)
            .totalEvidenceCount(totalEvidence)
            .build();
    }

    private StudentRoadmapDTO.AnalysisTagRef toAnalysisTagRef(TagWithContext tc) {
        return StudentRoadmapDTO.AnalysisTagRef.builder()
            .nodeId(tc.tag().getNodeId())
            .nodeTitle(tc.tag().getTitle())
            .gradeLevel(tc.gradeLevel())
            .semester(tc.semester())
            .masteryScore(tc.tag().getMasteryScore())
            .build();
    }

    // Tìm bài học & khóa học liên quan theo 3 tầng: khớp đúng tag -> cùng chương -> cùng môn & khối lớp
    private Map<Long, ResolvedStepLesson> resolveStepLessons(List<TagWithContext> candidateStepTags, Long subjectId, Long studentId) {
        if (candidateStepTags == null || candidateStepTags.isEmpty()) return Map.of();

        Set<Long> lookupNodeIds = new LinkedHashSet<>();
        for (TagWithContext tc : candidateStepTags) {
            if (tc.tag().getNodeId() != null) lookupNodeIds.add(tc.tag().getNodeId());
            if (tc.chapterNodeIds() != null) lookupNodeIds.addAll(tc.chapterNodeIds());
        }

        List<Lesson> nodeLessons = lookupNodeIds.isEmpty()
            ? List.of()
            : lessonRepository.findActivePublishedLessonsByKnowledgeNodeIds(lookupNodeIds);

        Set<Long> checkedCourseIds = new HashSet<>();
        Set<Long> enrolledCourseIds = new HashSet<>();
        Map<Long, StudentRoadmapDTO.RelatedLessonItem> bestByNodeId = new HashMap<>();
        Map<Long, Set<Long>> courseIdsByNodeId = new HashMap<>();

        if (nodeLessons != null) {
            for (Lesson lesson : nodeLessons) {
                Course c = lesson.getChapter().getCourse();
                if (checkedCourseIds.add(c.getId()) && courseEnrollmentRepository.existsByStudentIdAndCourseId(studentId, c.getId())) {
                    enrolledCourseIds.add(c.getId());
                }
                boolean isEnrolled = enrolledCourseIds.contains(c.getId());
                StudentRoadmapDTO.RelatedLessonItem candidate = toRelatedLessonItem(lesson, c, isEnrolled);

                Set<Long> linkedIds = extractLinkedNodeIds(lesson);
                for (Long knId : linkedIds) {
                    if (!lookupNodeIds.contains(knId)) continue;
                    courseIdsByNodeId.computeIfAbsent(knId, k -> new LinkedHashSet<>()).add(c.getId());
                    StudentRoadmapDTO.RelatedLessonItem existing = bestByNodeId.get(knId);
                    if (existing == null || (!existing.isEnrolled() && isEnrolled)) {
                        bestByNodeId.put(knId, candidate);
                    }
                }
            }
        }

        Map<Long, ResolvedStepLesson> resolvedMap = new HashMap<>();
        Set<Integer> missingGrades = new LinkedHashSet<>();

        for (TagWithContext tc : candidateStepTags) {
            Long nodeId = tc.tag().getNodeId();
            if (nodeId == null) continue;

            StudentRoadmapDTO.RelatedLessonItem exact = bestByNodeId.get(nodeId);
            if (exact != null) {
                int count = courseIdsByNodeId.getOrDefault(nodeId, Set.of()).size();
                resolvedMap.put(nodeId, new ResolvedStepLesson(exact, "EXACT_LESSON", count));
                continue;
            }

            StudentRoadmapDTO.RelatedLessonItem chapterMatch = null;
            Set<Long> chapterCourses = new LinkedHashSet<>();
            if (tc.chapterNodeIds() != null) {
                for (Long chNodeId : tc.chapterNodeIds()) {
                    chapterCourses.addAll(courseIdsByNodeId.getOrDefault(chNodeId, Set.of()));
                    StudentRoadmapDTO.RelatedLessonItem cand = bestByNodeId.get(chNodeId);
                    if (cand != null && (chapterMatch == null || (!chapterMatch.isEnrolled() && cand.isEnrolled()))) {
                        chapterMatch = cand;
                    }
                }
            }
            if (chapterMatch != null) {
                resolvedMap.put(nodeId, new ResolvedStepLesson(chapterMatch, "SAME_CHAPTER", chapterCourses.size()));
            } else {
                missingGrades.add(tc.gradeLevel());
            }
        }

        if (!missingGrades.isEmpty() && subjectId != null) {
            List<Lesson> gradeLessons = lessonRepository.findActivePublishedLessonsBySubjectAndGrades(subjectId, missingGrades);
            if (gradeLessons != null && !gradeLessons.isEmpty()) {
                Map<Integer, StudentRoadmapDTO.RelatedLessonItem> bestByGrade = new HashMap<>();
                Map<Integer, Set<Long>> coursesByGrade = new HashMap<>();
                for (Lesson lesson : gradeLessons) {
                    Course c = lesson.getChapter().getCourse();
                    Integer lvl = c.getGrade() != null ? c.getGrade().getLevel() : null;
                    if (lvl == null) continue;
                    if (checkedCourseIds.add(c.getId()) && courseEnrollmentRepository.existsByStudentIdAndCourseId(studentId, c.getId())) {
                        enrolledCourseIds.add(c.getId());
                    }
                    boolean isEnrolled = enrolledCourseIds.contains(c.getId());
                    coursesByGrade.computeIfAbsent(lvl, k -> new LinkedHashSet<>()).add(c.getId());
                    StudentRoadmapDTO.RelatedLessonItem existing = bestByGrade.get(lvl);
                    if (existing == null || (!existing.isEnrolled() && isEnrolled)) {
                        bestByGrade.put(lvl, toRelatedLessonItem(lesson, c, isEnrolled));
                    }
                }
                for (TagWithContext tc : candidateStepTags) {
                    Long nodeId = tc.tag().getNodeId();
                    if (nodeId == null || resolvedMap.containsKey(nodeId)) continue;
                    StudentRoadmapDTO.RelatedLessonItem gradeMatch = bestByGrade.get(tc.gradeLevel());
                    if (gradeMatch != null) {
                        int count = coursesByGrade.getOrDefault(tc.gradeLevel(), Set.of()).size();
                        resolvedMap.put(nodeId, new ResolvedStepLesson(gradeMatch, "SAME_GRADE_SUBJECT", count));
                    }
                }
            }
        }

        return resolvedMap;
    }

    private StudentRoadmapDTO.RelatedLessonItem toRelatedLessonItem(Lesson lesson, Course c, boolean isEnrolled) {
        return StudentRoadmapDTO.RelatedLessonItem.builder()
            .courseId(c.getId())
            .courseTitle(c.getTitle())
            .systemCourse(Boolean.TRUE.equals(c.getIsSystemCourse()))
            .lessonId(lesson.getId())
            .lessonTitle(lesson.getTitle())
            .enrolled(isEnrolled)
            .build();
    }

    private Set<Long> extractLinkedNodeIds(Lesson lesson) {
        Set<Long> linkedIds = new HashSet<>();
        if (lesson.getKnowledgeNode() != null && lesson.getKnowledgeNode().getId() != null) {
            linkedIds.add(lesson.getKnowledgeNode().getId());
        }
        if (lesson.getKnowledgeNodes() != null && Hibernate.isInitialized(lesson.getKnowledgeNodes())) {
            for (KnowledgeNode kn : lesson.getKnowledgeNodes()) {
                if (kn != null && kn.getId() != null) linkedIds.add(kn.getId());
            }
        }
        return linkedIds;
    }

    // Hàm chuẩn hóa giá trị học kỳ về 1 hoặc 2
    private int normalizeSemester(Integer semester) {
        return semester != null && semester == 2 ? 2 : 1;
    }

    // ==================== Mastery & Dynamic Stats Calculation ====================

    // Hàm tính toán thống kê động theo từng node kiến thức từ lịch sử làm bài (theo mức độ Dễ/TB/Khó và Bayesian)
    private Map<Long, DynamicNodeStats> computeDynamicStatsByNodeId(Long studentId) {
        List<ExamAnswer> answers = examAnswerRepository.findGradedLearningAnswersByStudentId(studentId);
        if (answers == null || answers.isEmpty()) return Map.of();

        Map<Long, Map<Long, AttemptClusterBucket>> bucketsByRoot = new LinkedHashMap<>();
        Map<Long, Question> rootQuestionById = new HashMap<>();
        Map<Long, Set<Long>> answeredQuestionIdsByRoot = new HashMap<>();

        for (ExamAnswer ans : answers) {
            if (ans == null || ans.getIsCorrect() == null || ans.getQuestion() == null || ans.getQuestion().getId() == null) continue;
            Question q = ans.getQuestion();
            boolean isSimilar = q.getPreviousQuestion() != null && q.getPreviousQuestion().getId() != null;
            Question rootQ = isSimilar ? q.getPreviousQuestion() : q;
            Long rootId = rootQ.getId();
            if (rootId == null) continue;

            if (!rootQuestionById.containsKey(rootId) || (!isSimilar && q.getDifficulty() != null)) {
                rootQuestionById.put(rootId, rootQ);
            }
            answeredQuestionIdsByRoot.computeIfAbsent(rootId, k -> new LinkedHashSet<>()).add(q.getId());
            answeredQuestionIdsByRoot.get(rootId).add(rootId);

            // Gom các câu trả lời theo cặp (câu hỏi gốc, lượt làm bài) để đánh giá theo từng cụm câu hỏi
            Long attemptId = ans.getAttempt() != null && ans.getAttempt().getId() != null ? ans.getAttempt().getId() : 0L;
            bucketsByRoot
                .computeIfAbsent(rootId, k -> new LinkedHashMap<>())
                .computeIfAbsent(attemptId, AttemptClusterBucket::new)
                .record(ans, isSimilar);
        }

        List<EvaluatedCluster> clusters = new ArrayList<>(bucketsByRoot.size());
        Set<Long> allQuestionIds = new LinkedHashSet<>();

        for (Map.Entry<Long, Map<Long, AttemptClusterBucket>> entry : bucketsByRoot.entrySet()) {
            Long rootId = entry.getKey();
            AttemptClusterBucket latest = null;
            for (AttemptClusterBucket b : entry.getValue().values()) {
                if (
                    latest == null ||
                    b.latestAt.isAfter(latest.latestAt) ||
                    (b.latestAt.equals(latest.latestAt) && b.attemptId >= latest.attemptId)
                ) {
                    latest = b;
                }
            }
            if (latest == null) continue;
            Question rootQ = rootQuestionById.get(rootId);
            Integer diff = rootQ != null ? rootQ.getDifficulty() : null;
            DifficultyTier tier =
                diff != null && diff <= 2 ? DifficultyTier.EASY : diff != null && diff >= 4 ? DifficultyTier.HARD : DifficultyTier.MEDIUM;
            Set<Long> qIds = answeredQuestionIdsByRoot.getOrDefault(rootId, Set.of(rootId));
            allQuestionIds.addAll(qIds);
            // Chọn lượt làm bài gần nhất cho mỗi câu hỏi gốc, phân loại tầng Dễ/TB/Khó và quy đổi điểm cụm câu
            clusters.add(new EvaluatedCluster(rootId, qIds, tier, latest.resolveCredit(), latest.lesson));
        }

        Map<Long, Set<Long>> questionToNodeIds = new HashMap<>();
        if (!allQuestionIds.isEmpty()) {
            List<QuestionKnowledgeLink> links = questionKnowledgeLinkRepository.findByQuestionIdInOrderByIdAsc(allQuestionIds);
            if (links != null) {
                for (QuestionKnowledgeLink link : links) {
                    if (
                        link.getQuestion() != null &&
                        link.getQuestion().getId() != null &&
                        link.getKnowledgeNode() != null &&
                        link.getKnowledgeNode().getId() != null
                    ) {
                        // Nạp ánh xạ từ câu hỏi sang các node kiến thức liên kết trong ngân hàng câu hỏi
                        questionToNodeIds
                            .computeIfAbsent(link.getQuestion().getId(), k -> new LinkedHashSet<>())
                            .add(link.getKnowledgeNode().getId());
                    }
                }
            }
        }

        Map<Long, List<EvaluatedCluster>> clustersByNodeId = new HashMap<>();
        for (EvaluatedCluster cluster : clusters) {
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
                Lesson les = cluster.lesson();
                if (les.getKnowledgeNodes() != null && Hibernate.isInitialized(les.getKnowledgeNodes())) {
                    for (KnowledgeNode kn : les.getKnowledgeNodes()) {
                        if (kn != null && kn.getId() != null) knIds.add(kn.getId());
                    }
                }
                if (knIds.isEmpty() && les.getKnowledgeNode() != null && les.getKnowledgeNode().getId() != null) {
                    knIds.add(les.getKnowledgeNode().getId());
                }
            }
            // Phân bổ các cụm câu hỏi đã đánh giá về từng node kiến thức tương ứng (ưu tiên liên kết câu hỏi, fallback về bài học)
            for (Long knId : knIds) {
                clustersByNodeId.computeIfAbsent(knId, k -> new ArrayList<>()).add(cluster);
            }
        }

        Map<Long, DynamicNodeStats> statsMap = new HashMap<>();
        BigDecimal bayesPriorNumerator = BAYES_PRIOR_SAMPLES_M.multiply(BAYES_PRIOR_MEAN_C);

        for (Map.Entry<Long, List<EvaluatedCluster>> entry : clustersByNodeId.entrySet()) {
            int easyCount = 0;
            int mediumCount = 0;
            int hardCount = 0;
            BigDecimal easyCredit = ZERO_CREDIT;
            BigDecimal mediumCredit = ZERO_CREDIT;
            BigDecimal hardCredit = ZERO_CREDIT;

            for (EvaluatedCluster c : entry.getValue()) {
                switch (c.tier()) {
                    case EASY -> {
                        easyCount++;
                        easyCredit = easyCredit.add(c.credit());
                    }
                    case MEDIUM -> {
                        mediumCount++;
                        mediumCredit = mediumCredit.add(c.credit());
                    }
                    case HARD -> {
                        hardCount++;
                        hardCredit = hardCredit.add(c.credit());
                    }
                }
            }

            int total = easyCount + mediumCount + hardCount;
            if (total == 0) continue;

            BigDecimal activeWeightSum = BigDecimal.ZERO;
            BigDecimal weightedRawSum = BigDecimal.ZERO;
            BigDecimal weightedBayesSum = BigDecimal.ZERO;

            // Cộng dồn điểm thô và điểm làm mượt Bayesian theo trọng số từng tầng (Dễ 50% - Trung bình 35% - Khó 15%)
            if (easyCount > 0) {
                activeWeightSum = activeWeightSum.add(WEIGHT_EASY);
                weightedRawSum = weightedRawSum.add(
                    WEIGHT_EASY.multiply(easyCredit.divide(BigDecimal.valueOf(easyCount), 10, RoundingMode.HALF_UP))
                );
                weightedBayesSum = weightedBayesSum.add(
                    WEIGHT_EASY.multiply(
                        easyCredit
                            .add(bayesPriorNumerator)
                            .divide(BigDecimal.valueOf(easyCount).add(BAYES_PRIOR_SAMPLES_M), 10, RoundingMode.HALF_UP)
                    )
                );
            }
            if (mediumCount > 0) {
                activeWeightSum = activeWeightSum.add(WEIGHT_MEDIUM);
                weightedRawSum = weightedRawSum.add(
                    WEIGHT_MEDIUM.multiply(mediumCredit.divide(BigDecimal.valueOf(mediumCount), 10, RoundingMode.HALF_UP))
                );
                weightedBayesSum = weightedBayesSum.add(
                    WEIGHT_MEDIUM.multiply(
                        mediumCredit
                            .add(bayesPriorNumerator)
                            .divide(BigDecimal.valueOf(mediumCount).add(BAYES_PRIOR_SAMPLES_M), 10, RoundingMode.HALF_UP)
                    )
                );
            }
            if (hardCount > 0) {
                activeWeightSum = activeWeightSum.add(WEIGHT_HARD);
                weightedRawSum = weightedRawSum.add(
                    WEIGHT_HARD.multiply(hardCredit.divide(BigDecimal.valueOf(hardCount), 10, RoundingMode.HALF_UP))
                );
                weightedBayesSum = weightedBayesSum.add(
                    WEIGHT_HARD.multiply(
                        hardCredit
                            .add(bayesPriorNumerator)
                            .divide(BigDecimal.valueOf(hardCount).add(BAYES_PRIOR_SAMPLES_M), 10, RoundingMode.HALF_UP)
                    )
                );
            }

            BigDecimal mastery = weightedRawSum
                .multiply(HUNDRED)
                .divide(activeWeightSum, 2, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(HUNDRED);
            BigDecimal bayes = weightedBayesSum
                .multiply(HUNDRED)
                .divide(activeWeightSum, 2, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(HUNDRED);

            int tiers = (easyCount > 0 ? 1 : 0) + (mediumCount > 0 ? 1 : 0) + (hardCount > 0 ? 1 : 0);
            String conf = total >= 20 && tiers >= 3 ? "HIGH" : total >= 5 && tiers >= 2 ? "DEVELOPING" : "NEW";

            // Chuẩn hóa điểm mastery và Bayesian về thang 0-100 rồi lưu vào bảng thống kê động theo từng nodeId
            statsMap.put(
                entry.getKey(),
                new DynamicNodeStats(
                    mastery,
                    bayes,
                    total,
                    easyCount,
                    mediumCount,
                    hardCount,
                    easyCredit.setScale(2, RoundingMode.HALF_UP),
                    mediumCredit.setScale(2, RoundingMode.HALF_UP),
                    hardCredit.setScale(2, RoundingMode.HALF_UP),
                    conf
                )
            );
        }
        return statsMap;
    }

    // ==================== AI Roadmap Analysis & History ====================

    // Hàm kiểm tra cấu hình AI endpoint đã được bật và có đủ thông tin hợp lệ hay chưa
    private boolean isAiEndpointConfigured() {
        return (
            aiEnabled &&
            aiBaseUrl != null &&
            !aiBaseUrl.isBlank() &&
            aiApiKey != null &&
            !aiApiKey.isBlank() &&
            !"dummy".equalsIgnoreCase(aiApiKey.trim()) &&
            !"disabled".equalsIgnoreCase(aiApiKey.trim())
        );
    }

    // Hàm gọi LLM để sinh nhận xét chi tiết và gợi ý lộ trình học tập từ dữ liệu baseline
    private StudentRoadmapDTO.AiRoadmapAnalysisResponse callLlmForRoadmapAnalysis(
        StudentRoadmapDTO.AiRoadmapAnalysisResponse baseline,
        List<TagWithContext> practicedTags,
        String scopeTitle,
        String studentName
    ) throws Exception {
        // Gọi hàm chuẩn hóa URL endpoint để gửi request tới LLM
        String endpoint = buildChatEndpoint(aiBaseUrl);

        BigDecimal sumMastery = BigDecimal.ZERO;
        int totalQuestionsAnswered = 0;
        List<Map<String, Object>> practicedTagPayloads = new ArrayList<>(practicedTags.size());

        for (TagWithContext tc : practicedTags) {
            StudentRoadmapDTO.KnowledgeTagItem tag = tc.tag();
            BigDecimal m = tag.getMasteryScore() != null ? tag.getMasteryScore() : BigDecimal.ZERO;
            BigDecimal b = tag.getBayesianMasteryScore() != null ? tag.getBayesianMasteryScore() : m;
            sumMastery = sumMastery.add(m);
            totalQuestionsAnswered += tag.getEvidenceCount();

            // Gọi hàm định dạng tỉ lệ điểm tín chỉ theo từng mức độ Dễ/TB/Khó để đưa vào prompt cho AI
            Map<String, String> tiersMap = new LinkedHashMap<>();
            tiersMap.put("easy", formatTierRatio(tag.getEasyCredit(), tag.getEasyCount()));
            tiersMap.put("medium", formatTierRatio(tag.getMediumCredit(), tag.getMediumCount()));
            tiersMap.put("hard", formatTierRatio(tag.getHardCredit(), tag.getHardCount()));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nodeId", tag.getNodeId());
            item.put("grade", tc.gradeLevel());
            item.put("semester", tc.semester());
            item.put("chapter", tc.chapterTitle());
            item.put("title", tag.getTitle());
            item.put("masteryScore", m.setScale(2, RoundingMode.HALF_UP));
            item.put("bayesianMasteryScore", b.setScale(2, RoundingMode.HALF_UP));
            item.put("evidenceCount", tag.getEvidenceCount());
            item.put("tiers", tiersMap);
            item.put("prerequisites", tag.getPrerequisiteTitles() != null ? tag.getPrerequisiteTitles() : List.of());
            // Đóng gói thông tin chi tiết từng tag đã học (điểm, tỉ lệ Dễ/TB/Khó, tiên quyết) vào payload gửi AI
            practicedTagPayloads.add(item);
        }

        BigDecimal overallAvgMastery = practicedTags.isEmpty()
            ? BigDecimal.ZERO
            : sumMastery.divide(BigDecimal.valueOf(practicedTags.size()), 2, RoundingMode.HALF_UP);

        List<Map<String, Object>> candidateStepPayloads = new ArrayList<>(baseline.getRecommendedSteps().size());
        for (StudentRoadmapDTO.RecommendedStep step : baseline.getRecommendedSteps()) {
            Map<String, Object> sMap = new LinkedHashMap<>();
            sMap.put("priority", step.getPriority());
            sMap.put("nodeId", step.getNodeId());
            sMap.put("title", step.getNodeTitle());
            sMap.put("grade", step.getGradeLevel());
            sMap.put("semester", step.getSemester());
            sMap.put("actionType", step.getActionType());
            sMap.put(
                "currentMastery",
                step.getCurrentMastery() != null ? step.getCurrentMastery().setScale(2, RoundingMode.HALF_UP) : null
            );
            // Đóng gói danh sách các bước ôn tập ứng viên (độ ưu tiên, loại hành động) để AI viết lý do đề xuất
            candidateStepPayloads.add(sMap);
        }

        Map<String, Object> payloadObj = new LinkedHashMap<>();
        payloadObj.put("studentName", studentName);
        payloadObj.put("scope", scopeTitle);
        payloadObj.put("overallAverageMastery", overallAvgMastery);
        payloadObj.put("practicedTagCount", practicedTags.size());
        payloadObj.put("totalQuestionsAnswered", totalQuestionsAnswered);
        payloadObj.put("practicedTags", practicedTagPayloads);
        payloadObj.put("candidateSteps", candidateStepPayloads);

        String userPayload = objectMapper.writeValueAsString(payloadObj);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", aiModel);
        body.put(
            "messages",
            List.of(Map.of("role", "system", "content", ROADMAP_AI_SYSTEM_PROMPT), Map.of("role", "user", "content", userPayload))
        );
        body.put("temperature", 0.25);
        body.put("max_tokens", 1200);

        LOG.info("Calling AI Roadmap LLM at {} (model={}, payloadChars={})", endpoint, aiModel, userPayload.length());

        String rawResponse = restClient
            .post()
            .uri(endpoint)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + aiApiKey.trim())
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(String.class);

        JsonNode root = objectMapper.readTree(rawResponse);
        String content = root.path("choices").path(0).path("message").path("content").asString("");
        // Gọi hàm làm sạch chuỗi JSON trả về từ LLM trước khi parse
        String cleaned = stripCodeFence(content);
        JsonNode parsed = objectMapper.readTree(cleaned);

        String overall = parsed.path("overallSummary").asString(baseline.getOverallSummary());
        // Gọi hàm đọc mảng chuỗi JSON để lấy điểm mạnh, điểm yếu và lý do gợi ý (fallback về baseline nếu thiếu)
        List<String> strengths = readStringArray(parsed.path("strengths"), baseline.getStrengths());
        List<String> weaknesses = readStringArray(parsed.path("weaknesses"), baseline.getWeaknesses());
        List<String> stepReasons = readStringArray(parsed.path("stepReasons"), List.of());

        List<StudentRoadmapDTO.RecommendedStep> enrichedSteps = new ArrayList<>();
        for (int i = 0; i < baseline.getRecommendedSteps().size(); i++) {
            StudentRoadmapDTO.RecommendedStep step = baseline.getRecommendedSteps().get(i);
            if (i < stepReasons.size() && stepReasons.get(i) != null && !stepReasons.get(i).isBlank()) {
                step.setReason(stepReasons.get(i));
            }
            // Cập nhật lý do chi tiết do AI sinh ra cho từng bước gợi ý và đưa vào danh sách kết quả
            enrichedSteps.add(step);
        }

        return StudentRoadmapDTO.AiRoadmapAnalysisResponse.builder()
            .generatedAt(Instant.now())
            .aiPowered(true)
            .subjectId(baseline.getSubjectId())
            .scopeTitle(scopeTitle)
            .overallSummary(overall)
            .strengths(strengths)
            .weaknesses(weaknesses)
            .strengthTags(baseline.getStrengthTags())
            .weaknessTags(baseline.getWeaknessTags())
            .recommendedSteps(enrichedSteps)
            .build();
    }

    // Hàm xây dựng bản phân tích lộ trình theo quy tắc cố định để làm baseline hoặc fallback khi không dùng AI
    private StudentRoadmapDTO.AiRoadmapAnalysisResponse buildDeterministicAnalysis(
        StudentRoadmapDTO.RoadmapTreeResponse tree,
        String scopeTitle,
        int totalTags,
        int practicedCount,
        List<String> strengths,
        List<String> weaknesses,
        List<StudentRoadmapDTO.AnalysisTagRef> strengthTags,
        List<StudentRoadmapDTO.AnalysisTagRef> weaknessTags,
        List<StudentRoadmapDTO.RecommendedStep> rawSteps
    ) {
        List<StudentRoadmapDTO.RecommendedStep> numberedSteps = new ArrayList<>();
        for (int i = 0; i < rawSteps.size(); i++) {
            StudentRoadmapDTO.RecommendedStep s = rawSteps.get(i);
            s.setPriority(i + 1);
            // Đánh số thứ tự ưu tiên (từ 1) cho danh sách các bước gợi ý lộ trình
            numberedSteps.add(s);
        }

        // Tạo đoạn tóm tắt tổng quan tình hình học tập dựa trên số bài đã luyện tập và điểm trung bình
        String summary;
        if (practicedCount == 0) {
            summary = String.format(
                "Học sinh %s hiện chưa có dữ liệu làm câu hỏi luyện tập trong phạm vi %s. Hãy bắt đầu làm bài luyện tập trong khóa học để hệ thống ghi nhận mức độ nắm vững kiến thức.",
                tree.getStudent().getDisplayName(),
                scopeTitle
            );
        } else {
            BigDecimal avg = tree.getOverallStats().getAverageMastery();
            // Gọi hàm định dạng số thập phân để hiển thị điểm trung bình trong câu tóm tắt
            summary = String.format(
                "Trong phạm vi %s, %s đã luyện tập %d đơn vị kiến thức với mức độ hiểu trung bình đạt %s%% (tính theo trọng số phân tầng Dễ 50%% · Trung bình 35%% · Khó 15%%). %s",
                scopeTitle,
                tree.getStudent().getDisplayName(),
                practicedCount,
                formatDecimal(avg),
                weaknesses.isEmpty()
                    ? "Các chủ đề đã luyện tập đều đạt ngưỡng vững chắc (≥ 80%), có thể tự tin học sang các bài tiếp theo!"
                    : "Cần ưu tiên củng cố các đơn vị kiến thức chưa đạt 80% bên dưới trước khi học sang chương mới."
            );
        }

        return StudentRoadmapDTO.AiRoadmapAnalysisResponse.builder()
            .generatedAt(Instant.now())
            .aiPowered(false)
            .subjectId(tree.getSubjectId())
            .scopeTitle(scopeTitle)
            .overallSummary(summary)
            .strengths(
                strengths.isEmpty() && practicedCount > 0
                    ? List.of("Đã bắt đầu hình thành thói quen luyện tập câu hỏi theo chủ đề.")
                    : strengths
            )
            .weaknesses(weaknesses)
            .strengthTags(strengthTags != null ? strengthTags : List.of())
            .weaknessTags(weaknessTags != null ? weaknessTags : List.of())
            .recommendedSteps(numberedSteps)
            .build();
    }

    // Hàm lưu kết quả phân tích lộ trình xuống bảng lịch sử trong cơ sở dữ liệu
    private void persistAnalysisHistory(
        User student,
        Long subjectId,
        Integer gradeLevel,
        StudentRoadmapDTO.AiRoadmapAnalysisResponse response
    ) {
        if (studentRoadmapAnalysisRepository == null || student == null || subjectId == null) return;
        try {
            // Truy vấn thông tin môn học theo mã được chọn để lấy mã và tên môn trả về cho giao diện
            Subject subject = subjectRepository.findById(subjectId).orElse(null);
            if (subject == null) return;
            String login = SecurityUtils.getCurrentUserLogin().orElse(student.getLogin());
            User actor = userRepository.findOneWithAuthoritiesByLogin(login).orElse(student);

            StudentRoadmapAnalysis entity = new StudentRoadmapAnalysis();
            entity.setStudent(student);
            entity.setRequestedBy(actor);
            entity.setSubject(subject);
            entity.setGradeLevel(gradeLevel);
            entity.setScopeTitle(response.getScopeTitle());
            entity.setAiPowered(response.isAiPowered());
            entity.setModelName(response.getModelName());
            entity.setOverallSummary(response.getOverallSummary());
            entity.setResultJson(objectMapper.writeValueAsString(response));
            entity.setCreatedAt(response.getGeneratedAt() != null ? response.getGeneratedAt() : Instant.now());

            StudentRoadmapAnalysis saved = studentRoadmapAnalysisRepository.save(entity);
            response.setAnalysisId(saved.getId());
        } catch (Exception ex) {
            LOG.warn("Could not persist roadmap analysis history: {}", ex.getMessage());
        }
    }

    // Hàm chuyển đổi bản ghi lịch sử StudentRoadmapAnalysis từ DB sang DTO AiRoadmapAnalysisResponse
    private StudentRoadmapDTO.AiRoadmapAnalysisResponse deserializeHistoryRow(StudentRoadmapAnalysis row, Long subjectId) {
        try {
            StudentRoadmapDTO.AiRoadmapAnalysisResponse parsed = objectMapper.readValue(
                row.getResultJson(),
                StudentRoadmapDTO.AiRoadmapAnalysisResponse.class
            );
            parsed.setAnalysisId(row.getId());
            if (parsed.getGeneratedAt() == null) parsed.setGeneratedAt(row.getCreatedAt());
            if (parsed.getAiPowered() == null) parsed.setAiPowered(row.isAiPowered());
            if (parsed.getModelName() == null) parsed.setModelName(row.getModelName());
            if (parsed.getSubjectId() == null) parsed.setSubjectId(subjectId);
            if (parsed.getGradeLevel() == null) parsed.setGradeLevel(row.getGradeLevel());
            if (parsed.getScopeTitle() == null) parsed.setScopeTitle(row.getScopeTitle());
            if (parsed.getStrengths() == null) parsed.setStrengths(List.of());
            if (parsed.getWeaknesses() == null) parsed.setWeaknesses(List.of());
            if (parsed.getStrengthTags() == null) parsed.setStrengthTags(List.of());
            if (parsed.getWeaknessTags() == null) parsed.setWeaknessTags(List.of());
            if (parsed.getRecommendedSteps() == null) parsed.setRecommendedSteps(List.of());
            return parsed;
        } catch (Exception ex) {
            LOG.warn("Could not deserialize roadmap analysis history id={}: {}", row.getId(), ex.getMessage());
            return StudentRoadmapDTO.AiRoadmapAnalysisResponse.builder()
                .analysisId(row.getId())
                .generatedAt(row.getCreatedAt())
                .aiPowered(row.isAiPowered())
                .modelName(row.getModelName())
                .subjectId(subjectId)
                .gradeLevel(row.getGradeLevel())
                .scopeTitle(row.getScopeTitle())
                .overallSummary(row.getOverallSummary())
                .strengths(List.of())
                .weaknesses(List.of())
                .strengthTags(List.of())
                .weaknessTags(List.of())
                .recommendedSteps(List.of())
                .build();
        }
    }

    // ==================== Formatting & Parsing Utilities ====================

    // Hàm chuẩn hóa đường dẫn URL endpoint /chat/completions từ baseUrl cấu hình
    private String buildChatEndpoint(String baseUrl) {
        String normalized = baseUrl.trim();
        if (normalized.contains("/openai/")) {
            return normalized.endsWith("/") ? normalized + "chat/completions" : normalized + "/chat/completions";
        }
        if (normalized.endsWith("/v1/")) return normalized + "chat/completions";
        if (normalized.endsWith("/")) return normalized + "v1/chat/completions";
        return (normalized + "/v1/chat/completions").replace("/v1/v1/", "/v1/");
    }

    // Hàm làm sạch phản hồi văn bản từ LLM (bỏ thẻ <think>, code fence và trích xuất phần JSON)
    private String stripCodeFence(String raw) {
        if (raw == null) return "{}";
        String cleaned = THINK_BLOCK_PATTERN.matcher(raw).replaceAll("").trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline > 0) cleaned = cleaned.substring(firstNewline + 1);
            if (cleaned.endsWith("```")) cleaned = cleaned.substring(0, cleaned.length() - 3);
            cleaned = cleaned.trim();
        }
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return cleaned.substring(firstBrace, lastBrace + 1);
        }
        return cleaned;
    }

    // Hàm đọc danh sách chuỗi từ một mảng JsonNode, trả về fallback nếu dữ liệu rỗng hoặc không hợp lệ
    private List<String> readStringArray(JsonNode node, List<String> fallback) {
        if (node == null || !node.isArray()) return fallback;
        List<String> list = new ArrayList<>();
        for (JsonNode item : node) {
            String val = item.asString("");
            if (val != null && !val.isBlank()) list.add(val.trim());
        }
        return list.isEmpty() ? fallback : list;
    }

    // Hàm định dạng tỉ lệ điểm tín chỉ trên tổng số câu theo từng mức độ (ví dụ: 4.2/5)
    private String formatTierRatio(BigDecimal credit, Integer count) {
        int c = count != null ? count : 0;
        if (c <= 0) return "0/0";
        if (credit == null) return "0/" + c;
        BigDecimal normalized = credit.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        String credStr = normalized.scale() <= 0 ? normalized.toPlainString() : normalized.toPlainString();
        return credStr + "/" + c;
    }

    // Hàm định dạng số thập phân BigDecimal làm tròn 1 chữ số và bỏ số 0 thừa ở cuối
    private String formatDecimal(BigDecimal value) {
        if (value == null) return "0";
        BigDecimal stripped = value.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros();
        return stripped.scale() <= 0 ? stripped.toPlainString() : value.setScale(1, RoundingMode.HALF_UP).toPlainString();
    }
}
