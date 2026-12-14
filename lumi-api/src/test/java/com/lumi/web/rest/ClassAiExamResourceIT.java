package com.lumi.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lumi.IntegrationTest;
import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.service.ai.AiChatException;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.lumi.service.ai.exam.ExamAnswerVerifier;
import com.lumi.service.ai.exam.ExamJsonClient;
import com.lumi.service.ai.exam.ExamQuestionGenerator;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Không đặt @Transactional ở lớp: mỗi request phải chạy đúng ranh giới transaction như thật. */
@IntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(
    properties = { "lumi.ai.exam.enabled=true", "lumi.ai.exam.daily-limit=2", "lumi.ai.exam.allowed-books[0]=it-ai-exam-book" }
)
class ClassAiExamResourceIT {

    private static final String QUOTE = "bậc nhất hai ẩn x và y có dạng";
    private static final String TEXT = "Phương trình " + QUOTE + " ax + by = c. " + "Nội dung bài học. ".repeat(80);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private EntityManager em;

    @Autowired
    private TransactionTemplate tx;

    /** Không có bean OpenAI trong test; mọi lời gọi AI đã được giả lập ở generator và verifier. */
    @MockitoBean
    private ExamJsonClient json;

    @MockitoBean
    private ExamQuestionGenerator generator;

    @MockitoBean
    private ExamAnswerVerifier verifier;

