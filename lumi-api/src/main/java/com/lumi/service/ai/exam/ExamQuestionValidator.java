package com.lumi.service.ai.exam;

import com.lumi.service.ai.exam.ExamAiModels.GeneratedQuestion;
import com.lumi.service.ai.exam.ExamAiModels.Source;
import java.text.Normalizer;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * rejectReason: lỗi phải loại câu. defect: câu dùng được sau khi giáo viên sửa.
 * Cả hai trả null khi không có lỗi.
 */
public final class ExamQuestionValidator {

    private static final Pattern FIGURE = Pattern.compile(
        "(?iu)(hình vẽ|(hình|lược đồ|biểu đồ|bản đồ|tranh|ảnh|bảng)\\s+(bên|dưới đây|sau đây|ở trên|\\d))"
    );
    private static final Pattern SOURCE_WORDS = Pattern.compile("(?iu)nguồn\\s+(số\\s+)?\\[?\\d|\\[nguồn|đoạn trích");
    private static final Pattern LETTER_REFERENCE = Pattern.compile("(?u)([Đđ]áp án|[Pp]hương án|[Ll]ựa chọn)\\s+[ABCD](?![\\p{L}\\d])");
    private static final Pattern POSITION_REFERENCE = Pattern.compile(
        "(?iu)(đáp án|phương án|lựa chọn)\\s+(đầu tiên|cuối cùng|thứ\\s+(nhất|hai|ba|tư|\\d))"
    );
    private static final Pattern LATEX_COMMAND = Pattern.compile("\\\\[A-Za-z]+");
    /** Phần đã nằm trong dấu công thức hoặc môi trường mà trang hiển thị dựng được. */
    private static final Pattern MATH = Pattern.compile(
        "\\$\\$.+?\\$\\$|(?<!\\\\)\\$.+?(?<!\\\\)\\$|\\\\\\(.+?\\\\\\)|\\\\\\[.+?\\\\\\]|\\\\begin\\{([a-z]+\\*?)\\}.+?\\\\end\\{\\1\\}",
        Pattern.DOTALL
    );
    private static final Pattern DOLLAR = Pattern.compile("(?<!\\\\)\\$");
    private static final Pattern BEGIN_END = Pattern.compile("\\\\(begin|end)\\{([a-z]+\\*?)\\}");
    /** Lệnh bị mất dấu gạch chéo vì JSON hiểu thành xuống dòng. */
    private static final Pattern BROKEN_NEWLINE = Pattern.compile("\\n(?=(eq|otin|eg|abla|onumber|mid|leq|geq|exists)(?![A-Za-z]))");
    private static final Pattern DRAFT_THINKING = Pattern.compile(
        "(?iu)(thực chất:|chọn đáp án đúng dạng|xin lỗi|đề bài (bị )?sai|không có (lựa chọn|đáp án|phương án) nào (đúng|phù hợp)|onumber)"
    );
    private static final Pattern FOREIGN_WORD = Pattern.compile("(?iu)(?<![\\p{L}\\\\])et(?!\\p{L})");
    /** Kí tự điều khiển do JSON hiểu nhầm lệnh LaTeX chưa escape (frac, times, rightarrow, beta...). */
    private static final Pattern BROKEN_ESCAPE = Pattern.compile("([\\t\\f\\x08\\r])(?=[A-Za-z])");
    private static final Pattern ALL_OF_ABOVE = Pattern.compile("(?iu)(tất cả|cả ba|cả bốn|các).*(đáp án|phương án|ý).*(trên|đúng)|không có đáp án");

    private ExamQuestionValidator() {}

    public static String rejectReason(GeneratedQuestion question, Source source, Set<String> existingContents) {
        if (question == null || blank(question.content())) return "Thiếu nội dung";
        String structure = structureError(question.options(), question.correctIndex());
        if (structure != null) return structure;
        if (blank(question.explanation())) return "Thiếu lời giải";
        // Tạm ngừng kiểm giới hạn số từ (GB-58) theo yêu cầu; vẫn bắt buộc có lời giải.
        if (question.difficulty() == null || question.difficulty() < 1 || question.difficulty() > 4) return "Sai độ khó";
        if (FIGURE.matcher(question.content()).find()) return "Câu phụ thuộc hình";
        if (existingContents.contains(duplicateKey(question.content()))) return "Trùng câu";
        var segment = source.segment(question.sourceNumber());
        if (segment == null) return "Nguồn không tồn tại";
        return null;
    }

