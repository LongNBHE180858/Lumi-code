package com.lumi.service.ai.exam;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.LearningDocument;
import com.lumi.domain.PdfChunk;
import com.lumi.repository.LearningDocumentRepository;
import com.lumi.repository.PdfChunkRepository;
import com.lumi.service.ai.LessonSummaryService;
import com.lumi.service.dto.ai.LessonSummaryDTOs;
import com.lumi.service.storage.CourseFileValidator;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@SuppressWarnings("unchecked")
class ExamSourcesTest {

    private final LearningDocumentRepository documents = mock(LearningDocumentRepository.class);
    private final PdfChunkRepository chunks = mock(PdfChunkRepository.class);
    private final LessonSummaryService extractor = mock(LessonSummaryService.class);
    private final AiExamProperties properties = new AiExamProperties();
    private ExamSourceService books;
    private ExamUploadSourceService uploads;

    @BeforeEach
    void setUp() {
        properties.setAllowedBooks(List.of("book"));
        books = new ExamSourceService(documents, chunks, properties);
        ObjectProvider<LessonSummaryService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(extractor);
        uploads = new ExamUploadSourceService(new CourseFileValidator(), provider, properties);
        when(extractor.classifyCurriculum(anyString())).thenReturn(
            new LessonSummaryDTOs.CurriculumClassification(true, "TOAN", 9, "x", "x")
        );
    }

    private void book(String subject) {
        LearningDocument document = new LearningDocument();
        document.setId(1L);
        document.setTitle("Sách 9");
        document.setSourceVersion(1);
        document.setSourceMetadata(
            Map.of(
                "subjectName",
                subject,
                "gradeLevel",
                9,
                "reviewStatus",
                "NEEDS_FULL_SOURCE_REVIEW",
                "chunks",
                List.of(chunk(0, "bai-01", List.of()), chunk(1, "bai-01", List.of("a.jpeg")), chunk(2, "bai-02", List.of("b.jpeg")))
            )
        );
        when(documents.findByFileObjectKeyInAndIndexStatusAndSourceTypeOrderByIdAsc(List.of("book"), "INDEXED", "TEXTBOOK")).thenReturn(
            List.of(document)
        );
    }

    private Map<String, Object> chunk(int index, String unit, List<String> images) {
        return Map.of(
            "chunkIndex",
            index,
            "unitKey",
            unit,
            "lessonNumber",
            index + 1,
            "chapterNumber",
            1,
            "headingPath",
            List.of("Chương 1", "Bài 1", "Tên bài"),
            "imageRefs",
            images,
            "chunkText",
            "a".repeat(1200),
            "contentType",
            index == 0 ? "concept" : "example"
        );
    }

    @Test
    void mathExcludesChunksWithImagesAndMarksImageOnlyLessonUnavailable() {
        book("Toán");
        var units = books.books().getFirst().units();
        assertThat(units).extracting("unitKey", "available").containsExactly(tuple("bai-01", true), tuple("bai-02", false));
        assertThat(books.books().getFirst().fullyReviewed()).isFalse();

        when(chunks.findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(eq(1L), eq(2), anyCollection())).thenReturn(
            List.of(row("b".repeat(1500)))
        );
        var source = books.load(1L, List.of("bai-01"));
        verify(chunks).findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(1L, 2, java.util.Set.of(0));
        assertThat(source.segments().getFirst().label()).isEqualTo("Sách 9, Bài 1. Tên bài, trang 7");
        assertThat(source.segments().getFirst().kind()).isEqualTo(ExamAiModels.SourceKind.THEORY);
        assertThatThrownBy(() -> books.load(1L, List.of("bai-02"))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void historyKeepsTextOfChunksWithImagesButDropsImageLinks() {
        book("Lịch sử");
        assertThat(books.books().getFirst().units()).allMatch(unit -> unit.available());
        when(chunks.findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(eq(1L), eq(2), anyCollection())).thenReturn(
            List.of(row("![](../x/y.jpeg)" + "c".repeat(1500)))
        );
        assertThat(books.load(1L, List.of("bai-02")).segments().getFirst().text()).doesNotContain("jpeg");
    }

    @Test
    void rejectsForeignBookUnknownLessonAndOversizedSelection() {
        book("Lịch sử");
        assertThatThrownBy(() -> books.load(99L, List.of("bai-01"))).hasMessageContaining("không được phép");
        assertThatThrownBy(() -> books.load(1L, List.of("bai-99"))).hasMessageContaining("không thuộc sách");
        properties.setMaxSourceChars(1200);
        when(chunks.findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(eq(1L), eq(2), anyCollection())).thenReturn(
            List.of(row("d".repeat(1500)))
        );
        assertThatThrownBy(() -> books.load(1L, List.of("bai-01"))).hasMessageContaining("quá dài");
    }

    @Test
    void textPdfKeepsPageNumbersWithoutOcr() throws Exception {
        var source = uploads.load(pdf(2, "Phuong trinh bac nhat hai an ".repeat(8)));
        assertThat(source.segments()).extracting("page").containsExactly(1, 2);
        verify(extractor, never()).extractDocument(any(), any(), anyBoolean());
    }

    @Test
    void scannedPdfIsRejectedWithoutCallingAi() throws Exception {
        for (int pages : List.of(1, 6)) {
            assertThatThrownBy(() -> uploads.load(pdf(pages, null))).hasMessageContaining("scan chưa được hỗ trợ");
        }
        verify(extractor, never()).extractDocument(any(), any(), anyBoolean());
        verify(extractor, never()).classifyCurriculum(anyString());
    }

    @Test
    void rejectsOffCurriculumEmptyAndOversizedFiles() throws Exception {
        when(extractor.classifyCurriculum(anyString())).thenReturn(
            new LessonSummaryDTOs.CurriculumClassification(false, "KHAC", null, "x", "x")
        );
        assertThatThrownBy(() -> uploads.load(pdf(2, "Phuong trinh bac nhat hai an ".repeat(8)))).hasMessageContaining("không thuộc");
        assertThatThrownBy(() -> uploads.precheck(null)).hasMessageContaining("chọn file");
        var large = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[(int) ExamUploadSourceService.MAX_BYTES + 1]);
        assertThatThrownBy(() -> uploads.precheck(large)).hasMessageContaining("10 MB");
    }

    private PdfChunk row(String text) {
        PdfChunk row = new PdfChunk();
        row.setId(5L);
        row.setChunkIndex(0);
        row.setPageNumber(9);
        row.setPrintedPageNumber(7);
        row.setChunkText(text);
        return row;
    }

    private MockMultipartFile pdf(int pages, String text) throws Exception {
        try (PDDocument document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (text != null) {
                    try (var stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 4);
                        stream.newLineAtOffset(10, 700);
                        stream.showText(text);
                        stream.endText();
                    }
                }
            }
            document.save(output);
            return new MockMultipartFile("file", "tai-lieu.pdf", "application/pdf", output.toByteArray());
        }
    }
}
