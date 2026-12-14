package com.lumi.service.ai.exam;

import static org.assertj.core.api.Assertions.assertThat;

import com.lumi.service.ai.exam.ExamAiModels.GeneratedQuestion;
import com.lumi.service.ai.exam.ExamAiModels.Segment;
import com.lumi.service.ai.exam.ExamAiModels.Source;
import com.lumi.service.ai.exam.ExamAiModels.SourceKind;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ExamQuestionValidatorTest {

    static final String TEXT = "Phương trình **bậc nhất hai ẩn** x và y có dạng $ax + by = c$, trong đó a khác 0 hoặc b khác 0.";
    static final Source SOURCE = new Source(
        1L,
        "Toán 9",
        "1",
        List.of("bai-01"),
        List.of(new Segment(1, "trang 6", 6, 9L, TEXT, SourceKind.THEORY))
    );
    private static final List<String> OPTIONS = List.of("x > 1", "x < 1", "x = 1", "x ≠ 1");

    private static GeneratedQuestion question(String content, List<String> options, Integer correct, String explanation) {
        return new GeneratedQuestion(content, options, correct, explanation, 1, 1);
    }

    private static GeneratedQuestion withExplanation(String explanation) {
        return question("Phương trình nào là bậc nhất hai ẩn?", OPTIONS, 0, explanation);
    }

    private String reject(GeneratedQuestion question) {
        return ExamQuestionValidator.rejectReason(question, SOURCE, Set.of());
    }

    @Test
    void acceptsAValidQuestion() {
        assertThat(reject(withExplanation("Ngắn."))).isNull();
        assertThat(ExamQuestionValidator.defect(withExplanation("Ngắn."))).isNull();
    }

    @Test
    void rejectsWrongStructure() {
        assertThat(reject(question("Câu", List.of("a", "b", "c"), 0, "Giải"))).contains("4 đáp án");
        assertThat(reject(question("Câu", List.of("a", " a ", "c", "d"), 0, "Giải"))).contains("trùng");
        assertThat(reject(question("Câu", OPTIONS, 4, "Giải"))).contains("không hợp lệ");
        assertThat(reject(question("Câu", OPTIONS, null, "Giải"))).contains("không hợp lệ");
        assertThat(reject(question("Câu", OPTIONS, 0, "  "))).isEqualTo("Thiếu lời giải");
        assertThat(reject(question("Câu", OPTIONS, 0, null))).isEqualTo("Thiếu lời giải");
    }

    @Test
    void acceptsAnyNonBlankExplanationLengthWhileWordLimitIsDisabled() {
        assertThat(reject(withExplanation("từ ".repeat(501)))).isNull();
    }

    @Test
    void rejectsUnknownSource() {
        for (Integer number : new Integer[] { 7, null }) {
            assertThat(reject(new GeneratedQuestion("Câu", OPTIONS, 0, "Giải", 1, number))).contains("Nguồn");
        }
    }

    @Test
    void rejectsFigureDependentAndDuplicateQuestions() {
        assertThat(reject(question("Cho hình vẽ, tính x", OPTIONS, 0, "Giải"))).contains("hình");
        var base = withExplanation("Giải");
        assertThat(
            ExamQuestionValidator.rejectReason(base, SOURCE, Set.of(ExamQuestionValidator.duplicateKey(base.content())))
        ).contains("Trùng");
        assertThat(reject(question("Một hình tròn có bán kính 3 cm thì diện tích bằng bao nhiêu?", OPTIONS, 0, "Giải"))).isNull();
    }

    @Test
    void onlyFourDifficultyLevelsAreAccepted() {
        for (int level : List.of(0, 5)) {
            assertThat(reject(new GeneratedQuestion("Câu", OPTIONS, 0, "Giải", level, 1))).contains("độ khó");
        }
        assertThat(reject(new GeneratedQuestion("Câu", OPTIONS, 0, "Giải", 4, 1))).isNull();
    }

    @Test
    void answerPositionReferencesAreKeptForTeacherReviewBecauseOptionsAreShuffled() {
        for (String text : List.of("nên chọn đáp án B.", "Do đó phương án đầu tiên đúng.", "lựa chọn thứ hai sai", "đáp án cuối cùng")) {
            assertThat(reject(withExplanation(text))).isNull();
            assertThat(ExamQuestionValidator.defect(withExplanation(text))).contains("đáp án");
        }
        for (String text : List.of("nên đây là đáp án đúng.", "đáp án 13 thuộc địa")) {
            assertThat(ExamQuestionValidator.defect(withExplanation(text))).isNull();
        }
    }

    @Test
    void detectsBrokenFormulasAndDraftThinkingFromRealGeneratedQuestions() {
        assertThat(
            ExamQuestionValidator.defect(
                withExplanation(
                    "Nghiệm là $\\begin{cases} x \\text{ tuỳ ý} \\ y = 3x - 5 \\text{.} \\big/ onumber\\begin{cases}x\\\\y=3x-5. Do đó chọn đáp án đúng dạng biểu diễn."
                )
            )
        ).contains("Công thức");
        assertThat(ExamQuestionValidator.defect(withExplanation("thỏa mãn $a^2 + b^2 eq 0 nên đúng"))).contains("Công thức");
        assertThat(ExamQuestionValidator.defect(withExplanation("Thực chất: cần xem lại."))).contains("suy nghĩ nháp");
        assertThat(
            ExamQuestionValidator.defect(question("Câu", List.of("Số nhỏ là 310 et số lớn là 696", "b", "c", "d"), 0, "Giải"))
        ).contains("từ nước ngoài");
        assertThat(
            ExamQuestionValidator.defect(
                question("Câu", List.of("Mỗi giờ hai người làm được \\frac{1}{16} công việc", "b", "c", "d"), 0, "Giải")
            )
        ).contains("Công thức");
    }

    @Test
    void validFormulasAreNotReported() {
        for (String text : List.of(
            "$\\begin{cases} x + 2y = 4 \\\\ 2x + 4y = 8 \\end{cases}$",
            "\\begin{cases} x = 1 \\\\ y = 2 \\end{cases}",
            "Tập $\\{1; 2\\}$ và $\\frac{1}{2}$, $$x^2$$, \\(y\\)",
            "Không có công thức"
        )) {
            assertThat(ExamQuestionValidator.brokenLatex(text)).as(text).isFalse();
        }
    }

    @Test
    void repairsCommandsDamagedByJsonAndUndelimitedOptions() {
        assertThat(ExamQuestionValidator.repairLatex("$\frac{1}{2} \times a \neq 0$")).isEqualTo("$\\frac{1}{2} \\times a \\neq 0$");
        assertThat(ExamQuestionValidator.repairLatex("dòng một\ndòng hai")).isEqualTo("dòng một\ndòng hai");
        assertThat(ExamQuestionValidator.repairOption("\\frac{1}{x} = \\frac{3}{2}")).isEqualTo("$\\frac{1}{x} = \\frac{3}{2}$");
        assertThat(ExamQuestionValidator.repairOption("$x$")).isEqualTo("$x$");
        assertThat(ExamQuestionValidator.repairOption("Vô nghiệm")).isEqualTo("Vô nghiệm");
        assertThat(ExamQuestionValidator.repairOption("\\begin{cases} x = 1 \\\\ y = 2 \\end{cases}")).startsWith("\\begin");
    }
}
