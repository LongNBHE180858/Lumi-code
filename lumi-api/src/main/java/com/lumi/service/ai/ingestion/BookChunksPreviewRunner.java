package com.lumi.service.ai.ingestion;

import com.lumi.repository.PdfChunkRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
// Chỉ chạy khi chủ động bật lumi.ai.preview-chunks=true.
@ConditionalOnProperty(name = "lumi.ai.preview-chunks", havingValue = "true")
public class BookChunksPreviewRunner implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BookChunksPreviewRunner.class);

    private final ObjectMapper objectMapper;
    private final EmbeddingModel embeddingModel;
    private final BookDocumentSaveService bookDocumentSaveService;
    private final BookChunkSaveService bookChunkSaveService;

    // Tài khoản đứng tên tài liệu; mặc định dùng admin cho lần nạp local.
    @Value("${lumi.ai.ingestion.owner-login:admin}")
    private String ownerLogin;

    // Thư mục sách trong dev-data/rag, mỗi thư mục có chunks/book.chunks.json do prepare_book.py tạo.
    @Value("${lumi.ai.ingestion.books:toan-9-tap-1,toan-9-tap-2,lich-su-8,lich-su-9}")
    private List<String> books;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        for (String book : books) {
            if (!book.matches("[a-z0-9-]+")) {
                throw new IllegalArgumentException("Tên thư mục sách không hợp lệ: " + book);
            }
            ingest("dev-data/rag/" + book + "/chunks/book.chunks.json");
        }
    }

    private void ingest(String sourceKey) throws Exception {
        // 1. Đọc file JSON chứa các chunk đã chia sẵn.
        // Đường dẫn tính từ thư mục chạy backend: lumi-api.
        // Đường dẫn này cũng là file_object_key của tài liệu, dùng để nhận lại tài liệu khi chạy lại.
        Path path = Path.of(sourceKey);

        String json = Files.readString(path, StandardCharsets.UTF_8);
        var root = objectMapper.readTree(json);
        var chunks = root.path("chunks");

        if (!chunks.isArray() || chunks.isEmpty()) {
            throw new IllegalStateException("File không có danh sách chunks hợp lệ.");
        }

        // Kiểm tra toàn bộ chunk trước khi bắt đầu ghi DB hoặc gọi Gemini.
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);

            if (
                !chunk.path("chunkIndex").isIntegralNumber() ||
                chunk.path("chunkIndex").asInt(-1) != i ||
                !chunk.path("pageNumber").isIntegralNumber() ||
                chunk.path("pageNumber").asInt(-1) < 1 ||
                !chunk.path("chunkText").isTextual() ||
                chunk.path("chunkText").asText("").isBlank() ||
                // Chỉ mục hiện tại embedding văn bản có ngữ cảnh; file chunk cũ phải tạo lại bằng prepare_book.py.
                !chunk.path("embeddingText").isTextual() ||
                chunk.path("embeddingText").asText("").isBlank()
            ) {
                throw new IllegalStateException("Chunk không hợp lệ tại vị trí " + i + " trong " + sourceKey);
            }
        }

        LOG.info("BOOK: source={}, title={}, totalChunks={}, indexVersion={}", sourceKey, root.path("title").asText(),
            chunks.size(), PdfChunkRepository.INDEX_VERSION);

        // 2. Giữ JSON nguồn trong source_metadata để bảo toàn metadata
        // như môn/lớp, trang in, vị trí trong Markdown và liên kết ảnh.
        @SuppressWarnings("unchecked")
        Map<String, Object> metadata = objectMapper.convertValue(root, Map.class);

        // Tạo tài liệu nguồn hoặc lấy lại ID nếu đã nạp trước đó.
        Long documentId = bookDocumentSaveService.saveDocument(ownerLogin, sourceKey, root.path("title").asText(""), metadata);

        LOG.info("BOOK DOCUMENT SAVE OK: documentId={}", documentId);

        int savedCount = 0;
        int skippedCount = 0;

        // 3. Xử lý lần lượt từng chunk.
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);

            int chunkIndex = chunk.path("chunkIndex").asInt();
            int pageNumber = chunk.path("pageNumber").asInt();
            String text = chunk.path("chunkText").asText();
            Integer printedPage = printedPage(chunk);

            // Bỏ qua chunk đã có embedding trong DB.
            // Nếu lần chạy trước dừng giữa chừng, lần này tiếp tục phần còn thiếu.
            if (bookChunkSaveService.alreadySaved(documentId, chunkIndex, pageNumber, text)) {
                skippedCount++;
                bookChunkSaveService.updatePrintedPage(documentId, chunkIndex, printedPage);

                LOG.info("BOOK CHUNK SKIPPED: documentId={}, chunkIndex={}", documentId, chunkIndex);

                continue;
            }

            // embeddingText = ngữ cảnh sách/chương/bài + nội dung bỏ ảnh/HTML; chunkText giữ nguyên để hiển thị.
            String embeddingText = chunk.path("embeddingText").asText();
            String preview = embeddingText.replaceAll("\\s+", " ").strip();
            preview = preview.substring(0, Math.min(preview.length(), 120));

            LOG.info("CHUNK: index={}, pdfPage={}, characters={}, preview={}", chunkIndex, pageNumber, embeddingText.length(), preview);

            // 4. Gọi model embedding để chuyển nội dung thành vector.
            // Lời gọi này nằm ngoài transaction lưu DB.
            float[] vector = embeddingModel.embed(embeddingText);

            // Kiểm tra vector trước khi lưu vào cột vector(768).
            if (vector == null || vector.length != 768) {
                throw new IllegalStateException("Embedding không đủ 768 chiều: chunkIndex=" + chunkIndex);
            }

            for (float value : vector) {
                if (!Float.isFinite(value)) {
                    throw new IllegalStateException("Embedding chứa giá trị không hợp lệ: chunkIndex=" + chunkIndex);
                }
            }

            LOG.info("BOOK EMBEDDING OK: chunkIndex={}, dimensions={}", chunkIndex, vector.length);

            // 5. Lưu nội dung, vector, trang và thứ tự vào pdf_chunks.
            // documentId liên kết chunk với tài liệu nguồn qua material_id.
            Long chunkId = bookChunkSaveService.saveChunk(ownerLogin, documentId, chunkIndex, pageNumber, printedPage, text, vector);

            savedCount++;

            LOG.info("BOOK CHUNK SAVE OK: documentId={}, chunkIndex={}, chunkId={}", documentId, chunkIndex, chunkId);
        }

        // 6. Chỉ mở tài liệu cho chatbot khi toàn bộ chunk đã có embedding.
        bookDocumentSaveService.markIndexed(documentId, chunks.size());

        LOG.info("BOOK INGESTION OK: documentId={}, saved={}, skipped={}, total={}", documentId, savedCount, skippedCount, chunks.size());
    }

    /** Số trang in đầu tiên của chunk (printedPageNumbers); null khi trang không có số in. */
    private static Integer printedPage(JsonNode chunk) {
        var pages = chunk.path("printedPageNumbers");
        if (pages.isArray() && !pages.isEmpty() && pages.get(0).isIntegralNumber() && pages.get(0).asInt() > 0) {
            return pages.get(0).asInt();
        }
        return null;
    }
}