    private String teacher;
    private String otherTeacher;
    private String student;
    private Long classId;
    private Long documentId;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(status -> {
            User instructor = persistUser();
            User other = persistUser();
            User pupil = persistUser();
            teacher = instructor.getLogin();
            otherTeacher = other.getLogin();
            student = pupil.getLogin();
            Instant now = Instant.now();
            StudyClass studyClass = new StudyClass()
                .name("Lớp IT")
                .instructor(instructor)
                .status(RecordStatus.ACTIVE)
                .isDeleted(false)
                .createdAt(now)
                .updatedAt(now);
            em.persist(studyClass);
            em.persist(new ClassMember().studyClass(studyClass).student(pupil).status("ACTIVE").requestedAt(now).updatedAt(now));
            em.createQuery("update LearningDocument d set d.indexStatus = 'OLD' where d.fileObjectKey = 'it-ai-exam-book'").executeUpdate();
            LearningDocument document = new LearningDocument()
                .sourceType("TEXTBOOK")
                .title("Toán IT")
                .fileObjectKey("it-ai-exam-book")
                .sourceVersion(1)
                .processingStatus("COMPLETED")
                .indexStatus("INDEXED")
                .createdAt(now)
                .updatedAt(now)
                .uploadedBy(instructor)
                .sourceMetadata(
                    Map.of(
                        "subjectName",
                        "Toán",
                        "gradeLevel",
                        9,
                        "chunks",
                        List.of(
                            Map.of(
                                "chunkIndex",
                                0,
                                "unitKey",
                                "bai-01",
                                "lessonNumber",
                                1,
                                "chapterNumber",
                                1,
                                "headingPath",
                                List.of("Chương 1", "Bài 1", "Phương trình"),
                                "imageRefs",
                                List.of(),
                                "chunkText",
                                TEXT
                            )
                        )
                    )
                );
            em.persist(document);
            PdfChunk chunk = new PdfChunk();
            chunk.setMaterial(document);
            chunk.setChunkIndex(0);
            chunk.setIndexVersion(2);
            chunk.setPageNumber(8);
            chunk.setPrintedPageNumber(6);
            chunk.setChunkText(TEXT);
            em.persist(chunk);
            classId = studyClass.getId();
            documentId = document.getId();
        });
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> {
            Map<Integer, Integer> requested = call.getArgument(1);
            List<GeneratedQuestion> list = new ArrayList<>();
            requested.forEach((difficulty, count) -> {
                for (int i = 0; i < count; i++) {
                    list.add(
                        new GeneratedQuestion(
                            "Câu " + UUID.randomUUID(),
                            List.of("đúng", "b", "c", "d"),
                            0,
                            "từ ".repeat(60),
                            difficulty,
                            1
                        )
                    );
                }
            });
            return new GeneratedBatch(true, list);
        });
        when(verifier.verify(any(), any(), any())).thenAnswer(call -> {
            List<Unsolved> items = call.getArgument(0);
            Map<Integer, CheckResult> result = new HashMap<>();
            items.forEach(item -> result.put(item.number(), new CheckResult(true, "khớp")));
            return result;
        });
    }

    @Test
    void teacherGeneratesReviewsApprovesAndStudentOnlyThenSeesTheExam() throws Exception {
        mvc.perform(get(url("/sources")).with(as(teacher, "ROLE_INSTRUCTOR")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.books[0].units[0].unitKey").value("bai-01"))
            .andExpect(jsonPath("$.data.remainingToday").value(2));

        JsonNode review = generate();
        long examId = review.path("summary").path("id").asLong();
        assertThat(review.path("summary").path("status").asString()).isEqualTo("DRAFT");
        assertThat(review.path("questions")).hasSize(3);
        assertThat(review.path("questions").get(0).path("sourceLabel").asString()).contains("trang 6");
        mvc.perform(get(url("/sources")).with(as(teacher, "ROLE_INSTRUCTOR"))).andExpect(jsonPath("$.data.remainingToday").value(1));

        // Đề nháp không lộ cho học sinh và không công khai được bằng API trạng thái chung.
        studentSees(0);
        mvc.perform(post("/api/student/classes/{id}/exams/{exam}/attempts", classId, examId).with(as(student, "ROLE_STUDENT"))).andExpect(
            status().isForbidden()
        );
        mvc.perform(
            patch("/api/instructor/classes/{id}/exams/{exam}/status", classId, examId)
                .with(as(teacher, "ROLE_INSTRUCTOR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")
        ).andExpect(status().isConflict());
        call(post(url("/" + examId + "/approve")), teacher).andExpect(status().isConflict());

        for (JsonNode question : review.path("questions")) {
            call(post(url("/" + examId + "/questions/" + question.path("questionId").asLong() + "/confirm")), teacher).andExpect(
                status().isOk()
            );
        }
        call(post(url("/" + examId + "/approve")), teacher)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        studentSees(1);
        mvc.perform(post("/api/student/classes/{id}/exams/{exam}/attempts", classId, examId).with(as(student, "ROLE_STUDENT")))
            .andExpect(jsonPath("$.data.questions.length()").value(3))
            .andExpect(jsonPath("$.data.questions[0].options.length()").value(4));
    }

    @Test
    void editRegenerateAndDeleteWorkAgainstTheRealDatabase() throws Exception {
        JsonNode review = generate();
        long examId = review.path("summary").path("id").asLong();
        long questionId = review.path("questions").get(0).path("questionId").asLong();
        String path = "/" + examId + "/questions/" + questionId;
        call(post(url(path + "/confirm")), teacher).andExpect(status().isOk());

        var edit = new ClassAiExamDTO.EditQuestion("Câu đã sửa", List.of("e", "f", "g", "h"), 2, "Giải thích");
        call(put(url(path)).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(edit)), teacher)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.questions[0].content").value("Câu đã sửa"))
            .andExpect(jsonPath("$.data.questions[0].correctIndex").value(2))
            .andExpect(jsonPath("$.data.questions[0].checkStatus").value("PASSED"))
            .andExpect(jsonPath("$.data.questions[0].teacherEdited").value(true))
            .andExpect(jsonPath("$.data.questions[0].confirmed").value(false));
        // AI chỉ chạy lúc tạo đề, không chạy khi giáo viên sửa.
        verify(verifier, times(1)).verify(any(), any(), any());

        call(post(url(path + "/regenerate")), teacher)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.questions[0].questionId").value(questionId))
            .andExpect(jsonPath("$.data.questions[0].checkStatus").value("PASSED"));

        call(delete(url("/" + examId)), teacher).andExpect(status().isNoContent());
        call(get(url("/" + examId)), teacher).andExpect(status().isNotFound());
    }

    @Test
    void incompleteDraftIsSavedOpenedFilledAndOnlyThenApproved() throws Exception {
        // Chỉ soạn được mức 1; mức 2 còn thiếu một câu.
        doAnswer(call -> {
            Map<Integer, Integer> part = call.getArgument(1);
            return new GeneratedBatch(true, part.containsKey(1) ? List.of(generated(1), generated(1)) : List.of());
        })
            .when(generator)
            .generate(any(), any(), any(), any());
        JsonNode review = generate();
        long examId = review.path("summary").path("id").asLong();
        assertThat(review.path("questions")).hasSize(2);
        assertThat(review.path("totalRequired").asInt()).isEqualTo(3);
        assertThat(review.path("missing").get(0).path("difficulty").asInt()).isEqualTo(2);
        call(get(url("/sources")), teacher).andExpect(jsonPath("$.data.remainingToday").value(1));
        for (JsonNode question : review.path("questions")) {
            call(post(url("/" + examId + "/questions/" + question.path("questionId").asLong() + "/confirm")), teacher);
        }
        call(post(url("/" + examId + "/approve")), teacher).andExpect(status().isConflict());
        studentSees(0);

        call(post(url("/" + examId + "/complete")), otherTeacher).andExpect(status().isForbidden());
        mvc.perform(post(url("/" + examId + "/complete")).with(as(student, "ROLE_STUDENT"))).andExpect(status().isForbidden());

        // Dịch vụ AI lỗi khi bù: câu cũ và xác nhận cũ vẫn còn.
        doThrow(AiChatException.examDeadlineExceeded()).when(generator).generate(any(), any(), any(), any());
        call(post(url("/" + examId + "/complete")), teacher).andExpect(status().isGatewayTimeout());
        call(get(url("/" + examId)), teacher)
            .andExpect(jsonPath("$.data.questions.length()").value(2))
            .andExpect(jsonPath("$.data.questions[1].confirmed").value(true));

        doReturn(new GeneratedBatch(true, List.of(generated(2), generated(2)))).when(generator).generate(any(), any(), any(), any());
        call(post(url("/" + examId + "/complete")), teacher)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.questions.length()").value(3))
            .andExpect(jsonPath("$.data.missing.length()").value(0))
            .andExpect(jsonPath("$.data.questions[0].confirmed").value(true))
            .andExpect(jsonPath("$.data.questions[2].difficulty").value(2));
        // Bù không trừ thêm lượt trong ngày; gọi lại khi đã đủ không làm thừa câu.
        call(get(url("/sources")), teacher).andExpect(jsonPath("$.data.remainingToday").value(1));
        String body = call(post(url("/" + examId + "/complete")), teacher)
            .andExpect(jsonPath("$.data.questions.length()").value(3))
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        long last = mapper.readTree(body).path("data").path("questions").get(2).path("questionId").asLong();
        call(post(url("/" + examId + "/questions/" + last + "/confirm")), teacher).andExpect(status().isOk());
        call(post(url("/" + examId + "/approve")), teacher).andExpect(status().isOk());
        studentSees(1);
    }

    private GeneratedQuestion generated(int difficulty) {
        return new GeneratedQuestion("Câu " + UUID.randomUUID(), List.of("đúng", "b", "c", "d"), 0, "Giải", difficulty, 1);
    }

    @Test
    void failedGenerationKeepsNoExamAndDoesNotSpendQuota() throws Exception {
        doReturn(new GeneratedBatch(false, List.of())).when(generator).generate(any(), any(), any(), any());
        mvc.perform(generateRequest(teacher)).andExpect(status().isUnprocessableContent());
        call(get(url("/sources")), teacher).andExpect(jsonPath("$.data.remainingToday").value(2));
        Long count = tx.execute(status ->
            em
                .createQuery("select count(e) from Exam e where e.studyClass.id = :id", Long.class)
                .setParameter("id", classId)
                .getSingleResult()
        );
        assertThat(count).isZero();
    }

    @Test
    void dailyLimitAndOwnershipAreEnforced() throws Exception {
        long examId = generate().path("summary").path("id").asLong();
        generate();
        mvc.perform(generateRequest(teacher)).andExpect(status().isTooManyRequests());

        call(get(url("/" + examId)), otherTeacher).andExpect(status().isForbidden());
        call(post(url("/" + examId + "/approve")), otherTeacher).andExpect(status().isForbidden());
        mvc.perform(generateRequest(otherTeacher)).andExpect(status().isForbidden());
        mvc.perform(get(url("/" + examId)).with(as(student, "ROLE_STUDENT"))).andExpect(status().isForbidden());
        mvc.perform(get(url("/" + examId))).andExpect(status().isUnauthorized());
    }

    @Test
    void generatedAnswersAreNotReadableThroughTheGenericContentApi() throws Exception {
        generate();
        for (String role : List.of("ROLE_STUDENT", "ROLE_PARENT", "ROLE_INSTRUCTOR", "ROLE_USER")) {
            mvc.perform(get("/api/ai-generated-contents").with(as(student, role))).andExpect(status().isForbidden());
            mvc.perform(get("/api/ai-generated-contents/count").with(as(student, role))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/ai-generated-contents").with(as(teacher, "ROLE_ADMIN"))).andExpect(status().isOk());
    }

    private JsonNode generate() throws Exception {
        String body = mvc
            .perform(generateRequest(teacher))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return mapper.readTree(body).path("data");
    }

    private org.springframework.test.web.servlet.RequestBuilder generateRequest(String login) {
        var request = new ClassAiExamDTO.GenerateRequest(
            "BOOK",
            documentId,
            List.of("bai-01"),
            3,
            List.of(new ClassAiExamDTO.BlueprintRow(1, 2), new ClassAiExamDTO.BlueprintRow(2, 1)),
            "Đề IT",
            15,
            BigDecimal.valueOf(60),
            null,
            null,
            "EXAM",
            1,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            Instant.now().minusSeconds(60),
            Instant.now().plusSeconds(3600)
        );
        return multipart(url("/generate"))
            .file(new MockMultipartFile("request", "", MediaType.APPLICATION_JSON_VALUE, mapper.writeValueAsBytes(request)))
            .with(as(login, "ROLE_INSTRUCTOR"));
    }

    private org.springframework.test.web.servlet.ResultActions call(MockHttpServletRequestBuilder request, String login) throws Exception {
        return mvc.perform(request.with(as(login, "ROLE_INSTRUCTOR")));
    }

    private void studentSees(int count) throws Exception {
        mvc.perform(get("/api/student/classes/{id}/exams", classId).with(as(student, "ROLE_STUDENT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(count));
    }

    private RequestPostProcessor as(String login, String role) {
        return user(login).authorities(new SimpleGrantedAuthority(role));
    }

    private String url(String path) {
        return "/api/instructor/classes/" + classId + "/ai-exams" + path;
    }

    private User persistUser() {
        User user = UserResourceIT.createEntity();
        user.setActivated(true);
        em.persist(user);
        return user;
    }
}
