package com.lumi.service.ai.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.domain.Grade;
import com.lumi.domain.LearningDocument;
import com.lumi.domain.Subject;
import com.lumi.domain.User;
import com.lumi.repository.GradeRepository;
import com.lumi.repository.LearningDocumentRepository;
import com.lumi.repository.PdfChunkRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.repository.UserRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookDocumentSaveServiceTest {

    private static final String OWNER = "admin";
    private static final String KEY = "dev-data/rag/toan-9-tap-1/chunks/book.chunks.json";
    private static final Map<String, Object> METADATA = Map.of(
        "demoOnly",
        true,
        "subjectName",
        "Toán",
        "gradeLevel",
        9,
        "reviewStatus",
        "NEEDS_FULL_SOURCE_REVIEW"
    );

    @Mock
    LearningDocumentRepository documentRepository;

    @Mock
    UserRepository userRepository;

    @Mock
    SubjectRepository subjectRepository;

    @Mock
    GradeRepository gradeRepository;

    @Mock
    PdfChunkRepository chunkRepository;

    @InjectMocks
    BookDocumentSaveService service;

    private final Subject math = new Subject().id(1L).name("Toán");
    private final Grade grade9 = new Grade().id(9L).level(9);

    @Test
    void newBookIsSavedAsTextbookWithSubjectAndGrade() {
        givenCatalog();
        var owner = new User();
        owner.setLogin(OWNER);
        when(documentRepository.findFirstByFileObjectKeyAndUploadedBy_Login(KEY, OWNER)).thenReturn(
            Optional.empty()
        );
        when(userRepository.findOneByLogin(OWNER)).thenReturn(Optional.of(owner));
        when(documentRepository.saveAndFlush(any(LearningDocument.class))).thenAnswer(invocation -> {
            LearningDocument saved = invocation.getArgument(0);
            saved.setId(5L);
            return saved;
        });

        Long id = service.saveDocument(OWNER, KEY, "Toán 9, tập một", METADATA);

        var saved = captureSaved();
        assertThat(id).isEqualTo(5L);
        assertThat(saved.getSourceType()).isEqualTo("TEXTBOOK");
        assertThat(saved.getIndexStatus()).isEqualTo("INDEXING");
        assertThat(saved.getSubject()).isSameAs(math);
        assertThat(saved.getGrade()).isSameAs(grade9);
        assertThat(saved.getSourceMetadata()).doesNotContainKey("demoOnly").containsEntry("reviewStatus", "NEEDS_FULL_SOURCE_REVIEW");
    }

    @Test
    void existingDemoDocumentIsUpgradedInPlace() {
        givenCatalog();
        var existing = new LearningDocument()
            .sourceType("DEMO")
            .indexStatus("DEMO")
            .fileObjectKey(KEY)
            .createdAt(Instant.EPOCH);
        existing.setId(3L);
        when(documentRepository.findFirstByFileObjectKeyAndUploadedBy_Login(KEY, OWNER)).thenReturn(
            Optional.of(existing)
        );
        when(documentRepository.saveAndFlush(existing)).thenReturn(existing);

        Long id = service.saveDocument(OWNER, KEY, "Toán 9, tập một", METADATA);

        assertThat(id).isEqualTo(3L);
        assertThat(existing.getSourceType()).isEqualTo("TEXTBOOK");
        assertThat(existing.getSubject()).isSameAs(math);
        assertThat(existing.getCreatedAt()).isEqualTo(Instant.EPOCH);
        verify(userRepository, never()).findOneByLogin(any());
    }

    @Test
    void unknownSubjectIsRejected() {
        when(subjectRepository.findByNameIgnoreCase("Toán")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.saveDocument(OWNER, KEY, "Toán 9", METADATA)).isInstanceOf(IllegalArgumentException.class);
        verify(documentRepository, never()).saveAndFlush(any());
    }

    @Test
    void missingGradeIsRejected() {
        when(subjectRepository.findByNameIgnoreCase("Toán")).thenReturn(Optional.of(math));

        assertThatThrownBy(() -> service.saveDocument(OWNER, KEY, "Toán 9", Map.of("subjectName", "Toán"))).isInstanceOf(
            IllegalArgumentException.class
        );
        verify(documentRepository, never()).saveAndFlush(any());
    }

    @Test
    void markIndexedRefusesWhileChunksLackEmbeddings() {
        var document = new LearningDocument().indexStatus("INDEXING");
        when(documentRepository.findById(5L)).thenReturn(Optional.of(document));
        when(chunkRepository.countByMaterial_IdAndIndexVersionAndEmbeddingIsNotNull(5L, PdfChunkRepository.INDEX_VERSION)).thenReturn(375L);

        assertThatThrownBy(() -> service.markIndexed(5L, 376)).isInstanceOf(IllegalStateException.class);
        assertThat(document.getIndexStatus()).isEqualTo("INDEXING");
        verify(documentRepository, never()).saveAndFlush(any());
    }

    @Test
    void markIndexedOpensDocumentWhenEveryChunkIsEmbedded() {
        var document = new LearningDocument().indexStatus("INDEXING");
        when(documentRepository.findById(5L)).thenReturn(Optional.of(document));
        when(chunkRepository.countByMaterial_IdAndIndexVersionAndEmbeddingIsNotNull(5L, PdfChunkRepository.INDEX_VERSION)).thenReturn(376L);

        service.markIndexed(5L, 376);

        assertThat(document.getIndexStatus()).isEqualTo("INDEXED");
        verify(documentRepository).saveAndFlush(document);
    }

    private void givenCatalog() {
        when(subjectRepository.findByNameIgnoreCase("Toán")).thenReturn(Optional.of(math));
        when(gradeRepository.findByLevel(9)).thenReturn(Optional.of(grade9));
    }

    private LearningDocument captureSaved() {
        var captor = ArgumentCaptor.forClass(LearningDocument.class);
        verify(documentRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }
}