    /** Lỗi không làm hỏng cấu trúc: giữ câu ở trạng thái cần giáo viên xem. */
    public static String defect(GeneratedQuestion question) {
        List<String> texts = new java.util.ArrayList<>(question.options());
        texts.add(question.content());
        texts.add(question.explanation());
        if (texts.stream().anyMatch(ExamQuestionValidator::brokenLatex)) return "Công thức trong câu bị lỗi";
        if (texts.stream().anyMatch(text -> DRAFT_THINKING.matcher(text).find())) return "Câu lẫn phần suy nghĩ nháp";
        if (texts.stream().anyMatch(text -> FOREIGN_WORD.matcher(MATH.matcher(text).replaceAll(" ")).find())) return "Câu lẫn từ nước ngoài";
        if (SOURCE_WORDS.matcher(question.content()).find()) return "Câu nhắc tới nguồn";
        // Đáp án được xáo lại ở server nên không được nhắc chữ cái hay vị trí.
        if (LETTER_REFERENCE.matcher(question.explanation()).find()) return "Lời giải nhắc chữ cái đáp án";
        if (POSITION_REFERENCE.matcher(question.explanation()).find()) return "Lời giải nhắc vị trí đáp án";
        if (question.options().stream().anyMatch(option -> ALL_OF_ABOVE.matcher(option).find())) return "Đáp án dạng tất cả/không có";
        return null;
    }

    /** Kiểm câu giáo viên sửa: chỉ cấu trúc và công thức, không xét cách diễn đạt. */
    public static String editError(String content, List<String> options, Integer correctIndex, String explanation) {
        String structure = structureError(options, correctIndex);
        if (structure != null) return structure;
        if (brokenLatex(content)) return "Công thức trong nội dung câu hỏi bị lỗi";
        if (options.stream().anyMatch(ExamQuestionValidator::brokenLatex)) return "Công thức trong đáp án bị lỗi";
        if (brokenLatex(explanation)) return "Công thức trong lời giải bị lỗi";
        return null;
    }

    static boolean brokenLatex(String text) {
        if (DOLLAR.matcher(text).results().count() % 2 != 0) return true;
        java.util.ArrayDeque<String> open = new java.util.ArrayDeque<>();
        var environments = BEGIN_END.matcher(text);
        while (environments.find()) {
            if ("begin".equals(environments.group(1))) open.push(environments.group(2));
            else if (open.isEmpty() || !open.pop().equals(environments.group(2))) return true;
        }
        if (!open.isEmpty()) return true;
        int depth = 0;
        for (int index = 0; index < text.length(); index++) {
            char value = text.charAt(index);
            if (value == '\\') index++;
            else if (value == '{') depth++;
            else if (value == '}' && --depth < 0) return true;
        }
        if (depth != 0) return true;
        return LATEX_COMMAND.matcher(MATH.matcher(text).replaceAll(" ")).find();
    }

    /** Đáp án chỉ gồm công thức mà quên dấu $ thì bọc lại; có chữ thì để giáo viên xem. */
    public static String repairOption(String option) {
        String text = repairLatex(option);
        if (text == null || text.contains("$") || MATH.matcher(text).find() || !LATEX_COMMAND.matcher(text).find()) return text;
        boolean hasWords = Pattern.compile("\\p{L}{3,}").matcher(LATEX_COMMAND.matcher(text).replaceAll(" ")).find();
        return hasWords ? text : "$" + text.strip() + "$";
    }

    public static String structureError(List<String> options, Integer correctIndex) {
        if (options == null || options.size() != 4 || options.stream().anyMatch(ExamQuestionValidator::blank)) return "Phải có đúng 4 đáp án";
        // So sánh giữ ký hiệu toán: 'x > 1' và 'x < 1' là hai đáp án khác nhau.
        Set<String> distinct = options.stream().map(ExamQuestionValidator::duplicateKey).collect(Collectors.toSet());
        if (distinct.size() != 4) return "Đáp án bị trùng";
        if (correctIndex == null || correctIndex < 0 || correctIndex > 3) return "Đáp án đúng không hợp lệ";
        return null;
    }

    /** Khóa so trùng: chỉ bỏ khác biệt khoảng trắng, giữ mọi ký hiệu toán. */
    public static String duplicateKey(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
    }

    /** Khôi phục dấu gạch chéo của lệnh LaTeX bị JSON biến thành kí tự điều khiển. */
    public static String repairLatex(String text) {
        if (text == null) return null;
        String restored = BROKEN_NEWLINE.matcher(text).replaceAll("\\\\n");
        return BROKEN_ESCAPE.matcher(restored).replaceAll(match ->
            switch (match.group(1).charAt(0)) {
                case '\t' -> "\\\\t";
                case '\f' -> "\\\\f";
                case '\r' -> "\\\\r";
                default -> "\\\\b";
            }
        );
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
