package com.lumi.service.ai.exam;

import com.lumi.service.ai.LessonSummaryService;
import com.lumi.service.ai.exam.ExamAiModels.Segment;
import com.lumi.service.ai.exam.ExamAiModels.Source;
import com.lumi.service.storage.CourseFileValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Trích văn bản từ file giáo viên tải lên cho đúng một lần tạo đề; không đưa vào kho tài liệu. */
@Service
@RequiredArgsConstructor
public class ExamUploadSourceService {

    private static final Logger LOG = LoggerFactory.getLogger(ExamUploadSourceService.class);
    static final long MAX_BYTES = 10 * 1024 * 1024L;
    static final int MAX_PAGES = 100;
    private static final int MIN_CHARS = 300;
    private static final int SEGMENT_CHARS = 2500;

    private final CourseFileValidator validator;
    private final ObjectProvider<LessonSummaryService> extractor;
    private final AiExamProperties properties;

    /** Kiểm tra rẻ, làm trước khi giữ lượt AI. */
    public void precheck(MultipartFile file) {
        if (file == null || file.isEmpty()) throw bad("Vui lòng chọn file tài liệu");
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "File không được vượt quá 10 MB");
        }
    }

    public Source load(MultipartFile file) {
        precheck(file);
        byte[] bytes;
        String name;
        try (var valid = validator.validate(file, CourseFileValidator.Kind.DOCUMENT)) {
            bytes = Files.readAllBytes(valid.path());
            name = valid.name();
        } catch (IOException failure) {
            throw bad("Không đọc được file");
        }
        LessonSummaryService service = extractor.getIfAvailable();
        if (service == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa bật trích xuất tài liệu");

        List<Segment> segments = name.toLowerCase(Locale.ROOT).endsWith(".pdf")
            ? pdf(bytes, name)
            : split(name, extract(service, bytes, name).content());
        int total = segments
            .stream()
            .mapToInt(segment -> segment.text().length())
            .sum();
        if (total < MIN_CHARS) throw unprocessable("Tài liệu không đủ nội dung dạng chữ để ra đề");
        if (total > properties.getMaxSourceChars()) throw bad("Tài liệu quá dài, vui lòng tách thành file nhỏ hơn");

        // Bộ phân loại tự cho qua khi AI lỗi, nên đây chỉ là lớp lọc sớm; giáo viên vẫn phải duyệt đề.
        String sample = segments.stream().limit(3).map(Segment::text).reduce("", (left, right) -> left + "\n" + right);
        if (!service.classifyCurriculum(sample).isValid()) {
            throw unprocessable("Tài liệu không thuộc Toán hoặc Lịch sử lớp 1–9");
        }
        return new Source(null, name, "sha256:" + sha256(bytes).substring(0, 32), List.of(), List.copyOf(segments));
    }

    private List<Segment> pdf(byte[] bytes, String name) {
        List<String> pages = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(bytes)) {
            int count = document.getNumberOfPages();
            if (count > MAX_PAGES) throw bad("PDF không được vượt quá " + MAX_PAGES + " trang");
            PDFTextStripper stripper = new PDFTextStripper();
            for (int page = 1; page <= count; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(stripper.getText(document).strip());
            }
        } catch (IOException failure) {
            throw bad("Không đọc được file PDF");
        }
        int chars = pages.stream().mapToInt(String::length).sum();
        if (chars < pages.size() * 30) {
            throw unprocessable("PDF dạng ảnh scan chưa được hỗ trợ. Vui lòng dùng tài liệu có nội dung dạng chữ");
        }
        List<Segment> segments = new ArrayList<>();
        for (int index = 0; index < pages.size(); index++) {
            add(segments, name + ", trang PDF " + (index + 1), index + 1, pages.get(index));
        }
        return segments;
    }

    private LessonSummaryService.DocumentExtraction extract(LessonSummaryService service, byte[] bytes, String name) {
        try {
            return service.extractDocument(bytes, name, false);
        } catch (RuntimeException failure) {
            LOG.warn("Exam source extraction failed: {}", failure.toString());
            throw unprocessable("Không trích xuất được nội dung tài liệu");
        }
    }

    static List<Segment> split(String name, String content) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        for (String paragraph : content.split("\\n\\s*\\n")) {
            if (!block.isEmpty() && block.length() + paragraph.length() > SEGMENT_CHARS) {
                add(segments, name + ", đoạn " + (segments.size() + 1), null, block.toString());
                block.setLength(0);
            }
            block.append(paragraph.strip()).append("\n\n");
        }
        add(segments, name + ", đoạn " + (segments.size() + 1), null, block.toString());
        return segments;
    }

    private static void add(List<Segment> segments, String label, Integer page, String text) {
        if (!text.isBlank()) segments.add(new Segment(segments.size() + 1, label, page, null, text.strip()));
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException unprocessable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
