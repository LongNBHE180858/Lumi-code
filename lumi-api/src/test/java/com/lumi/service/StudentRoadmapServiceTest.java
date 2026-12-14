package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.KnowledgeGraphEdgeDTO;
import com.lumi.service.dto.StudentRoadmapDTO;
import com.lumi.service.impl.StudentRoadmapServiceImpl;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class StudentRoadmapServiceTest {

    @Mock
    UserRepository userRepository;

    @Mock
    ParentStudentLinkRepository parentStudentLinkRepository;

    @Mock
    SubjectRepository subjectRepository;

    @Mock
    GradeRepository gradeRepository;

    @Mock
    KnowledgeNodeRepository knowledgeNodeRepository;

    @Mock
    KnowledgeEdgeRepository knowledgeEdgeRepository;

    @Mock
    StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;

    @Mock
    ExamAnswerRepository examAnswerRepository;

    @Mock
    QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;

    @Mock
    LessonRepository lessonRepository;

    @Mock
    CourseEnrollmentRepository courseEnrollmentRepository;

    @Mock
    KnowledgeGraphService knowledgeGraphService;

    @Mock
    StudentRoadmapAnalysisRepository studentRoadmapAnalysisRepository;

    private StudentRoadmapServiceImpl service;

    private User studentUser;
    private User parentUser;
    private Subject mathSubject;
    private Grade grade1;

    @BeforeEach
    void setup() {
        service = new StudentRoadmapServiceImpl(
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
            studentRoadmapAnalysisRepository,
            new JsonMapper(),
            true,
            "",
            "",
            "gemini-flash-lite-latest",
            180000
        );

        Authority studentAuth = new Authority();
        studentAuth.setName(AuthoritiesConstants.STUDENT);
        studentUser = new User();
        studentUser.setId(10L);
        studentUser.setLogin("hs_nam");
        studentUser.setFirstName("Nam");
        studentUser.setLastName("Nguyễn");
        studentUser.setActivated(true);
        studentUser.setAuthorities(Set.of(studentAuth));

        Authority parentAuth = new Authority();
        parentAuth.setName(AuthoritiesConstants.PARENT);
        parentUser = new User();
        parentUser.setId(20L);
        parentUser.setLogin("ph_lan");
        parentUser.setFirstName("Lan");
        parentUser.setLastName("Trần");
        parentUser.setActivated(true);
        parentUser.setAuthorities(Set.of(parentAuth));

        mathSubject = new Subject().id(1L).name("Toán học");
        grade1 = new Grade().id(101L).level(1).name("Lớp 1");

        lenient().when(examAnswerRepository.findGradedLearningAnswersByStudentId(anyLong())).thenReturn(List.of());
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void mockAuthenticated(String login, String role) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(login, "token", List.of(new SimpleGrantedAuthority(role)))
        );
    }

    @Test
    void getRoadmapTree_RollsUpPracticedTagsAverageAndCoverageAcrossChapterSemesterAndGrade() {
        mockAuthenticated("hs_nam", AuthoritiesConstants.STUDENT);
        when(userRepository.findOneWithAuthoritiesByLogin("hs_nam")).thenReturn(Optional.of(studentUser));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));
        when(gradeRepository.findAllByOrderByLevelAsc()).thenReturn(List.of(grade1));

        KnowledgeNode chapter1 = new KnowledgeNode()
            .id(1000L)
            .title("Chương 1: Các số đến 10")
            .type("TOPIC")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(1);
        KnowledgeNode tag1 = new KnowledgeNode()
            .id(1001L)
            .title("Bài 1: Các số 0, 1, 2, 3")
            .type("LESSON")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(2);
        KnowledgeNode tag2 = new KnowledgeNode()
            .id(1002L)
            .title("Bài 2: Các số 4, 5")
            .type("LESSON")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(3);
        KnowledgeNode tag3 = new KnowledgeNode()
            .id(1003L)
            .title("Bài 3: Các số 6, 7, 8, 9, 10")
            .type("LESSON")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(4);

        when(knowledgeNodeRepository.findAllWithSubjectBySubjectId(1L)).thenReturn(List.of(chapter1, tag1, tag2, tag3));
        when(knowledgeEdgeRepository.findAllBySubjectId(1L)).thenReturn(
            List.of(
                new KnowledgeEdge().fromNode(chapter1).toNode(tag1).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS),
                new KnowledgeEdge().fromNode(chapter1).toNode(tag2).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS),
                new KnowledgeEdge().fromNode(chapter1).toNode(tag3).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)
            )
        );

        // Bài 1: 80%, Bài 2: 50%, Bài 3: chưa luyện tập => Trung bình cộng chia đều 2 bài đã làm = (80 + 50)/2 = 65.00%, độ phủ 2/3
        StudentKnowledgeProgress p1 = new StudentKnowledgeProgress()
            .student(studentUser)
            .knowledgeNode(tag1)
            .masteryScore(new BigDecimal("80.00"))
            .evidenceCount(6);
        StudentKnowledgeProgress p2 = new StudentKnowledgeProgress()
            .student(studentUser)
            .knowledgeNode(tag2)
            .masteryScore(new BigDecimal("50.00"))
            .evidenceCount(4);
        when(studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(eq(10L), anyCollection())).thenReturn(
            List.of(p1, p2)
        );

        StudentRoadmapDTO.RoadmapTreeResponse tree = service.getRoadmapTree(1L, null);

        // Chỉ hiển thị cố định các Lớp, Học kỳ, Chương và Tag đã có % luyện tập (ẩn hoàn toàn Bài 3 và các Lớp/HK chưa làm)
        assertThat(tree.getGrades()).hasSize(1);
        StudentRoadmapDTO.GradeNode g1 = tree.getGrades().get(0);
        assertThat(g1.getGradeLevel()).isEqualTo(1);
        assertThat(g1.getStats().getAverageMastery()).isEqualByComparingTo("65.00");
        assertThat(g1.getStats().getPracticedTagCount()).isEqualTo(2);
        assertThat(g1.getStats().getTotalTagCount()).isEqualTo(2);
        assertThat(g1.getStats().getMasteredTagCount()).isEqualTo(1);
        assertThat(g1.getStats().getTotalEvidenceCount()).isEqualTo(10);

        assertThat(g1.getSemesters()).hasSize(1);
        StudentRoadmapDTO.SemesterNode sem1 = g1.getSemesters().get(0);
        assertThat(sem1.getSemester()).isEqualTo(1);
        assertThat(sem1.getStats().getAverageMastery()).isEqualByComparingTo("65.00");
        assertThat(sem1.getChapters()).hasSize(1);
        assertThat(sem1.getChapters().get(0).getTags()).hasSize(2);
    }

    @Test
    void parentAccess_AllowsLinkedChildAndRejectsUnlinkedStudent() {
        mockAuthenticated("ph_lan", AuthoritiesConstants.PARENT);
        when(userRepository.findOneWithAuthoritiesByLogin("ph_lan")).thenReturn(Optional.of(parentUser));

        ParentStudentLink activeLink = new ParentStudentLink()
            .id(1L)
            .parent(parentUser)
            .student(studentUser)
            .status("LINKED")
            .relationshipType("MOTHER");
        when(parentStudentLinkRepository.findByParentIdWithStudent(20L)).thenReturn(List.of(activeLink));
        when(subjectRepository.findAll()).thenReturn(List.of(mathSubject));

        StudentRoadmapDTO.RoadmapContextResponse ctx = service.getRoadmapContext(null);
        assertThat(ctx.getViewerRole()).isEqualTo("PARENT");
        assertThat(ctx.getLinkedStudents()).hasSize(1);
        assertThat(ctx.getSelectedStudent().getStudentId()).isEqualTo(10L);

        assertThatThrownBy(() -> service.getRoadmapContext(999L))
            .isInstanceOf(ResponseStatusException.class)
            .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void analyzeRoadmap_GeneratesDiagnosticSummaryAndPrioritizedSteps() {
        mockAuthenticated("hs_nam", AuthoritiesConstants.STUDENT);
        when(userRepository.findOneWithAuthoritiesByLogin("hs_nam")).thenReturn(Optional.of(studentUser));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));
        when(gradeRepository.findAllByOrderByLevelAsc()).thenReturn(List.of(grade1));

        KnowledgeNode weakTag = new KnowledgeNode()
            .id(1002L)
            .title("Phép trừ trong phạm vi 10")
            .type("LESSON")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(1);
        when(knowledgeNodeRepository.findAllWithSubjectBySubjectId(1L)).thenReturn(List.of(weakTag));
        when(knowledgeEdgeRepository.findAllBySubjectId(1L)).thenReturn(List.of());

        StudentKnowledgeProgress weakProg = new StudentKnowledgeProgress()
            .student(studentUser)
            .knowledgeNode(weakTag)
            .masteryScore(new BigDecimal("45.00"))
            .bayesianMasteryScore(new BigDecimal("47.50"))
            .evidenceCount(5);
        when(studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(eq(10L), anyCollection())).thenReturn(
            List.of(weakProg)
        );

        Course course = new Course().id(55L).title("Toán Lớp 1 Cơ bản").isSystemCourse(true);
        Chapter ch = new Chapter().id(66L).course(course);
        Lesson les = new Lesson().id(77L).chapter(ch).title("Bài học Phép trừ").knowledgeNode(weakTag);
        when(lessonRepository.findActivePublishedLessonsByKnowledgeNodeIds(anyCollection())).thenReturn(List.of(les));
        when(courseEnrollmentRepository.existsByStudentIdAndCourseId(10L, 55L)).thenReturn(true);

        StudentRoadmapDTO.AiRoadmapAnalysisResponse analysis = service.analyzeRoadmap(
            new StudentRoadmapDTO.AiRoadmapAnalysisRequest(null, 1L, 1)
        );

        assertThat(analysis.getOverallSummary()).contains("45%");
        assertThat(analysis.getWeaknesses()).isNotEmpty();
        assertThat(analysis.getRecommendedSteps()).hasSize(1);
        assertThat(analysis.getRecommendedSteps().get(0).getActionType()).isEqualTo("REMEDIATE");
        assertThat(analysis.getRecommendedSteps().get(0).getSuggestedCourseId()).isEqualTo(55L);
        assertThat(analysis.getRecommendedSteps().get(0).getSuggestedLessonId()).isEqualTo(77L);
        assertThat(analysis.getRecommendedSteps().get(0).isEnrolled()).isTrue();
    }

    @Test
    void analyzeRoadmap_SendsRichTierAndPrerequisitePayloadToQwenAndStripsThinkTags() throws Exception {
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        JsonMapper mapper = new JsonMapper();
        HttpServer mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockServer.createContext("/v1/chat/completions", exchange -> {
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));

            String innerJson = mapper.writeValueAsString(
                java.util.Map.of(
                    "overallSummary",
                    "Nam nắm chắc Bài 1 (100%) nhưng cần vá tầng Dễ ở Bài 2 (45%).",
                    "strengths",
                    List.of("Nắm vững Bài 1: Đơn thức (100%)"),
                    "weaknesses",
                    List.of("Hổng tầng Dễ ở Bài 2: Đa thức (45%)"),
                    "stepReasons",
                    List.of("Cần ôn lại định nghĩa đa thức ở tầng Dễ trước.", "Mở rộng sang Bài 3 sau khi đạt 80% Bài 2.")
                )
            );
            String llmContent = "<think>Phân tích tầng Dễ và quan hệ tiên quyết...</think>\n```json\n" + innerJson + "\n```";
            String openAiResp = mapper.writeValueAsString(
                java.util.Map.of(
                    "choices",
                    List.of(java.util.Map.of("index", 0, "message", java.util.Map.of("role", "assistant", "content", llmContent)))
                )
            );
            byte[] bytes = openAiResp.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        mockServer.start();

        try {
            int port = mockServer.getAddress().getPort();
            StudentRoadmapServiceImpl aiService = new StudentRoadmapServiceImpl(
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
                studentRoadmapAnalysisRepository,
                mapper,
                true,
                "http://127.0.0.1:" + port + "/v1/",
                "lumi-local",
                "qwen3-8b-roadmap",
                10000
            );

            mockAuthenticated("hs_nam", AuthoritiesConstants.STUDENT);
            when(userRepository.findOneWithAuthoritiesByLogin("hs_nam")).thenReturn(Optional.of(studentUser));
            when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));
            Grade grade8 = new Grade().id(108L).level(8).name("Lớp 8");
            when(gradeRepository.findAllByOrderByLevelAsc()).thenReturn(List.of(grade8));

            KnowledgeNode ch1 = new KnowledgeNode()
                .id(2000L)
                .title("Chương I: Đa thức")
                .type("CHAPTER")
                .subject(mathSubject)
                .grade(grade8)
                .semester(1)
                .orderIndex(1);
            KnowledgeNode tag1 = new KnowledgeNode()
                .id(2001L)
                .title("Bài 1: Đơn thức")
                .type("LESSON")
                .subject(mathSubject)
                .grade(grade8)
                .semester(1)
                .orderIndex(2);
            KnowledgeNode tag2 = new KnowledgeNode()
                .id(2002L)
                .title("Bài 2: Đa thức")
                .type("LESSON")
                .subject(mathSubject)
                .grade(grade8)
                .semester(1)
                .orderIndex(3);
            KnowledgeNode tag3Unpracticed = new KnowledgeNode()
                .id(2003L)
                .title("Bài 3: Phép cộng và phép trừ đa thức")
                .type("LESSON")
                .subject(mathSubject)
                .grade(grade8)
                .semester(1)
                .orderIndex(4);

            when(knowledgeNodeRepository.findAllWithSubjectBySubjectId(1L)).thenReturn(List.of(ch1, tag1, tag2, tag3Unpracticed));
            when(knowledgeEdgeRepository.findAllBySubjectId(1L)).thenReturn(
                List.of(
                    new KnowledgeEdge().fromNode(ch1).toNode(tag1).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS),
                    new KnowledgeEdge().fromNode(ch1).toNode(tag2).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS),
                    new KnowledgeEdge().fromNode(ch1).toNode(tag3Unpracticed).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS),
                    new KnowledgeEdge().fromNode(tag1).toNode(tag2).relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE)
                )
            );

            // Tạo câu trả lời thực tế ở Bài 2 (1 câu Dễ sai + gỡ câu tương tự 0.8, 1 câu Dễ sai 0.0 -> easy = 0.8/2)
            ExamAttempt attempt = new ExamAttempt().id(500L).startTime(Instant.parse("2026-11-30T10:00:00Z"));
            Question qEasy1 = new Question().id(301L).difficulty(1);
            Question qEasy1Sim = new Question().id(302L).difficulty(1).previousQuestion(qEasy1);
            Question qEasy2 = new Question().id(303L).difficulty(2);

            ExamAnswer a1 = new ExamAnswer().id(1L).attempt(attempt).question(qEasy1).isCorrect(false).updatedAt(Instant.now());
            ExamAnswer a2 = new ExamAnswer().id(2L).attempt(attempt).question(qEasy1Sim).isCorrect(true).updatedAt(Instant.now());
            ExamAnswer a3 = new ExamAnswer().id(3L).attempt(attempt).question(qEasy2).isCorrect(false).updatedAt(Instant.now());
            when(examAnswerRepository.findGradedLearningAnswersByStudentId(10L)).thenReturn(List.of(a1, a2, a3));
            when(questionKnowledgeLinkRepository.findByQuestionIdInOrderByIdAsc(anyCollection())).thenReturn(
                List.of(
                    new QuestionKnowledgeLink().question(qEasy1).knowledgeNode(tag2),
                    new QuestionKnowledgeLink().question(qEasy2).knowledgeNode(tag2)
                )
            );

            StudentKnowledgeProgress p1 = new StudentKnowledgeProgress()
                .student(studentUser)
                .knowledgeNode(tag1)
                .masteryScore(new BigDecimal("100.00"))
                .bayesianMasteryScore(new BigDecimal("68.75"))
                .evidenceCount(3);
            StudentKnowledgeProgress p2 = new StudentKnowledgeProgress()
                .student(studentUser)
                .knowledgeNode(tag2)
                .masteryScore(new BigDecimal("45.00"))
                .bayesianMasteryScore(new BigDecimal("47.14"))
                .evidenceCount(2);
            when(studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(eq(10L), anyCollection())).thenReturn(
                List.of(p1, p2)
            );
            when(lessonRepository.findActivePublishedLessonsByKnowledgeNodeIds(anyCollection())).thenReturn(List.of());

            StudentRoadmapDTO.AiRoadmapAnalysisResponse res = aiService.analyzeRoadmap(
                new StudentRoadmapDTO.AiRoadmapAnalysisRequest(null, 1L, 8)
            );

            assertThat(res.isAiPowered()).isTrue();
            assertThat(res.getOverallSummary()).contains("Bài 1 (100%)");
            assertThat(res.getRecommendedSteps()).hasSize(2);
            assertThat(res.getRecommendedSteps().get(0).getActionType()).isEqualTo("REMEDIATE");
            assertThat(res.getRecommendedSteps().get(0).getReason()).isEqualTo("Cần ôn lại định nghĩa đa thức ở tầng Dễ trước.");
            assertThat(res.getRecommendedSteps().get(1).getActionType()).isEqualTo("EXPLORE");
            assertThat(res.getRecommendedSteps().get(1).getReason()).isEqualTo("Mở rộng sang Bài 3 sau khi đạt 80% Bài 2.");

            // Kiểm chứng request gửi lên Qwen3-8B Multi-LoRA Server
            assertThat(capturedAuth.get()).isEqualTo("Bearer lumi-local");
            JsonNode reqJson = mapper.readTree(capturedBody.get());
            assertThat(reqJson.path("model").asString()).isEqualTo("qwen3-8b-roadmap");

            JsonNode userPayload = mapper.readTree(reqJson.path("messages").get(1).path("content").asString());
            assertThat(userPayload.path("practicedTagCount").asInt()).isEqualTo(2);
            JsonNode practicedNode2 = userPayload.path("practicedTags").get(1);
            assertThat(practicedNode2.path("title").asString()).isEqualTo("Bài 2: Đa thức");
            assertThat(practicedNode2.path("tiers").path("easy").asString()).isEqualTo("0.8/2");
            assertThat(practicedNode2.path("prerequisites").get(0).asString()).isEqualTo("Bài 1: Đơn thức");
            assertThat(userPayload.path("candidateSteps")).hasSize(2);
        } finally {
            mockServer.stop(0);
        }
    }

    @Test
    void analyzeRoadmap_PersistsHistoryAndFiltersByDayWeekMonthYear() throws Exception {
        mockAuthenticated("hs_nam", AuthoritiesConstants.STUDENT);
        when(userRepository.findOneWithAuthoritiesByLogin("hs_nam")).thenReturn(Optional.of(studentUser));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));
        when(gradeRepository.findAllByOrderByLevelAsc()).thenReturn(List.of(grade1));

        KnowledgeNode tag = new KnowledgeNode()
            .id(1002L)
            .title("Phép trừ trong phạm vi 10")
            .type("LESSON")
            .subject(mathSubject)
            .grade(grade1)
            .semester(1)
            .orderIndex(1);
        when(knowledgeNodeRepository.findAllWithSubjectBySubjectId(1L)).thenReturn(List.of(tag));
        when(knowledgeEdgeRepository.findAllBySubjectId(1L)).thenReturn(List.of());

        StudentKnowledgeProgress prog = new StudentKnowledgeProgress()
            .student(studentUser)
            .knowledgeNode(tag)
            .masteryScore(new BigDecimal("60.00"))
            .bayesianMasteryScore(new BigDecimal("55.00"))
            .evidenceCount(5);
        when(studentKnowledgeProgressRepository.findAllByStudentIdAndKnowledgeNodeIdIn(eq(10L), anyCollection())).thenReturn(List.of(prog));
        when(lessonRepository.findActivePublishedLessonsByKnowledgeNodeIds(anyCollection())).thenReturn(List.of());

        when(studentRoadmapAnalysisRepository.save(any(StudentRoadmapAnalysis.class))).thenAnswer(inv -> {
            StudentRoadmapAnalysis entity = inv.getArgument(0);
            entity.setId(99L);
            return entity;
        });

        StudentRoadmapDTO.AiRoadmapAnalysisResponse savedResp = service.analyzeRoadmap(
            new StudentRoadmapDTO.AiRoadmapAnalysisRequest(null, 1L, 1)
        );
        assertThat(savedResp.getAnalysisId()).isEqualTo(99L);
        verify(studentRoadmapAnalysisRepository).save(any(StudentRoadmapAnalysis.class));

        JsonMapper mapper = new JsonMapper();
        StudentRoadmapAnalysis row = new StudentRoadmapAnalysis();
        row.setId(99L);
        row.setStudent(studentUser);
        row.setRequestedBy(studentUser);
        row.setSubject(mathSubject);
        row.setGradeLevel(1);
        row.setScopeTitle("Toán học · Lớp 1");
        row.setAiPowered(true);
        row.setModelName("qwen3-8b-roadmap");
        row.setOverallSummary("Tóm tắt đã lưu");
        row.setResultJson(mapper.writeValueAsString(savedResp));
        row.setCreatedAt(Instant.parse("2026-12-07T10:00:00Z"));

        when(
            studentRoadmapAnalysisRepository.findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
                eq(10L),
                eq(1L),
                any(),
                any(),
                any()
            )
        ).thenReturn(List.of(row));

        LocalDate anchor = LocalDate.of(2026, 12, 7);
        List<StudentRoadmapDTO.AiRoadmapAnalysisResponse> dayItems = service.getAnalysisHistory(1L, null, "DAY", anchor);
        assertThat(dayItems).hasSize(1);
        assertThat(dayItems.get(0).getAnalysisId()).isEqualTo(99L);

        service.getAnalysisHistory(1L, null, "WEEK", anchor);
        service.getAnalysisHistory(1L, null, "MONTH", anchor);
        service.getAnalysisHistory(1L, null, "YEAR", anchor);

        // Verify exact Vietnam timezone boundaries for DAY (2026-12-07 00:00+07 -> 2026-12-06T17:00:00Z)
        verify(
            studentRoadmapAnalysisRepository
        ).findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
            eq(10L),
            eq(1L),
            eq(Instant.parse("2026-12-06T17:00:00Z")),
            eq(Instant.parse("2026-12-07T17:00:00Z")),
            any()
        );
        // Verify WEEK (Mon 2026-12-07 -> Mon 2026-12-14)
        verify(
            studentRoadmapAnalysisRepository
        ).findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
            eq(10L),
            eq(1L),
            eq(Instant.parse("2026-12-06T17:00:00Z")),
            eq(Instant.parse("2026-12-13T17:00:00Z")),
            any()
        );
        // Verify MONTH (2026-12-01 -> 2027-01-01)
        verify(
            studentRoadmapAnalysisRepository
        ).findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
            eq(10L),
            eq(1L),
            eq(Instant.parse("2026-11-30T17:00:00Z")),
            eq(Instant.parse("2026-12-31T17:00:00Z")),
            any()
        );
        // Verify YEAR (2026-01-01 -> 2027-01-01)
        verify(
            studentRoadmapAnalysisRepository
        ).findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
            eq(10L),
            eq(1L),
            eq(Instant.parse("2025-12-31T17:00:00Z")),
            eq(Instant.parse("2026-12-31T17:00:00Z")),
            any()
        );

        // Verify legacy history JSON (saved before subjectId, strengthTags, weaknessTags, relatedCourseCount existed)
        StudentRoadmapAnalysis legacyRow = new StudentRoadmapAnalysis();
        legacyRow.setId(39454L);
        legacyRow.setStudent(studentUser);
        legacyRow.setRequestedBy(studentUser);
        legacyRow.setSubject(mathSubject);
        legacyRow.setScopeTitle("Toán · Toàn cấp (Lớp 1 - Lớp 9)");
        legacyRow.setAiPowered(false);
        legacyRow.setModelName("deterministic-rule");
        legacyRow.setOverallSummary("Tóm tắt cũ");
        legacyRow.setCreatedAt(Instant.parse("2026-12-07T14:56:46Z"));
        legacyRow.setResultJson(
            """
            {
              "analysisId" : null,
              "generatedAt" : "2026-12-07T14:56:46.557245500Z",
              "aiPowered" : false,
              "modelName" : "deterministic-rule",
              "gradeLevel" : null,
              "scopeTitle" : "Toán · Toàn cấp (Lớp 1 - Lớp 9)",
              "overallSummary" : "Trong phạm vi Toán...",
              "strengths" : [ "Lớp 2 - HK1: Bài 10: Luyện tập chung (100%)" ],
              "weaknesses" : [ "Lớp 2 - HK1: Bài 2: Tia số. Số liền trước, số liền sau (Đạt 0%, đã làm 1 câu)" ],
              "recommendedSteps" : [ {
                "priority" : 1,
                "nodeId" : 32588,
                "nodeTitle" : "Bài 2: Tia số. Số liền trước, số liền sau",
                "gradeLevel" : 2,
                "semester" : 1,
                "currentMastery" : 0.00,
                "actionType" : "REMEDIATE",
                "reason" : "Mức hiểu hiện tại đạt 0%",
                "suggestedCourseId" : null,
                "suggestedCourseTitle" : null,
                "suggestedLessonId" : null,
                "suggestedLessonTitle" : null,
                "enrolled" : false
              } ]
            }
            """
        );
        when(studentRoadmapAnalysisRepository.findByStudentIdAndSubjectIdOrderByCreatedAtDescIdDesc(eq(10L), eq(1L), any())).thenReturn(
            List.of(legacyRow)
        );
        List<StudentRoadmapDTO.AiRoadmapAnalysisResponse> allHistory = service.getAnalysisHistory(1L, null, "ALL", null);
        assertThat(allHistory).hasSize(1);
        assertThat(allHistory.get(0).getStrengths()).hasSize(1);
        assertThat(allHistory.get(0).getWeaknesses()).hasSize(1);
        assertThat(allHistory.get(0).getRecommendedSteps()).hasSize(1);
        String serialized = JsonMapper.builder().build().writeValueAsString(allHistory.get(0));
        assertThat(serialized).contains("\"aiPowered\":false").contains("\"enrolled\":false");
    }
}
