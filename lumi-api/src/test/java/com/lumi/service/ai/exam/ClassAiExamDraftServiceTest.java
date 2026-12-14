package com.lumi.service.ai.exam;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

class ClassAiExamDraftServiceTest {

    private final StudyClassRepository classes = mock(StudyClassRepository.class);
    private final ClassMemberRepository members = mock(ClassMemberRepository.class);
    private final ClassMaterialRepository materials = mock(ClassMaterialRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ExamRepository exams = mock(ExamRepository.class);
    private final ExamQuestionRepository examQuestions = mock(ExamQuestionRepository.class);
    private final QuestionRepository questions = mock(QuestionRepository.class);
    private final QuestionOptionRepository options = mock(QuestionOptionRepository.class);
    private final LearningDocumentRepository documents = mock(LearningDocumentRepository.class);
    private final AiGeneratedContentRepository contents = mock(AiGeneratedContentRepository.class);
    private final AiExamProperties properties = new AiExamProperties();
    private final ObjectMapper mapper = new ObjectMapper();

    /** Kho trong bộ nhớ để kiểm cả luồng lưu, sửa, xác nhận và duyệt. */
    private final Map<Long, AiGeneratedContent> contentStore = new HashMap<>();
    private final List<ExamQuestion> links = new ArrayList<>();
    private final Map<Long, List<QuestionOption>> optionStore = new HashMap<>();
    private long nextId = 100;
    private Exam exam;
    private ClassAiExamDraftService service;

    @BeforeEach
    void setUp() {
        User teacher = user(10L, "teacher");
        User other = user(12L, "other");
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(teacher));
        when(users.findOneByLogin("other")).thenReturn(Optional.of(other));
        when(users.findForPurchaseAccess(any())).thenReturn(Optional.of(teacher));
        when(classes.findById(20L)).thenReturn(Optional.of(new StudyClass().id(20L).instructor(teacher).isDeleted(false)));
        when(contents.saveAndFlush(any())).thenAnswer(call -> store(call.getArgument(0)));
        when(contents.save(any())).thenAnswer(call -> store(call.getArgument(0)));
        when(contents.findById(any())).thenAnswer(call -> Optional.ofNullable(contentStore.get(call.<Long>getArgument(0))));
        when(exams.saveAndFlush(any())).thenAnswer(call -> {
            exam = call.getArgument(0);
            exam.setId(40L);
            return exam;
        });
        when(exams.save(any())).thenAnswer(call -> call.getArgument(0));
        when(exams.findById(40L)).thenAnswer(call -> Optional.ofNullable(exam));
        when(exams.findByIdForUpdate(40L)).thenAnswer(call -> Optional.ofNullable(exam));
        when(questions.saveAndFlush(any())).thenAnswer(call -> {
            Question question = call.getArgument(0);
            question.setId(nextId++);
            return question;
        });
        when(examQuestions.save(any())).thenAnswer(call -> {
            ExamQuestion link = call.getArgument(0);
            if (links.stream().noneMatch(item -> item == link)) links.add(link);
            return call.getArgument(0);
        });
        when(examQuestions.findByExamIdOrderByOrderIndexAsc(40L)).thenAnswer(call ->
            links.stream().sorted(Comparator.comparing(ExamQuestion::getOrderIndex)).toList()
        );
        when(options.save(any())).thenAnswer(call -> {
            QuestionOption option = call.getArgument(0);
            List<QuestionOption> list = optionStore.computeIfAbsent(option.getQuestion().getId(), key -> new ArrayList<>());
            if (!list.contains(option) || option.getId() == null) {
                option.setId(option.getId() == null ? Long.valueOf(nextId++) : option.getId());
                if (list.stream().noneMatch(item -> item == option)) list.add(option);
            }
            return option;
        });
        when(options.findByQuestionIdOrderByOrderIndexAsc(any())).thenAnswer(call -> optionStore.get(call.<Long>getArgument(0)));
        service = new ClassAiExamDraftService(
            classes,
            members,
            materials,
            users,
            exams,
            examQuestions,
            questions,
            options,
            documents,
            contents,
            properties,
            mapper
        );
        login("teacher");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void draftIsSavedWithTraceableSourcesAndFiveFieldCheckLog() {
        draft(2, true);

        assertThat(exam.getStatus()).isEqualTo(RecordStatus.DRAFT);
        var review = service.review(20L, 40L);
        assertThat(review.questions())
            .hasSize(2)
            .allSatisfy(item -> {
                assertThat(item.sourceLabel()).isEqualTo("trang 6");
                assertThat(item.sourceKind()).isEqualTo("THEORY");
                assertThat(item.sourceQuote()).contains("bậc nhất hai ẩn");
                assertThat(item.checkStatus()).isEqualTo("PASSED");
                assertThat(item.confirmed()).isFalse();
            });
        assertThat(review.readyToApprove()).isFalse();
        Question question = links.getFirst().getQuestion();
        assertThat(question.getSourceType()).isEqualTo("AI");
        var log = mapper.readValue(question.getAiContent().getContent(), QuestionRecord.class).checks().getFirst();
        assertThat(log.logId()).isNotBlank();
        assertThat(log.contentId()).isEqualTo(question.getAiContent().getId());
        assertThat(log.checkType()).isNotBlank();
        assertThat(log.result()).isEqualTo("PASSED");
        assertThat(log.executedAt()).isNotNull();
    }

    @Test
    void cannotApproveUntilEveryQuestionIsConfirmed() {
        draft(2, true);
        service.confirm(20L, 40L, id(0));
        conflict(() -> service.approve(20L, 40L, null), "xác nhận");
        assertThat(exam.getStatus()).isEqualTo(RecordStatus.DRAFT);

        service.confirm(20L, 40L, id(1));
        assertThat(service.approve(20L, 40L, null).status()).isEqualTo("ACTIVE");
        // Đã duyệt thì không còn là đề nháp để sửa tiếp.
        assertThatThrownBy(() -> service.confirm(20L, 40L, id(0))).hasMessageContaining("đề nháp");
    }

    @Test
    void sourceKindSurvivesSavingAndOldSourcesHaveAGenericFallback() {
        draft(1, true);
        AiGeneratedContent content = links.getFirst().getQuestion().getAiContent();
        var record = mapper.readValue(content.getContent(), QuestionRecord.class);
        var source = record.source();
        content.setContent(
            mapper.writeValueAsString(
                new QuestionRecord(
                    new SourceRef(
                        source.number(),
                        source.label(),
                        source.page(),
                        source.chunkId(),
                        "trích cũ",
                        source.text(),
                        SourceKind.EXAMPLE
                    ),
                    record.checkStatus(),
                    record.checkMessage(),
                    record.checks()
                )
            )
        );
        assertThat(service.review(20L, 40L).questions().getFirst().sourceKind()).isEqualTo("EXAMPLE");
        assertThat(service.review(20L, 40L).questions().getFirst().sourceQuote()).isEqualTo("trích cũ");
        var legacy = mapper.readTree(content.getContent());
        ((tools.jackson.databind.node.ObjectNode) legacy.path("source")).remove("kind");
        content.setContent(mapper.writeValueAsString(legacy));
        assertThat(service.review(20L, 40L).questions().getFirst().sourceKind()).isEqualTo("REFERENCE");
    }

    @Test
    void failedQuestionCannotBeConfirmedOrApproved() {
        draft(1, false);
        conflict(() -> service.confirm(20L, 40L, id(0)), "chưa đạt kiểm tra");
        conflict(() -> service.approve(20L, 40L, null), "chưa đạt kiểm tra");
    }

    @Test
    void teacherEditClearsConfirmationAndIsCheckedByCodeOnly() {
        draft(1, true);
        service.confirm(20L, 40L, id(0));
        service.edit(20L, 40L, id(0), edit("Nội dung mới"));
        var review = service.review(20L, 40L);
        var current = review.questions().getFirst();
        assertThat(current.content()).isEqualTo("Nội dung mới");
        assertThat(current.correctIndex()).isEqualTo(3);
        assertThat(current.options()).hasSize(4);
        assertThat(current.confirmed()).isFalse();
        assertThat(current.checkStatus()).isEqualTo("PASSED");
        assertThat(current.teacherEdited()).isTrue();
        assertThat(review.remainingOperations()).isEqualTo(properties.getMaxQuestionOperations());
        conflict(() -> service.approve(20L, 40L, null), "xác nhận");
        service.confirm(20L, 40L, id(0));
        assertThat(service.approve(20L, 40L, null).status()).isEqualTo("ACTIVE");
    }

    @Test
    void teacherCanResolveAQuestionTheAiDisagreedWith() {
        draft(1, false);
        conflict(() -> service.confirm(20L, 40L, id(0)), "chưa đạt kiểm tra");
        service.edit(20L, 40L, id(0), edit("Đã sửa"));
        service.confirm(20L, 40L, id(0));
        assertThat(service.review(20L, 40L).questions().getFirst().confirmed()).isTrue();
    }

    @Test
    void invalidTeacherEditIsRefusedAndKeepsTheConfirmedQuestion() {
        draft(1, true);
        service.confirm(20L, 40L, id(0));
        for (var input : List.of(
            new ClassAiExamDTO.EditQuestion("Câu", List.of("a", "a", "c", "d"), 0, "Giải"),
            new ClassAiExamDTO.EditQuestion("Tính $x", List.of("a", "b", "c", "d"), 0, "Giải"),
            new ClassAiExamDTO.EditQuestion("Câu", List.of("a", "b", "c", "\\frac{1}{2} công việc"), 0, "Giải")
        )) {
            assertStatus(() -> service.edit(20L, 40L, id(0), input), HttpStatus.BAD_REQUEST);
        }
        var current = service.review(20L, 40L).questions().getFirst();
        assertThat(current.content()).isEqualTo("Câu 0");
        assertThat(current.confirmed()).isTrue();
        // Giáo viên được tự do diễn đạt, ví dụ nhắc chữ cái đáp án.
        service.edit(20L, 40L, id(0), new ClassAiExamDTO.EditQuestion("Câu", List.of("a", "b", "c", "d"), 0, "Chọn đáp án A"));
    }

    @Test
    void regeneratedQuestionIsNoLongerMarkedAsTeacherEdited() {
        draft(1, true);
        service.edit(20L, 40L, id(0), edit("Đã sửa"));
        var ticket = service.beginRegenerate(20L, 40L, id(0));
        service.finishRegenerate(20L, 40L, id(0), ticket.version(), item("Câu AI mới", 1, true));
        assertThat(service.review(20L, 40L).questions().getFirst().teacherEdited()).isFalse();
    }

    @Test
    void regenerationCannotOverwriteANewerTeacherEdit() {
        draft(1, true);
        var ticket = service.beginRegenerate(20L, 40L, id(0));
        service.edit(20L, 40L, id(0), edit("Sửa sau"));
        conflict(() -> service.finishRegenerate(20L, 40L, id(0), ticket.version(), item("Câu AI", 1, true)), "đã được thay đổi");
        assertThat(service.review(20L, 40L).questions().getFirst().content()).isEqualTo("Sửa sau");
    }

    @Test
    void incompleteDraftIsOpenableButCannotBeApprovedUntilItIsFilled() {
        partial(2);
        var review = service.review(20L, 40L);
        assertThat(review.questions()).hasSize(2);
        assertThat(review.totalRequired()).isEqualTo(3);
        assertThat(review.missing()).containsExactly(new ClassAiExamDTO.BlueprintRow(1, 1));
        service.confirm(20L, 40L, id(0));
        service.confirm(20L, 40L, id(1));
        conflict(() -> service.approve(20L, 40L, null), "không khớp ma trận");

        var ticket = service.beginComplete(20L, 40L);
        assertThat(ticket.missing()).isEqualTo(Map.of(1, 1));
        assertThat(ticket.contents()).containsExactly("Câu 0", "Câu 1");
        assertThat(ticket.uploadSource()).isNull();
        service.finishComplete(20L, 40L, uploadSource(), List.of(item("Câu mới", 1, true)));
        review = service.review(20L, 40L);
        assertThat(review.missing()).isEmpty();
        assertThat(review.remainingOperations()).isEqualTo(properties.getMaxQuestionOperations() - 1);
        // Câu đã xác nhận trước đó không mất xác nhận khi bù.
        assertThat(review.questions()).extracting("confirmed").containsExactly(true, true, false);
        service.confirm(20L, 40L, id(2));
        assertThat(service.approve(20L, 40L, null).status()).isEqualTo("ACTIVE");
    }

    @Test
    void concurrentCompletionsNeverAddMoreThanTheBlueprintNorDuplicates() {
        partial(1);
        service.beginComplete(20L, 40L);
        service.beginComplete(20L, 40L);
        service.finishComplete(20L, 40L, uploadSource(), List.of(item("Câu 0", 1, true), item("A", 1, true), item("B", 4, true)));
        assertThat(service.review(20L, 40L).questions()).extracting("content").containsExactly("Câu 0", "A");
        service.finishComplete(20L, 40L, uploadSource(), List.of(item("C", 1, true), item("D", 1, true)));
        assertThat(service.review(20L, 40L).questions()).extracting("content").containsExactly("Câu 0", "A", "C");
        assertThat(service.beginComplete(20L, 40L).missing()).isEmpty();
        assertThat(service.review(20L, 40L).remainingOperations()).isEqualTo(properties.getMaxQuestionOperations() - 2);
    }

    @Test
    void addedQuestionNeedingReviewCannotBeConfirmed() {
        partial(2);
        service.finishComplete(20L, 40L, uploadSource(), List.of(item("Lệch", 1, false)));
        conflict(() -> service.confirm(20L, 40L, id(2)), "chưa đạt kiểm tra");
        conflict(() -> service.approve(20L, 40L, null), "chưa");
    }

    @Test
    void operationLimitStopsAiCallsButNotTeacherEdits() {
        properties.setMaxQuestionOperations(1);
        draft(1, true);
        service.beginRegenerate(20L, 40L, id(0));
        service.edit(20L, 40L, id(0), edit("Một"));
        assertStatus(() -> service.beginRegenerate(20L, 40L, id(0)), HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void otherInstructorIsRefusedEverywhere() {
        draft(1, true);
        login("other");
        assertStatus(() -> service.review(20L, 40L), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.confirm(20L, 40L, id(0)), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.approve(20L, 40L, null), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.delete(20L, 40L), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.edit(20L, 40L, id(0), edit("x")), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.beginRegenerate(20L, 40L, id(0)), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.beginComplete(20L, 40L), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.finishComplete(20L, 40L, uploadSource(), List.of()), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.reserve(20L, ClassAiExamServiceTest.request(1)), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.remainingToday(20L), HttpStatus.FORBIDDEN);
    }

    @Test
    void dailyLimitIsCheckedAfterLockingTheInstructor() {
        when(contents.countUsedGenerations(eq(10L), any(), any(), any())).thenReturn(10L);
        assertStatus(() -> service.reserve(20L, ClassAiExamServiceTest.request(1)), HttpStatus.TOO_MANY_REQUESTS);
        var order = inOrder(users, contents);
        order.verify(users).findForPurchaseAccess(10L);
        order.verify(contents).countUsedGenerations(any(), any(), any(), any());
        verify(contents, never()).saveAndFlush(any());
    }

    @Test
    void blueprintMustMatchTotalAndStayWithinLimit() {
        var valid = ClassAiExamServiceTest.request(3);
        var mismatch = new ClassAiExamDTO.GenerateRequest(
            valid.sourceType(),
            valid.documentId(),
            valid.unitKeys(),
            4,
            valid.blueprint(),
            valid.title(),
            15,
            valid.passScore(),
            null,
            null,
            "EXAM",
            1,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            valid.openAt(),
            valid.closesAt()
        );
        assertStatus(() -> service.reserve(20L, mismatch), HttpStatus.BAD_REQUEST);
        properties.setMaxQuestions(2);
        assertStatus(() -> service.reserve(20L, valid), HttpStatus.BAD_REQUEST);
    }

    @Test
    void expiredScheduleBlocksApprovalUntilANewOneIsGiven() {
        draft(1, true);
        service.confirm(20L, 40L, id(0));
        exam.setOpensAt(Instant.now().minusSeconds(200));
        exam.setClosesAt(Instant.now().minusSeconds(100));
        assertStatus(() -> service.approve(20L, 40L, null), HttpStatus.BAD_REQUEST);
        var schedule = new ClassAiExamDTO.ApproveRequest(Instant.now(), Instant.now().plusSeconds(3600));
        assertThat(service.approve(20L, 40L, schedule).status()).isEqualTo("ACTIVE");
    }

    @Test
    void deletingADraftHidesItAndDropsUploadedText() {
        draft(1, true);
        AiGeneratedContent batch = contentStore
            .values()
            .stream()
            .filter(item -> "CLASS_EXAM".equals(item.getContentType()))
            .findFirst()
            .orElseThrow();
        assertThat(batch.getContent()).contains("Phương trình");
        service.delete(20L, 40L);
        assertThat(exam.getIsDeleted()).isTrue();
        assertThat(links.getFirst().getQuestion().getIsDeleted()).isTrue();
        assertThat(batch.getContent()).doesNotContain("Phương trình");
        assertThatThrownBy(() -> service.review(20L, 40L)).hasMessageContaining("đề nháp");
    }

    private void draft(int count, boolean passed) {
        var request = ClassAiExamServiceTest.request(count);
        Long batchId = service.reserve(20L, request);
        // documentId null giống nguồn tải lên: nội dung được giữ trong bản ghi của lần tạo.
        Source source = new Source(null, "tai-lieu.pdf", "sha256:x", List.of(), ExamQuestionValidatorTest.SOURCE.segments());
        List<CheckedQuestion> items = new ArrayList<>();
        for (int i = 0; i < count; i++) items.add(item("Câu " + i, 1, passed));
        service.saveDraft(20L, batchId, request, source, items);
    }

    private CheckedQuestion item(String content, int level, boolean passed) {
        var question = new GeneratedQuestion(content, List.of("a", "b", "c", "d"), 0, "Giải", level, 1);
        return new CheckedQuestion(question, ExamQuestionValidatorTest.SOURCE.segments().getFirst(), new CheckResult(passed, "x"));
    }

    private Source uploadSource() {
        return new Source(null, "tai-lieu.pdf", "sha256:x", List.of(), ExamQuestionValidatorTest.SOURCE.segments());
    }

    /** Đề cần 3 câu nhưng mới có số câu đạt cho trước. */
    private void partial(int count) {
        var request = ClassAiExamServiceTest.request(3);
        Long batchId = service.reserve(20L, request);
        List<CheckedQuestion> items = new ArrayList<>();
        for (int i = 0; i < count; i++) items.add(item("Câu " + i, 1, true));
        service.saveDraft(20L, batchId, request, uploadSource(), items);
    }

    private ClassAiExamDTO.EditQuestion edit(String content) {
        return new ClassAiExamDTO.EditQuestion(content, List.of("e", "f", "g", "h"), 3, "Giải thích mới");
    }

    private Long id(int index) {
        return links.get(index).getQuestion().getId();
    }

    private AiGeneratedContent store(AiGeneratedContent content) {
        if (content.getId() == null) content.setId(nextId++);
        contentStore.put(content.getId(), content);
        return content;
    }

    private User user(Long id, String login) {
        User user = new User();
        user.setId(id);
        user.setLogin(login);
        user.setActivated(true);
        return user;
    }

    private void login(String login) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, "unused"));
    }

    private void conflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String message) {
        assertThatThrownBy(call).hasMessageContaining(message);
        assertStatus(call, HttpStatus.CONFLICT);
    }

    private void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class, error ->
            assertThat(error.getStatusCode()).isEqualTo(status)
        );
    }
}
