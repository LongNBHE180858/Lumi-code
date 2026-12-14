package com.lumi.service.ai.exam;

import com.lumi.domain.LearningDocument;
import com.lumi.domain.PdfChunk;
import com.lumi.repository.LearningDocumentRepository;
import com.lumi.repository.PdfChunkRepository;
import com.lumi.service.ai.exam.ExamAiModels.Segment;
import com.lumi.service.ai.exam.ExamAiModels.Source;
import com.lumi.service.ai.exam.ExamAiModels.SourceKind;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Đọc nội dung sách đã lập chỉ mục theo bài học để ra đề. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExamSourceService {

    /** Bài có ít chữ hơn mức này (sau khi bỏ đoạn phụ thuộc hình) không đủ để ra đề. */
    static final int MIN_UNIT_CHARS = 1000;

    private final LearningDocumentRepository documents;
    private final PdfChunkRepository chunks;
    private final AiExamProperties properties;

    public List<ClassAiExamDTO.SourceBook> books() {
        return allowedDocuments().stream().map(this::book).toList();
    }

    public Source load(Long documentId, List<String> unitKeys) {
        if (documentId == null || unitKeys == null || unitKeys.isEmpty()) {
            throw bad("Vui lòng chọn sách và ít nhất một bài");
        }
        LearningDocument document = allowedDocuments()
            .stream()
            .filter(item -> Objects.equals(item.getId(), documentId))
            .findFirst()
            .orElseThrow(() -> bad("Sách không được phép dùng để ra đề"));
        boolean math = isMath(document);
        Set<String> requested = new HashSet<>(unitKeys);
        Set<String> found = new HashSet<>();
        Set<Integer> selected = new HashSet<>();
        Map<Integer, String> lessonTitles = new LinkedHashMap<>();
        Map<Integer, SourceKind> kinds = new LinkedHashMap<>();
        for (Map<String, Object> chunk : metadataChunks(document)) {
            if (!(chunk.get("lessonNumber") instanceof Number) || !requested.contains(chunk.get("unitKey"))) continue;
            found.add((String) chunk.get("unitKey"));
            if (usable(chunk, math)) {
                Integer index = integer(chunk.get("chunkIndex"));
                selected.add(index);
                kinds.put(index, kind(chunk.get("contentType")));
                List<?> path = chunk.get("headingPath") instanceof List<?> list ? list : List.of();
                String title = path.size() > 2 ? Objects.toString(path.get(2)) : Objects.toString(chunk.get("title"), "");
                lessonTitles.put(index, "Bài " + chunk.get("lessonNumber") + (title.isBlank() ? "" : ". " + title));
            }
        }
        if (!found.equals(requested)) throw bad("Bài học không thuộc sách đã chọn");
        if (selected.isEmpty()) throw insufficient();

        List<PdfChunk> rows = chunks.findByMaterial_IdAndIndexVersionAndChunkIndexInOrderByChunkIndexAsc(
            documentId,
            PdfChunkRepository.INDEX_VERSION,
            selected
        );
        List<Segment> segments = new ArrayList<>();
        int total = 0;
        for (PdfChunk row : rows) {
            String text = cleanText(row.getChunkText());
            if (text.isBlank()) continue;
            total += text.length();
            Integer page = row.getPrintedPageNumber();
            String lesson = lessonTitles.get(row.getChunkIndex());
            String label =
                document.getTitle() +
                (lesson == null ? "" : ", " + lesson) +
                (page == null ? ", trang PDF " + row.getPageNumber() : ", trang " + page);
            SourceKind kind = kinds.getOrDefault(row.getChunkIndex(), SourceKind.REFERENCE);
            segments.add(new Segment(segments.size() + 1, label, page, row.getId(), text, kind));
        }
        if (total < MIN_UNIT_CHARS) throw insufficient();
        if (total > properties.getMaxSourceChars()) throw bad("Nội dung quá dài, vui lòng chọn ít bài hơn");
        return new Source(
            documentId,
            document.getTitle(),
            document.getSourceVersion() + "/index-" + PdfChunkRepository.INDEX_VERSION,
            List.copyOf(new TreeSet<>(requested)),
            List.copyOf(segments)
        );
    }

    private List<LearningDocument> allowedDocuments() {
        if (properties.getAllowedBooks().isEmpty()) return List.of();
        return documents.findByFileObjectKeyInAndIndexStatusAndSourceTypeOrderByIdAsc(properties.getAllowedBooks(), "INDEXED", "TEXTBOOK");
    }

    private ClassAiExamDTO.SourceBook book(LearningDocument document) {
        Map<String, Object> metadata = document.getSourceMetadata();
        Map<String, List<Map<String, Object>>> units = new LinkedHashMap<>();
        for (Map<String, Object> chunk : metadataChunks(document)) {
            if (chunk.get("lessonNumber") instanceof Number && chunk.get("unitKey") instanceof String key) {
                units.computeIfAbsent(key, ignored -> new ArrayList<>()).add(chunk);
            }
        }
        boolean math = isMath(document);
        return new ClassAiExamDTO.SourceBook(
            document.getId(),
            Objects.toString(metadata.get("bookName"), document.getTitle()),
            Objects.toString(metadata.get("subjectName"), ""),
            integer(metadata.get("gradeLevel")),
            "APPROVED".equals(metadata.get("reviewStatus")),
            units
                .entrySet()
                .stream()
                .map(entry -> unit(entry.getKey(), entry.getValue(), math))
                .toList()
        );
    }

    private ClassAiExamDTO.SourceUnit unit(String key, List<Map<String, Object>> items, boolean math) {
        Map<String, Object> first = items.getFirst();
        List<?> path = first.get("headingPath") instanceof List<?> list ? list : List.of();
        String chapter = path.isEmpty() ? "" : Objects.toString(path.getFirst());
        String name = path.size() > 2 ? Objects.toString(path.get(2)) : Objects.toString(first.get("title"), key);
        int chars = items
            .stream()
            .filter(chunk -> usable(chunk, math))
            .mapToInt(chunk -> cleanText(Objects.toString(chunk.get("chunkText"), "")).length())
            .sum();
        return new ClassAiExamDTO.SourceUnit(
            key,
            chapter,
            "Bài " + first.get("lessonNumber") + ". " + name,
            integer(first.get("chapterNumber")),
            integer(first.get("lessonNumber")),
            chars >= MIN_UNIT_CHARS
        );
    }

    private SourceKind kind(Object contentType) {
        return switch (Objects.toString(contentType, "")) {
            case "concept", "definition" -> SourceKind.THEORY;
            case "example" -> SourceKind.EXAMPLE;
            default -> SourceKind.REFERENCE;
        };
    }

    /** Ảnh chưa được mô tả bằng chữ, nên đoạn Toán có ảnh có thể thiếu dữ kiện. */
    private boolean usable(Map<String, Object> chunk, boolean math) {
        return !math || !(chunk.get("imageRefs") instanceof List<?> images) || images.isEmpty();
    }

    private boolean isMath(LearningDocument document) {
        return "Toán".equalsIgnoreCase(Objects.toString(document.getSourceMetadata().get("subjectName"), ""));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> metadataChunks(LearningDocument document) {
        return document.getSourceMetadata().get("chunks") instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
    }

    static String cleanText(String text) {
        return text == null ? "" : text.replaceAll("!\\[[^\\]]*\\]\\([^)\\n]*\\)", "").replaceAll("\\n{3,}", "\n\n").strip();
    }

    private Integer integer(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException insufficient() {
        return new ResponseStatusException(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "Bài đã chọn không đủ nội dung dạng chữ để ra đề, vui lòng chọn thêm bài"
        );
    }
}
