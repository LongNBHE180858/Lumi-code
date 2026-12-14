package com.lumi.service.util;

import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.QuestionOption;
import com.lumi.domain.User;
import com.lumi.service.dto.ParentPracticeDTO;
import com.lumi.service.storage.CourseObjectStorage;
import com.lumi.service.util.PracticeMasteryCalculator.DifficultyTier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Các hàm tiện ích thuần xử lý cấu hình, lọc dữ liệu và ánh xạ DTO cho bài luyện tập phụ huynh giao.
 */
public final class ParentPracticeHelper {

    public record PracticeConfig(Long subjectId, String focusType, List<Long> knowledgeNodeIds) {}

    private static final Pattern MARKDOWN_IMAGE_PATTERN = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)");

    private ParentPracticeHelper() {}

    // Ánh xạ entity KnowledgeNode sang DTO TagOption gọn nhẹ cho giao diện chọn chủ đề
    public static ParentPracticeDTO.TagOption toTagOption(KnowledgeNode node) {
        return ParentPracticeDTO.TagOption.builder()
            .nodeId(node.getId())
            .title(node.getTitle())
            .gradeLevel(node.getGrade() != null ? node.getGrade().getLevel() : null)
            .semester(node.getSemester() != null && node.getSemester() == 2 ? 2 : 1)
            .build();
    }

    // Ánh xạ đáp án QuestionOption sang DTO OptionView (ẩn cờ đáp án đúng khi học sinh đang làm bài)
    public static ParentPracticeDTO.OptionView toOptionView(QuestionOption option, boolean revealCorrect) {
        return ParentPracticeDTO.OptionView.builder()
            .id(option.getId())
            .content(option.getContent())
            .orderIndex(option.getOrderIndex())
            .isCorrect(revealCorrect ? Boolean.TRUE.equals(option.getIsCorrect()) : null)
            .build();
    }

    // Kiểm tra mức độ khó của câu hỏi có khớp với tầng Dễ / Trung bình / Khó đang lọc hay không
    public static boolean matchesDifficultyTier(Integer diff, String tierFilter) {
        if (tierFilter == null || tierFilter.isBlank() || "ALL".equalsIgnoreCase(tierFilter)) return true;
        DifficultyTier tier = PracticeMasteryCalculator.resolveDifficultyTier(diff);
        return tier.name().equalsIgnoreCase(tierFilter.trim());
    }

    // Loại bỏ các ID null/âm và giữ nguyên thứ tự chọn
    public static Set<Long> sanitizeIds(Collection<Long> raw) {
        if (raw == null || raw.isEmpty()) return Set.of();
        return raw
            .stream()
            .filter(id -> id != null && id > 0)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    // Chuẩn hóa loại mục tiêu ôn tập về WEAKNESS | STRENGTH | MIXED
    public static String normalizeFocusType(String raw) {
        if ("STRENGTH".equalsIgnoreCase(raw)) return "STRENGTH";
        if ("MIXED".equalsIgnoreCase(raw)) return "MIXED";
        return "WEAKNESS";
    }

    // Đóng gói thông tin môn học, mục tiêu và danh sách tag kiến thức thành JSON lưu vào exam.assessmentConfig
    public static String writePracticeConfig(ObjectMapper objectMapper, PracticeConfig cfg) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("subjectId", cfg.subjectId());
            m.put("focusType", cfg.focusType());
            m.put("knowledgeNodeIds", cfg.knowledgeNodeIds());
            return objectMapper.writeValueAsString(m);
        } catch (Exception ex) {
            return "{}";
        }
    }

    // Đọc lại thông tin môn học, mục tiêu và danh sách tag kiến thức từ exam.assessmentConfig
    public static PracticeConfig parsePracticeConfig(ObjectMapper objectMapper, String json) {
        if (json == null || json.isBlank()) {
            return new PracticeConfig(null, "WEAKNESS", List.of());
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            Long subjectId = root.hasNonNull("subjectId") ? root.get("subjectId").asLong() : null;
            String focusType = root.hasNonNull("focusType") ? root.get("focusType").asString("WEAKNESS") : "WEAKNESS";
            List<Long> ids = new ArrayList<>();
            JsonNode arr = root.get("knowledgeNodeIds");
            if (arr != null && arr.isArray()) {
                for (JsonNode item : arr) {
                    if (item.isNumber()) ids.add(item.asLong());
                }
            }
            return new PracticeConfig(subjectId, focusType, ids);
        } catch (Exception ex) {
            return new PracticeConfig(null, "WEAKNESS", List.of());
        }
    }

    // Lấy tên hiển thị ưu tiên họ tên đầy đủ của người dùng
    public static String displayName(User user) {
        if (user == null) return "";
        String full = (
            (user.getFirstName() != null ? user.getFirstName() : "") +
            " " +
            (user.getLastName() != null ? user.getLastName() : "")
        ).trim();
        return full.isEmpty() ? user.getLogin() : full;
    }

    // Tạo chữ ký chuẩn hóa từ nội dung câu hỏi và bộ đáp án (kèm cờ đúng/sai) để khử trùng câu hỏi giống hệt nhau
    public static String buildQuestionFingerprint(String content, List<QuestionOption> options) {
        String normContent = normalizeText(content);
        if (options == null || options.isEmpty()) {
            return normContent;
        }
        String sortedOptions = options
            .stream()
            .map(o -> Boolean.TRUE.equals(o.getIsCorrect()) + ":" + normalizeText(o.getContent()))
            .sorted()
            .collect(Collectors.joining("||"));
        return normContent + "###" + sortedOptions;
    }

    private static String normalizeText(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    // Chặn lưu ảnh base64 trực tiếp vào cơ sở dữ liệu; bắt buộc phải tải ảnh lên cloud storage trước
    public static void validateNoInlineBase64Image(String content) {
        if (content != null && content.toLowerCase(Locale.ROOT).contains("data:image/")) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Ảnh câu hỏi phải được tải lên cloud, không được lưu trực tiếp dạng base64."
            );
        }
    }

    // Chuyển các đường dẫn ảnh R2 lưu sạch trong DB sang presigned URL có hiệu lực để hiển thị trên giao diện
    public static String resolveCloudImageContent(String content, CourseObjectStorage storage) {
        if (content == null || content.isBlank() || storage == null) return content;
        Matcher matcher = MARKDOWN_IMAGE_PATTERN.matcher(content);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String alt = matcher.group(1);
            String rawUrl = matcher.group(2);
            String resolvedUrl = rawUrl;
            if (storage.isParentQuestionImageReference(rawUrl)) {
                try {
                    resolvedUrl = storage.access(rawUrl, alt == null || alt.isBlank() ? "question-image" : alt, false).url();
                } catch (RuntimeException ignored) {
                    resolvedUrl = rawUrl;
                }
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement("![" + alt + "](" + resolvedUrl + ")"));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    // Tách phần text thuần và thông tin ảnh R2 (storageUrl + previewUrl) từ nội dung markdown câu hỏi khi nạp form chỉnh sửa
    public static ExtractedQuestionContent extractCloudImageContent(String content, CourseObjectStorage storage) {
        if (content == null || content.isBlank()) {
            return new ExtractedQuestionContent("", null);
        }
        Matcher matcher = MARKDOWN_IMAGE_PATTERN.matcher(content);
        if (!matcher.find()) {
            return new ExtractedQuestionContent(content.trim(), null);
        }
        String alt = matcher.group(1);
        String rawUrl = matcher.group(2);
        String textOnly = (content.substring(0, matcher.start()) + content.substring(matcher.end())).trim();
        String previewUrl = rawUrl;
        if (storage != null && storage.isParentQuestionImageReference(rawUrl)) {
            try {
                previewUrl = storage.access(rawUrl, alt == null || alt.isBlank() ? "question-image" : alt, false).url();
            } catch (RuntimeException ignored) {
                previewUrl = rawUrl;
            }
        }
        return new ExtractedQuestionContent(
            textOnly,
            ParentPracticeDTO.UploadedImageResponse.builder()
                .storageUrl(rawUrl)
                .previewUrl(previewUrl)
                .fileName(alt == null || alt.isBlank() ? "Hình minh họa" : alt)
                .build()
        );
    }

    public record ExtractedQuestionContent(String text, ParentPracticeDTO.UploadedImageResponse image) {}
}
