package com.lumi.service.ai.exam;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.service.ai.AiChatException;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@SuppressWarnings("unchecked")
class ClassAiExamServiceTest {

    private static final Source SOURCE = ExamQuestionValidatorTest.SOURCE;

    private final ClassAiExamDraftService drafts = mock(ClassAiExamDraftService.class);
    private final ExamSourceService books = mock(ExamSourceService.class);
    private final ExamUploadSourceService uploads = mock(ExamUploadSourceService.class);
    private final ExamQuestionGenerator generator = mock(ExamQuestionGenerator.class);
    private final ExamAnswerVerifier verifier = mock(ExamAnswerVerifier.class);
    private ClassAiExamService service;
    private int counter;

    @BeforeEach
    void setUp() {
        service = new ClassAiExamService(drafts, books, uploads, generator, verifier, new AiExamProperties());
        when(drafts.reserve(eq(20L), any())).thenReturn(7L);
        when(books.load(any(), any())).thenReturn(SOURCE);
        when(verifier.verify(any(), any(), any())).thenAnswer(call -> answers(call.getArgument(0), true));
    }

    @Test
    void savesExactlyTheBlueprintEvenWhenModelReturnsTooMany() {
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(true, questions(1, 5)));

        service.generate(20L, request(2), null);

        ArgumentCaptor<List<CheckedQuestion>> saved = ArgumentCaptor.forClass(List.class);
        verify(drafts).saveDraft(eq(20L), eq(7L), any(), eq(SOURCE), saved.capture());
        assertThat(saved.getValue()).hasSize(2);
        verify(drafts, never()).fail(any(), any());
    }

    @Test
    void shuffledOptionsKeepTheSameCorrectAnswer() {
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(true, questions(1, 20)));
        service.generate(20L, request(20), null);
        ArgumentCaptor<List<CheckedQuestion>> saved = ArgumentCaptor.forClass(List.class);
        verify(drafts).saveDraft(any(), any(), any(), any(), saved.capture());
        assertThat(saved.getValue()).allSatisfy(item ->
            assertThat(item.question().options().get(item.question().correctIndex())).isEqualTo("đúng")
        );
    }

    @Test
    void refillsRejectedQuestionsInLaterRounds() {
        var fake = new GeneratedQuestion("Câu bịa", List.of("đúng", "b", "c", "d"), 0, "Giải", 1, 99);
        when(generator.generate(any(), any(), any(), any()))
            .thenReturn(new GeneratedBatch(true, List.of(fake)))
            .thenReturn(new GeneratedBatch(true, questions(1, 1)));

        service.generate(20L, request(1), null);

        verify(generator, times(2)).generate(any(), any(), any(), any());
        assertThat(saved()).hasSize(1);
    }

    @Test
    void asksForSparesInSmallGroups() {
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> new GeneratedBatch(true, requested(call.getArgument(1))));
        service.generate(20L, request(10), null);
        ArgumentCaptor<Map<Integer, Integer>> parts = ArgumentCaptor.forClass(Map.class);
        verify(generator, times(3)).generate(any(), parts.capture(), any(), any());
        assertThat(parts.getAllValues()).extracting(part -> part.get(1)).containsExactly(5, 5, 3);
        assertThat(saved()).hasSize(10);
    }

    @Test
    void savesTheQuestionsItHasWhenTheBlueprintCannotBeFilled() {
        when(generator.generate(any(), any(), any(), any()))
            .thenReturn(new GeneratedBatch(true, questions(1, 2)))
            .thenReturn(new GeneratedBatch(true, List.of()));
        service.generate(20L, request(4), null);
        assertThat(saved()).hasSize(2);
        verify(drafts, never()).fail(any(), any());
    }

    @Test
    void mismatchedQuestionsFillTheGapAsNeedingReview() {
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> new GeneratedBatch(true, questions(1, 1)));
        doAnswer(call -> answers(call.getArgument(0), false))
            .when(verifier)
            .verify(any(), any(), any());
        service.generate(20L, request(1), null);
        verify(generator, times(ClassAiExamService.MAX_ROUNDS)).generate(any(), any(), any(), any());
        assertThat(saved()).hasSize(1).allSatisfy(item -> assertThat(item.check().passed()).isFalse());
    }

    @Test
    void passedQuestionsAreChosenBeforeOnesNeedingReview() {
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(true, questions(1, 2)));
        doReturn(Map.of(1, new CheckResult(false, "lệch"), 2, new CheckResult(true, "khớp")))
            .when(verifier)
            .verify(any(), any(), any());
        service.generate(20L, request(1), null);
        assertThat(saved()).hasSize(1).allSatisfy(item -> assertThat(item.check().passed()).isTrue());
    }

    @Test
    void ungroundedQuestionsAreNeverSaved() {
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> new GeneratedBatch(true, questions(1, 1)));
        doReturn(Map.of(1, new CheckResult(false, "Nguồn không đủ căn cứ", true)))
            .when(verifier)
            .verify(any(), any(), any());
        assertThatThrownBy(() -> service.generate(20L, request(1), null)).isInstanceOfSatisfying(ResponseStatusException.class, error ->
            assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY)
        );
        verify(drafts, never()).saveDraft(any(), any(), any(), any(), any());
        verify(drafts).fail(7L, Map.of("Nguồn không đủ căn cứ", ClassAiExamService.MAX_ROUNDS));
    }

    @Test
    void oneMalformedGroupDoesNotLoseTheOthers() {
        when(generator.generate(any(), any(), any(), any()))
            .thenReturn(new GeneratedBatch(true, questions(1, 5)))
            .thenThrow(AiChatException.examInvalidJson())
            .thenAnswer(call -> new GeneratedBatch(true, requested(call.getArgument(1))));
        service.generate(20L, request(6), null);
        assertThat(saved()).hasSize(6);
    }

    @Test
    void providerFailureMidwayStopsCallingAndKeepsWhatExists() {
        when(generator.generate(any(), any(), any(), any()))
            .thenReturn(new GeneratedBatch(true, questions(1, 5)))
            .thenThrow(AiChatException.examDeadlineExceeded());
        service.generate(20L, request(8), null);
        verify(generator, times(2)).generate(any(), any(), any(), any());
        assertThat(saved()).hasSize(5);
    }

    @Test
    void questionsThatCouldNotBeCheckedAreKeptForReview() {
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(true, questions(1, 1)));
        doThrow(AiChatException.examDeadlineExceeded()).when(verifier).verify(any(), any(), any());
        service.generate(20L, request(1), null);
        assertThat(saved().getFirst().check()).isEqualTo(new CheckResult(false, "AI chưa kiểm được câu này"));
    }

    @Test
    void failsOnlyWhenThereIsNoQuestionAtAll() {
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(false, List.of()));
        assertThatThrownBy(() -> service.generate(20L, request(1), null)).isInstanceOf(ResponseStatusException.class);
        doThrow(AiChatException.examDeadlineExceeded()).when(generator).generate(any(), any(), any(), any());
        assertThatThrownBy(() -> service.generate(20L, request(1), null)).isInstanceOf(AiChatException.class);
        verify(drafts, times(2)).fail(eq(7L), any());
        verify(drafts, never()).saveDraft(any(), any(), any(), any(), any());
    }

    @Test
    void completeFillsOnlyTheMissingLevelsAndSkipsAiWhenNothingIsMissing() {
        when(drafts.beginComplete(20L, 40L)).thenReturn(
            new ClassAiExamDraftService.CompleteTicket(new TreeMap<>(Map.of(1, 2)), request(5), null, List.of("Câu cũ"))
        );
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> new GeneratedBatch(true, requested(call.getArgument(1))));
        service.complete(20L, 40L);
        ArgumentCaptor<List<CheckedQuestion>> added = ArgumentCaptor.forClass(List.class);
        verify(drafts).finishComplete(eq(20L), eq(40L), eq(SOURCE), added.capture());
        assertThat(added.getValue()).hasSize(2);

        clearInvocations(generator);
        when(drafts.beginComplete(20L, 40L)).thenReturn(new ClassAiExamDraftService.CompleteTicket(Map.of(), null, null, List.of()));
        service.complete(20L, 40L);
        verifyNoInteractions(generator);
    }

    @Test
    void regenerateKeepsTheOldQuestionWhenNoReplacementPasses() {
        when(drafts.beginRegenerate(20L, 40L, 60L)).thenReturn(
            new ClassAiExamDraftService.RegenerateTicket(4L, 1, request(1), SOURCE, List.of("Câu cũ"))
        );
        when(generator.generate(any(), any(), any(), any())).thenAnswer(call -> new GeneratedBatch(true, questions(1, 1)));
        doAnswer(call -> answers(call.getArgument(0), false))
            .when(verifier)
            .verify(any(), any(), any());
        assertThatThrownBy(() -> service.regenerate(20L, 40L, 60L)).hasMessageContaining("giữ nguyên");
        verify(drafts, never()).finishRegenerate(any(), any(), any(), anyLong(), any());
    }

    @Test
    void noAiCallWhenReservationIsRefused() {
        when(drafts.reserve(any(), any())).thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> service.generate(20L, request(1), null)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(generator, verifier, books);
    }

    @Test
    void teacherEditNeverCallsAi() {
        service.edit(20L, 40L, 60L, null);
        verify(drafts).edit(20L, 40L, 60L, null);
        verifyNoInteractions(generator, verifier);
    }

    @Test
    void regenerateUsesStoredUploadInsteadOfReadingBooks() {
        when(drafts.beginRegenerate(20L, 40L, 60L)).thenReturn(
            new ClassAiExamDraftService.RegenerateTicket(4L, 1, request(1), SOURCE, List.of("Câu cũ"))
        );
        when(generator.generate(any(), any(), any(), any())).thenReturn(new GeneratedBatch(true, questions(1, 1)));
        service.regenerate(20L, 40L, 60L);
        verifyNoInteractions(books);
        verify(drafts).finishRegenerate(eq(20L), eq(40L), eq(60L), eq(4L), any());
    }

    @Test
    void verifierComparesAnswersWithoutSeeingTheKey() {
        ExamJsonClient json = mock(ExamJsonClient.class);
        when(json.request(anyString(), anyString(), eq(SolutionBatch.class), any(), any())).thenReturn(
            new SolutionBatch(
                List.of(
                    new Solution(1, "", 2, true, true),
                    new Solution(2, "", 0, true, true),
                    new Solution(3, "", 1, false, true),
                    new Solution(5, "", 0, true, false)
                )
            )
        );
        List<Unsolved> items = new ArrayList<>();
        for (int i = 1; i <= 5; i++) items.add(new Unsolved(i, "Câu " + i, List.of("a", "b", "c", "d"), "nguồn"));

        var result = new ExamAnswerVerifier(json).verify(items, Map.of(1, 2, 2, 3, 3, 1, 4, 0, 5, 0), Instant.now().plusSeconds(165));

        assertThat(result.get(1).passed()).isTrue();
        assertThat(result.get(2).passed()).isFalse();
        assertThat(result.get(3).passed()).isFalse();
        assertThat(result.get(5).passed()).isFalse();
        assertThat(result.get(5).ungrounded()).isTrue();
        assertThat(result.get(4).passed()).as("thiếu lời giải").isFalse();
        assertThat(Arrays.stream(Unsolved.class.getRecordComponents()).map(item -> item.getName())).doesNotContain(
            "correctIndex",
            "explanation"
        );
    }

    private List<CheckedQuestion> saved() {
        ArgumentCaptor<List<CheckedQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(drafts).saveDraft(any(), any(), any(), any(), captor.capture());
        return captor.getValue();
    }

    private List<GeneratedQuestion> requested(Map<Integer, Integer> part) {
        List<GeneratedQuestion> list = new ArrayList<>();
        part.forEach((level, count) -> list.addAll(questions(level, count)));
        return list;
    }

    private Map<Integer, CheckResult> answers(List<Unsolved> items, boolean passed) {
        Map<Integer, CheckResult> result = new HashMap<>();
        items.forEach(item -> result.put(item.number(), new CheckResult(passed, "x")));
        return result;
    }

    private List<GeneratedQuestion> questions(int difficulty, int count) {
        List<GeneratedQuestion> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(
                new GeneratedQuestion(
                    "Câu hỏi " + counter++,
                    List.of("đúng", "b", "c", "d"),
                    0,
                    "Lời giải",
                    difficulty,
                    1
                )
            );
        }
        return list;
    }

    static ClassAiExamDTO.GenerateRequest request(int count) {
        return new ClassAiExamDTO.GenerateRequest(
            "BOOK",
            1L,
            List.of("bai-01"),
            count,
            List.of(new ClassAiExamDTO.BlueprintRow(1, count)),
            "Đề AI",
            15,
            BigDecimal.valueOf(60),
            null,
            null,
            "EXAM",
            1,
            "IMMEDIATE",
            "AFTER_SUBMIT",
            false,
            Instant.now(),
            Instant.now().plusSeconds(86400)
        );
    }
}
