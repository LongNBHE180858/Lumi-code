package com.lumi.service.ai.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.domain.PdfChunk;
import com.lumi.repository.LearningDocumentRepository;
import com.lumi.repository.PdfChunkRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookChunkSaveServiceTest {

    @Mock
    LearningDocumentRepository documentRepository;

    @Mock
    PdfChunkRepository chunkRepository;

    @InjectMocks
    BookChunkSaveService service;

    @Test
    void backfillsPrintedPageOnExistingChunkWithoutTouchingEmbedding() {
        float[] embedding = { 0.1f };
        var chunk = new PdfChunk().chunkIndex(304).pageNumber(93).embedding(embedding);
        when(chunkRepository.findFirstByMaterial_IdAndChunkIndexAndIndexVersion(5551L, 304, PdfChunkRepository.INDEX_VERSION)).thenReturn(Optional.of(chunk));

        boolean changed = service.updatePrintedPage(5551L, 304, 91);

        assertThat(changed).isTrue();
        assertThat(chunk.getPrintedPageNumber()).isEqualTo(91);
        assertThat(chunk.getEmbedding()).isSameAs(embedding);
        verify(chunkRepository).saveAndFlush(chunk);
    }

    @Test
    void unchangedPrintedPageIsNotSavedAgain() {
        var chunk = new PdfChunk().chunkIndex(304).pageNumber(93).printedPageNumber(91);
        when(chunkRepository.findFirstByMaterial_IdAndChunkIndexAndIndexVersion(5551L, 304, PdfChunkRepository.INDEX_VERSION)).thenReturn(Optional.of(chunk));

        assertThat(service.updatePrintedPage(5551L, 304, 91)).isFalse();
        verify(chunkRepository, never()).saveAndFlush(any());
    }

    @Test
    void missingChunkIsReported() {
        when(chunkRepository.findFirstByMaterial_IdAndChunkIndexAndIndexVersion(5551L, 999, PdfChunkRepository.INDEX_VERSION)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updatePrintedPage(5551L, 999, 91)).isInstanceOf(IllegalStateException.class);
    }
}
