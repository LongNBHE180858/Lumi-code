package com.lumi.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lumi.domain.enumeration.AiMessageGenerationStatus;
import com.lumi.repository.PdfChunkRepository;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class RagChatServiceTest {

    private static final String LOGIN = "student01";
    private static final int TOP_K = 6;

    @Mock
    EmbeddingModel embeddingModel;

    @Mock
    PdfChunkRepository chunkRepository;

    @Mock
    RagAnswerService answerService;

    @Mock
    QuestionContextService questionContexts;

    @InjectMocks
    RagChatService service;

    @BeforeEach
    void configureTopK() {
        ReflectionTestUtils.setField(service, "topK", TOP_K);
    }

    @Test
    void topKOutsideAllowedRangeIsRejectedAtStartup() {
        ReflectionTestUtils.setField(service, "topK", 0);
        assertThatThrownBy(service::validateTopK).isInstanceOf(IllegalStateException.class);

        ReflectionTestUtils.setField(service, "topK", RagChatService.MAX_TOP_K + 1);
        assertThatThrownBy(service::validateTopK).isInstanceOf(IllegalStateException.class);

        ReflectionTestUtils.setField(service, "topK", RagChatService.MAX_TOP_K);
        assertThatCode(service::validateTopK).doesNotThrowAnyException();
    }

    @Test
    void generalChatSearchesAcrossEnrolledCoursesOfTheAsker() {
        givenKnowledgeQuestion();
        when(chunkRepository.findNearestChunks(anyString(), eq(LOGIN), isNull(), eq(TOP_K))).thenReturn(List.of());

        var result = service.chat(LOGIN, "Phương trình bậc nhất hai ẩn là gì?");

        verify(chunkRepository).findNearestChunks(anyString(), eq(LOGIN), isNull(), eq(TOP_K));
        assertThat(result.status()).isEqualTo(AiMessageGenerationStatus.INSUFFICIENT_CONTEXT);
    }

    @Test
    void lessonChatSearchesOnlyTheLessonCourse() {
        givenKnowledgeQuestion();
        when(chunkRepository.findNearestChunks(anyString(), eq(LOGIN), eq(7L), eq(TOP_K))).thenReturn(List.of());
        var memory = new ChatContextService.Context(11L, null, "Bài: Hệ phương trình", "", 7L);

        service.chat(LOGIN, "Giải hệ phương trình thế nào?", memory);

        verify(chunkRepository).findNearestChunks(anyString(), eq(LOGIN), eq(7L), eq(TOP_K));
    }

    @Test
    void noAuthorizedSourceReturnsInsufficientContextWithoutCallingTheAnswerModel() {
        givenKnowledgeQuestion();
        when(chunkRepository.findNearestChunks(anyString(), anyString(), any(), anyInt())).thenReturn(List.of());

        var result = service.chat(LOGIN, "Nguyên nhân Cách mạng tháng Tám?");

        assertThat(result.status()).isEqualTo(AiMessageGenerationStatus.INSUFFICIENT_CONTEXT);
        assertThat(result.answer()).isEmpty();
        assertThat(result.citations()).isEmpty();
        verify(answerService, never()).answer(anyString(), anyString(), anyInt());
        verify(answerService, never()).answer(anyString(), anyString(), any(), anyString(), anyInt());
    }

    @Test
    void socialMessageDoesNotTouchRetrieval() {
        when(questionContexts.resolve(anyString(), any())).thenReturn(
            new QuestionContextService.RoutedQuestion(QuestionContextService.QuestionType.SOCIAL, "", "Chào bạn!")
        );

        var result = service.chat(LOGIN, "Xin chào");

        assertThat(result.status()).isEqualTo(AiMessageGenerationStatus.SOCIAL);
        verifyNoInteractions(embeddingModel, chunkRepository, answerService);
    }

    @Test
    void sourcesGiveTheModelTitleAndPrintedPageAndCitationsKeepBothPages() {
        givenKnowledgeQuestion();
        var chunk = chunk(5735L, 91, 93);
        when(chunkRepository.findNearestChunks(anyString(), eq(LOGIN), isNull(), eq(TOP_K))).thenReturn(List.of(chunk));
        when(answerService.answer(anyString(), anyString(), eq(1))).thenReturn(
            new RagAnswerService.GroundedAnswer(true, "Công thức ở trang 91 [1].", List.of(1))
        );

        var result = service.chat(LOGIN, "Công thức tính độ dài cung tròn nằm ở trang nào?");

        var context = ArgumentCaptor.forClass(String.class);
        verify(answerService).answer(anyString(), context.capture(), eq(1));
        assertThat(context.getValue()).contains("[NGUỒN 1 · Toán 9, tập một · trang 91]");
        assertThat(result.citations()).singleElement().satisfies(citation -> {
            assertThat(citation.pageNumber()).isEqualTo(93);
            assertThat(citation.printedPageNumber()).isEqualTo(91);
        });
    }

    @Test
    void pageLabelFallsBackToPdfPageWhenPrintedPageIsUnknown() {
        assertThat(RagChatService.pageLabel(chunk(1L, 91, 93))).isEqualTo("trang 91");
        assertThat(RagChatService.pageLabel(chunk(1L, null, 3))).isEqualTo("trang PDF 3");
        assertThat(RagChatService.pageLabel(chunk(1L, null, null))).isEqualTo("không rõ trang");
    }

    private static PdfChunkRepository.RetrievedChunk chunk(Long id, Integer printedPage, Integer pdfPage) {
        return new PdfChunkRepository.RetrievedChunk() {
            public Long getChunkId() { return id; }
            public Long getDocumentId() { return 5551L; }
            public String getDocumentTitle() { return "Toán 9, tập một"; }
            public Integer getPageNumber() { return pdfPage; }
            public Integer getPrintedPageNumber() { return printedPage; }
            public String getChunkText() { return "l = nπR/180"; }
            public Double getDistance() { return 0.1; }
        };
    }

    private void givenKnowledgeQuestion() {
        when(questionContexts.resolve(anyString(), any())).thenAnswer(invocation ->
            new QuestionContextService.RoutedQuestion(QuestionContextService.QuestionType.KNOWLEDGE, invocation.getArgument(0), "")
        );
        float[] vector = new float[768];
        Arrays.fill(vector, 0.01f);
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenReturn(new EmbeddingResponse(List.of(new Embedding(vector, 0))));
    }
}
