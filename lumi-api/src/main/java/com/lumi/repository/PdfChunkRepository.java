package com.lumi.repository;

import com.lumi.domain.PdfChunk;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for the PdfChunk entity.
 */
@SuppressWarnings("unused")
@Repository
public interface PdfChunkRepository extends JpaRepository<PdfChunk, Long>, JpaSpecificationExecutor<PdfChunk> {
    /**
     * Phiên bản chỉ mục mà chatbot tìm kiếm. Tăng khi cách chia chunk hoặc văn bản đem embedding thay đổi;
     * chunk của phiên bản cũ vẫn nằm trong DB nhưng không còn được truy hồi, và phải nạp lại sách.
     * 1: embedding chunkText. 2: embedding embeddingText (ngữ cảnh sách/chương/bài, bỏ ảnh/HTML).
     */
    int INDEX_VERSION = 2;

    interface RetrievedChunk {
        Long getChunkId();
        Long getDocumentId();
        String getDocumentTitle();
        Integer getPageNumber();
        Integer getPrintedPageNumber();
        String getChunkText();
        Double getDistance();
    }
    // <=> :tính khoảng cách cosine giữa hai vector.
    // Chỉ tìm trong tài liệu đã lập chỉ mục xong và có cùng môn + lớp với khóa học
    // mà người hỏi đang ghi danh còn hiệu lực. courseId != null giới hạn thêm vào đúng khóa đó
    // (chat theo bài); courseId == null là chat chung trên mọi khóa đã ghi danh.
    @Query(
        value = """
        SELECT
            c.id AS "chunkId",
            d.id AS "documentId",
            d.title AS "documentTitle",
            c.page_number AS "pageNumber",
            c.printed_page_number AS "printedPageNumber",
            c.chunk_text AS "chunkText",
            c.embedding <=> CAST(:queryVector AS vector) AS "distance"
        FROM pdf_chunks c
        JOIN learning_documents d ON d.id = c.material_id
        WHERE d.index_status = 'INDEXED'
          AND d.embedding_model = 'gemini-embedding-001'
          AND c.index_version = """ + INDEX_VERSION + """

          AND c.embedding IS NOT NULL
          AND EXISTS (
              SELECT 1
              FROM course_enrollments e
              JOIN courses co ON co.id = e.course_id
              JOIN jhi_user u ON u.id = e.student_id
              WHERE u.login = :login
                AND e.status = 'ACTIVE'
                AND e.expires_at > CURRENT_TIMESTAMP
                AND co.status = 'ACTIVE'
                AND COALESCE(co.is_deleted, false) = false
                AND co.subject_id = d.subject_id
                AND co.grade_id = d.grade_id
                AND (CAST(:courseId AS bigint) IS NULL OR co.id = CAST(:courseId AS bigint))
          )
        ORDER BY c.embedding <=> CAST(:queryVector AS vector) ASC
        LIMIT :topK
        """,
        nativeQuery = true
    )
    List<RetrievedChunk> findNearestChunks(
        @Param("queryVector") String queryVector,
        @Param("login") String login,
        @Param("courseId") Long courseId,
        @Param("topK") int topK
    );

    long countByMaterial_IdAndIndexVersionAndEmbeddingIsNotNull(Long documentId, Integer indexVersion);

    List<PdfChunk> findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(
        Long documentId,
        Integer indexVersion,
        java.util.Collection<Integer> chunkIndexes
    );

    Optional<PdfChunk> findFirstByMaterial_IdAndChunkIndexAndIndexVersion(
        Long documentId,
        Integer chunkIndex,
        Integer indexVersion
    );
}
