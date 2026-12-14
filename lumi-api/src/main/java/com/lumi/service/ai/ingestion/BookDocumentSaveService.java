package com.lumi.service.ai.ingestion;

import com.lumi.domain.Grade;
import com.lumi.domain.LearningDocument;
import com.lumi.domain.Subject;
import com.lumi.repository.GradeRepository;
import com.lumi.repository.LearningDocumentRepository;
import com.lumi.repository.PdfChunkRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.repository.UserRepository;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BookDocumentSaveService {

    static final String SOURCE_TYPE = "TEXTBOOK";
    static final String INDEXING = "INDEXING";
    static final String INDEXED = "INDEXED";
    static final String EMBEDDING_MODEL = "gemini-embedding-001";

    private final LearningDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;
    private final GradeRepository gradeRepository;
    private final PdfChunkRepository chunkRepository;

    @Transactional
    public Long saveDocument(String ownerLogin, String fileObjectKey, String title, Map<String, Object> metadata) {
        if (ownerLogin == null || ownerLogin.isBlank()) {
            throw new IllegalArgumentException("Chưa cấu hình chủ tài liệu.");
        }

        if (fileObjectKey == null || fileObjectKey.isBlank() || fileObjectKey.length() > 1000) {
            throw new IllegalArgumentException("Khóa file tài liệu không hợp lệ.");
        }

        if (title == null || title.isBlank() || title.length() > 255) {
            throw new IllegalArgumentException("Tên tài liệu không hợp lệ.");
        }

        if (metadata == null || metadata.isEmpty()) {
            throw new IllegalArgumentException("Thiếu metadata tài liệu.");
        }

        // Retrieval lọc theo môn/lớp, nên tài liệu thiếu hai thông tin này không được nạp.
        Subject subject = resolveSubject(metadata.get("subjectName"));
        Grade grade = resolveGrade(metadata.get("gradeLevel"));

        // Sách là nguồn chính thức; bỏ cờ thử nghiệm, giữ các metadata truy vết khác.
        Map<String, Object> storedMetadata = new LinkedHashMap<>(metadata);
        storedMetadata.remove("demoOnly");

        Instant now = Instant.now();

        // Chạy lại cùng file và chủ tài liệu thì cập nhật tài liệu đã tạo (kể cả bản DEMO cũ)
        // để không phải embedding lại các chunk đã lưu.
        var existing = documentRepository.findFirstByFileObjectKeyAndUploadedBy_Login(fileObjectKey, ownerLogin);

        LearningDocument document;
        if (existing.isPresent()) {
            document = existing.get();
        } else {
            var owner = userRepository
                .findOneByLogin(ownerLogin)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản: " + ownerLogin));
            document = new LearningDocument().fileObjectKey(fileObjectKey).sourceVersion(1).uploadedBy(owner).createdAt(now);
        }

        document
            .title(title)
            .sourceType(SOURCE_TYPE)
            .processingStatus("COMPLETED")
            .indexStatus(INDEXING)
            .embeddingModel(EMBEDDING_MODEL)
            .sourceMetadata(storedMetadata)
            .subject(subject)
            .grade(grade)
            .updatedAt(now);

        return documentRepository.saveAndFlush(document).getId();
    }

    /** Chỉ mở tài liệu cho retrieval khi mọi chunk của sách đã có embedding. */
    @Transactional
    public void markIndexed(Long documentId, int expectedChunks) {
        if (expectedChunks < 1) {
            throw new IllegalArgumentException("Số chunk không hợp lệ.");
        }

        var document = documentRepository.findById(documentId).orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài liệu."));

        long embedded = chunkRepository.countByMaterial_IdAndIndexVersionAndEmbeddingIsNotNull(documentId, PdfChunkRepository.INDEX_VERSION);
        if (embedded != expectedChunks) {
            throw new IllegalStateException(
                "Tài liệu chưa đủ embedding: documentId=" + documentId + ", embedded=" + embedded + ", expected=" + expectedChunks
            );
        }

        if (!Objects.equals(document.getIndexStatus(), INDEXED)) {
            document.indexStatus(INDEXED).updatedAt(Instant.now());
            documentRepository.saveAndFlush(document);
        }
    }

    private Subject resolveSubject(Object value) {
        if (!(value instanceof String name) || name.isBlank()) {
            throw new IllegalArgumentException("Metadata thiếu subjectName.");
        }
        return subjectRepository
            .findByNameIgnoreCase(name.strip())
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy môn học: " + name));
    }

    private Grade resolveGrade(Object value) {
        if (!(value instanceof Number number) || number.doubleValue() != number.intValue()) {
            throw new IllegalArgumentException("Metadata thiếu gradeLevel hợp lệ.");
        }
        return gradeRepository
            .findByLevel(number.intValue())
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khối lớp: " + number));
    }
}
