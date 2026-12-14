package com.lumi.service;

import com.lumi.domain.Course;
import com.lumi.domain.Grade;
import com.lumi.domain.Subject;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Danh mục mục lục sách giáo khoa chuẩn (Bộ GD&ĐT - Bộ sách Kết nối tri thức với cuộc sống).
 * Cung cấp đầy đủ toàn bộ từ Lớp 1 đến Lớp 9 cho môn Toán và từ Lớp 4 đến Lớp 9 cho môn Lịch sử.
 */
@Component
public class SgkCurriculumCatalog {

    public record SgkChapterTemplate(String title, List<String> lessonTitles) {}

    public record SgkSemesterChapter(Integer semester, String title, List<String> lessonTitles) {}

    private final Map<String, List<SgkChapterTemplate>> catalog = new HashMap<>();

    public SgkCurriculumCatalog() {
        initCatalog();
    }

    public List<SgkChapterTemplate> getCurriculum(Course course) {
        return getCurriculum(course, null, true);
    }

    public List<SgkChapterTemplate> getCurriculum(Course course, Integer requestedSemester) {
        return getCurriculum(course, requestedSemester, true);
    }

    public List<SgkChapterTemplate> getCurriculum(Course course, Integer requestedSemester, Boolean includeTags) {
        if (course == null) return Collections.emptyList();

        String subjectKey = normalizeSubject(course.getSubject());
        int gradeLevel = resolveGradeLevel(course);

        String courseTitle = course.getTitle() != null ? course.getTitle().toLowerCase() : "";
        boolean isHk1 =
            (requestedSemester != null && requestedSemester == 1) ||
            (requestedSemester == null &&
                (courseTitle.contains("học kỳ 1") ||
                    courseTitle.contains("kỳ 1") ||
                    courseTitle.contains("hk1") ||
                    courseTitle.contains("hk 1") ||
                    courseTitle.contains("tập 1")));
        boolean isHk2 =
            (requestedSemester != null && requestedSemester == 2) ||
            (requestedSemester == null &&
                (courseTitle.contains("học kỳ 2") ||
                    courseTitle.contains("kỳ 2") ||
                    courseTitle.contains("hk2") ||
                    courseTitle.contains("hk 2") ||
                    courseTitle.contains("tập 2")));

        List<SgkChapterTemplate> result = null;

        // 1. Tìm theo Subject + Grade + Semester
        if (isHk1) {
            String hk1Key = subjectKey + "_" + gradeLevel + "_hk1";
            if (catalog.containsKey(hk1Key)) result = catalog.get(hk1Key);
        } else if (isHk2) {
            String hk2Key = subjectKey + "_" + gradeLevel + "_hk2";
            if (catalog.containsKey(hk2Key)) result = catalog.get(hk2Key);
        }

        // 2. Tìm theo Subject + Grade cả năm
        if (result == null) {
            String generalKey = subjectKey + "_" + gradeLevel;
            if (catalog.containsKey(generalKey)) {
                List<SgkChapterTemplate> full = catalog.get(generalKey);
                if (isHk1 && full.size() > 3) {
                    result = full.subList(0, (full.size() + 1) / 2);
                } else if (isHk2 && full.size() > 3) {
                    result = full.subList((full.size() + 1) / 2, full.size());
                } else {
                    result = full;
                }
            }
        }

        // 3. Fallback: Tạo khung chuẩn SGK tự động theo môn và lớp
        if (result == null) {
            result = generateFallbackCurriculum(
                course.getSubject() != null ? course.getSubject().getName() : "Bộ môn",
                gradeLevel,
                isHk1,
                isHk2
            );
        }

        if (Boolean.FALSE.equals(includeTags)) {
            return stripTags(result);
        }
        return result;
    }

    public List<SgkSemesterChapter> getCurriculumWithSemesters(Subject subject, int gradeLevel) {
        if (subject == null || gradeLevel <= 0) return Collections.emptyList();
        String subjectKey = normalizeSubject(subject);
        String hk1Key = subjectKey + "_" + gradeLevel + "_hk1";
        String hk2Key = subjectKey + "_" + gradeLevel + "_hk2";
        List<SgkSemesterChapter> out = new ArrayList<>();
        if (catalog.containsKey(hk1Key) || catalog.containsKey(hk2Key)) {
            if (catalog.containsKey(hk1Key)) {
                for (SgkChapterTemplate ch : catalog.get(hk1Key)) {
                    out.add(new SgkSemesterChapter(1, ch.title(), ch.lessonTitles()));
                }
            }
            if (catalog.containsKey(hk2Key)) {
                for (SgkChapterTemplate ch : catalog.get(hk2Key)) {
                    out.add(new SgkSemesterChapter(2, ch.title(), ch.lessonTitles()));
                }
            }
            return out;
        }
        String generalKey = subjectKey + "_" + gradeLevel;
        if (catalog.containsKey(generalKey)) {
            List<SgkChapterTemplate> full = catalog.get(generalKey);
            int splitIdx = full.size() > 3 ? (full.size() + 1) / 2 : full.size();
            for (int i = 0; i < full.size(); i++) {
                SgkChapterTemplate ch = full.get(i);
                Integer sem = full.size() > 3 ? (i < splitIdx ? 1 : 2) : null;
                out.add(new SgkSemesterChapter(sem, ch.title(), ch.lessonTitles()));
            }
        }
        return out;
    }

    public String resolveSubjectKey(Subject subject) {
        return normalizeSubject(subject);
    }

    private List<SgkChapterTemplate> stripTags(List<SgkChapterTemplate> list) {
        if (list == null) return Collections.emptyList();
        List<SgkChapterTemplate> stripped = new ArrayList<>();
        for (var ch : list) {
            String chTitle = ch.title().replaceAll("\\s*\\(Mạch [^)]+\\)", "").replaceAll("\\s*\\(Tích hợp [^)]+\\)", "").trim();
            List<String> lsTitles = ch
                .lessonTitles()
                .stream()
                .map(t -> t.replaceAll("\\s*\\[(Địa lí|Lịch sử|Địa lí - Lịch sử)\\]", "").trim())
                .toList();
            stripped.add(new SgkChapterTemplate(chTitle, lsTitles));
        }
        return stripped;
    }

    private int resolveGradeLevel(Course course) {
        if (course.getGrade() != null) {
            if (course.getGrade().getLevel() != null && course.getGrade().getLevel() > 0) {
                return course.getGrade().getLevel();
            }
            if (course.getGrade().getName() != null) {
                int extracted = extractGradeFromTitle(course.getGrade().getName());
                if (extracted > 0) return extracted;
            }
        }
        return extractGradeFromTitle(course.getTitle());
    }

    private String normalizeSubject(Subject subject) {
        if (subject == null || subject.getName() == null) return "toan";
        String normalized = unaccent(subject.getName().toLowerCase().trim());
        if (normalized.contains("toan") || normalized.contains("math")) return "toan";
        if (normalized.contains("su") || normalized.contains("history")) return "su";
        if (normalized.contains("van") || normalized.contains("ngu van") || normalized.contains("literature")) return "van";
        if (normalized.contains("anh") || normalized.contains("english")) return "anh";
        if (normalized.contains("ly") || normalized.contains("vat li") || normalized.contains("physics")) return "ly";
        if (normalized.contains("hoa") || normalized.contains("chemistry")) return "hoa";
        if (normalized.contains("sinh") || normalized.contains("biology")) return "sinh";
        if (normalized.contains("tin") || normalized.contains("informatics")) return "tin";
        if (normalized.contains("dia") || normalized.contains("geography")) return "dia";
        return normalized;
    }

    private int extractGradeFromTitle(String title) {
        if (title == null) return 1;
        Pattern p = Pattern.compile("lớp\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
        var m = p.matcher(title);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {}
        }
        return 1;
    }

    private List<SgkChapterTemplate> generateFallbackCurriculum(String subjectName, int gradeLevel, boolean isHk1, boolean isHk2) {
        String semesterLabel = isHk1 ? " - Học kỳ 1" : isHk2 ? " - Học kỳ 2" : "";
        List<SgkChapterTemplate> list = new ArrayList<>();
        list.add(
            new SgkChapterTemplate(
                "Chương I: Tổng quan & Kiến thức nền tảng " + subjectName + " " + gradeLevel + semesterLabel,
                List.of(
                    "Bài 1: Khởi động & Giới thiệu chương trình học",
                    "Bài 2: Các khái niệm cơ bản & Phương pháp tiếp cận",
                    "Bài 3: Luyện tập & Ứng dụng thực tiễn"
                )
            )
        );
        list.add(
            new SgkChapterTemplate(
                "Chương II: Các chủ đề trọng tâm & Phân tích chuyên sâu",
                List.of(
                    "Bài 4: Khám phá lý thuyết cốt lõi",
                    "Bài 5: Kỹ năng phân tích & Giải quyết vấn đề",
                    "Bài 6: Thực hành rèn luyện kỹ năng",
                    "Bài 7: Luyện tập tổng hợp chương II"
                )
            )
        );
        list.add(
            new SgkChapterTemplate(
                "Chương III: Ứng dụng thực hành & Mở rộng kiến thức",
                List.of("Bài 8: Vận dụng kiến thức vào thực tế", "Bài 9: Chuyên đề nâng cao & Mở rộng", "Bài 10: Thực hành dự án học tập")
            )
        );
        list.add(
            new SgkChapterTemplate(
                "Chương IV: Ôn tập & Đánh giá định kỳ",
                List.of("Bài 11: Hệ thống hóa kiến thức toàn khóa", "Bài 12: Đề ôn tập & Hướng dẫn kiểm tra định kỳ")
            )
        );
        return list;
    }

    private void initCatalog() {
        // ==========================================
        // 1. TOÁN LỚP 1 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_1_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Các số từ 0 đến 10",
                    List.of(
                        "Bài 1: Các số 0, 1, 2, 3, 4, 5",
                        "Bài 2: Bé hơn, dấu <. Nhiều hơn, ít hơn",
                        "Bài 3: Lớn hơn, dấu >. Bằng nhau, dấu =",
                        "Bài 4: So sánh số",
                        "Bài 5: Mấy và mấy",
                        "Bài 6: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Làm quen với một số hình khối",
                    List.of(
                        "Bài 7: Hình vuông, hình tròn, hình tam giác, hình chữ nhật",
                        "Bài 8: Khối lập phương, khối hộp chữ nhật",
                        "Bài 9: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Phép cộng trong phạm vi 10",
                    List.of("Bài 10: Phép cộng trong phạm vi 10", "Bài 11: Bảng cộng trong phạm vi 10", "Bài 12: Luyện tập chung")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Phép trừ trong phạm vi 10",
                    List.of("Bài 13: Phép trừ trong phạm vi 10", "Bài 14: Bảng trừ trong phạm vi 10", "Bài 15: Luyện tập chung")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Ôn tập học kì 1",
                    List.of(
                        "Bài 16: Ôn tập các số trong phạm vi 10",
                        "Bài 17: Ôn tập phép cộng, phép trừ trong phạm vi 10",
                        "Bài 18: Ôn tập hình học",
                        "Bài 19: Ôn tập chung"
                    )
                )
            )
        );
        catalog.put(
            "toan_1_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 6: Các số đến 20",
                    List.of(
                        "Bài 20: Các số từ 11 đến 20",
                        "Bài 21: Phép cộng trong phạm vi 20",
                        "Bài 22: Phép trừ trong phạm vi 20",
                        "Bài 23: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 7: Độ dài và đo độ dài",
                    List.of("Bài 24: Dài hơn, ngắn hơn", "Bài 25: Đo độ dài bằng đơn vị tự quy ước", "Bài 26: Xăng-ti-mét. Đo độ dài")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 8: Phép cộng, phép trừ trong phạm vi 100",
                    List.of(
                        "Bài 27: Các số tròn chục",
                        "Bài 28: Phép cộng số tròn chục",
                        "Bài 29: Phép trừ số tròn chục",
                        "Bài 30: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 9: Thời gian và giờ",
                    List.of("Bài 31: Hôm qua, hôm nay, ngày mai", "Bài 32: Đồng hồ - Xem giờ đúng")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 10: Ôn tập cuối năm",
                    List.of(
                        "Bài 33: Ôn tập các số trong phạm vi 100",
                        "Bài 34: Ôn tập phép cộng, phép trừ trong phạm vi 100",
                        "Bài 35: Ôn tập chung cuối năm"
                    )
                )
            )
        );
        combineYear("toan_1");

        // ==========================================
        // 2. TOÁN LỚP 2 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_2_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Ôn tập và bổ sung",
                    List.of(
                        "Bài 1: Ôn tập các số đến 100",
                        "Bài 2: Tia số. Số liền trước, số liền sau",
                        "Bài 3: Các thành phần của phép cộng, phép trừ",
                        "Bài 4: Hơn, kém nhau bao nhiêu",
                        "Bài 5: Ôn tập phép cộng, phép trừ không nhớ trong phạm vi 100"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Phép cộng, phép trừ qua 10 trong phạm vi 20",
                    List.of(
                        "Bài 6: Điểm. Đoạn thẳng",
                        "Bài 7: Bảng cộng (qua 10)",
                        "Bài 8: Bảng trừ (qua 10)",
                        "Bài 9: Bài toán về nhiều hơn, ít hơn",
                        "Bài 10: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Làm quen với hình phẳng",
                    List.of("Bài 11: Đường thẳng, đường cong", "Bài 12: Độ dài đoạn thẳng", "Bài 13: Thực hành gấp, cắt, ghép hình phẳng")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Phép cộng, phép trừ có nhớ trong phạm vi 100",
                    List.of(
                        "Bài 14: Phép cộng có nhớ trong phạm vi 100",
                        "Bài 15: Phép trừ có nhớ trong phạm vi 100",
                        "Bài 16: Luyện tập chung phép tính có nhớ"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Ôn tập học kì 1",
                    List.of(
                        "Bài 17: Ôn tập các số và phép tính trong phạm vi 100",
                        "Bài 18: Ôn tập hình học và đo lường",
                        "Bài 19: Ôn tập chung học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "toan_2_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 6: Ngày - giờ, ngày - tháng",
                    List.of("Bài 20: Ngày - giờ", "Bài 21: Ngày - tháng", "Bài 22: Luyện tập chung thời gian")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 7: Phép nhân và phép chia",
                    List.of(
                        "Bài 23: Phép nhân",
                        "Bài 24: Thừa số, tích",
                        "Bài 25: Bảng nhân 2, bảng nhân 5",
                        "Bài 26: Phép chia",
                        "Bài 27: Số bị chia, số chia, thương"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 8: Các số trong phạm vi 1000",
                    List.of(
                        "Bài 28: Đơn vị, chục, trăm, nghìn",
                        "Bài 29: Các số có ba chữ số",
                        "Bài 30: So sánh các số có ba chữ số",
                        "Bài 31: Luyện tập chung"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 9: Độ dài và đơn vị đo độ dài",
                    List.of("Bài 32: Đề-xi-mét, mét, ki-lô-mét", "Bài 33: Thực hành đo độ dài", "Bài 34: Luyện tập đo lường")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 10: Phép cộng, phép trừ trong phạm vi 1000",
                    List.of(
                        "Bài 35: Phép cộng không nhớ trong phạm vi 1000",
                        "Bài 36: Phép trừ không nhớ trong phạm vi 1000",
                        "Bài 37: Phép cộng, trừ có nhớ trong phạm vi 1000",
                        "Bài 38: Ôn tập cuối năm"
                    )
                )
            )
        );
        combineYear("toan_2");

        // ==========================================
        // 3. TOÁN LỚP 3 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_3_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Bảng nhân, bảng chia",
                    List.of(
                        "Bài 1: Ôn tập phép nhân, phép chia",
                        "Bài 2: Bảng nhân 6, bảng chia 6",
                        "Bài 3: Bảng nhân 7, bảng chia 7",
                        "Bài 4: Bảng nhân 8, bảng chia 8",
                        "Bài 5: Bảng nhân 9, bảng chia 9",
                        "Bài 6: Luyện tập chung bảng nhân, chia"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Góc, tam giác, tứ giác",
                    List.of("Bài 7: Góc vuông, góc không vuông", "Bài 8: Tam giác, tứ giác", "Bài 9: Chu vi hình tam giác, hình tứ giác")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Phép nhân, phép chia trong phạm vi 1000",
                    List.of(
                        "Bài 10: Nhân số có hai chữ số với số có một chữ số",
                        "Bài 11: Chia số có hai chữ số cho số có một chữ số",
                        "Bài 12: Luyện tập chung phép nhân, chia"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Đơn vị đo độ dài, khối lượng, dung tích",
                    List.of("Bài 13: Mi-li-mét", "Bài 14: Gam", "Bài 15: Mi-li-lít", "Bài 16: Luyện tập chung đo lường")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Ôn tập học kì 1",
                    List.of(
                        "Bài 17: Ôn tập phép nhân, phép chia trong phạm vi 1000",
                        "Bài 18: Ôn tập hình học và đo lường",
                        "Bài 19: Ôn tập chung học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "toan_3_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 6: Các số trong phạm vi 10 000",
                    List.of(
                        "Bài 20: Các số có bốn chữ số",
                        "Bài 21: So sánh các số trong phạm vi 10 000",
                        "Bài 22: Điểm ở giữa, trung điểm của đoạn thẳng"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 7: Phép cộng, phép trừ trong phạm vi 10 000",
                    List.of("Bài 23: Phép cộng trong phạm vi 10 000", "Bài 24: Phép trừ trong phạm vi 10 000", "Bài 25: Luyện tập chung")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 8: Chu vi và diện tích một số hình phẳng",
                    List.of(
                        "Bài 26: Chu vi hình chữ nhật, hình vuông",
                        "Bài 27: Diện tích một hình. Xăng-ti-mét vuông",
                        "Bài 28: Diện tích hình chữ nhật, hình vuông"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 9: Các số trong phạm vi 100 000",
                    List.of("Bài 29: Các số có năm chữ số", "Bài 30: Phép nhân, chia trong phạm vi 100 000", "Bài 31: Ôn tập cuối năm")
                )
            )
        );
        combineYear("toan_3");

        // ==========================================
        // 4. TOÁN LỚP 4 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_4_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Ôn tập và bổ sung",
                    List.of(
                        "Bài 1: Ôn tập các số đến 100 000",
                        "Bài 2: Ôn tập các phép tính trong phạm vi 100 000",
                        "Bài 3: Các số có nhiều chữ số",
                        "Bài 4: Dãy số tự nhiên và so sánh các số tự nhiên",
                        "Bài 5: Luyện tập chung chủ đề 1"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Góc và đơn vị đo góc. Đường thẳng vuông góc, song song",
                    List.of(
                        "Bài 6: Góc nhọn, góc tù, góc bẹt",
                        "Bài 7: Đo góc, đơn vị đo góc độ",
                        "Bài 8: Hai đường thẳng vuông góc",
                        "Bài 9: Hai đường thẳng song song"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Phép cộng và phép trừ",
                    List.of(
                        "Bài 10: Phép cộng các số có nhiều chữ số",
                        "Bài 11: Phép trừ các số có nhiều chữ số",
                        "Bài 12: Tính chất giao hoán và kết hợp của phép cộng",
                        "Bài 13: Luyện tập chung phép cộng và phép trừ"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Một số đơn vị đo khối lượng và thời gian",
                    List.of("Bài 14: Yến, tạ, tấn", "Bài 15: Giây, thế kỉ", "Bài 16: Luyện tập chung đo lường")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Phép nhân và phép chia",
                    List.of(
                        "Bài 17: Nhân với số có một chữ số",
                        "Bài 18: Nhân với số có hai chữ số",
                        "Bài 19: Chia cho số có một chữ số",
                        "Bài 20: Chia cho số có hai chữ số",
                        "Bài 21: Ôn tập học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "toan_4_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 6: Phân số",
                    List.of(
                        "Bài 22: Khái niệm phân số",
                        "Bài 23: Phân số và phép chia số tự nhiên",
                        "Bài 24: Phân số bằng nhau. Rút gọn phân số",
                        "Bài 25: Quy đồng mẫu số các phân số",
                        "Bài 26: So sánh hai phân số"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 7: Các phép tính với phân số",
                    List.of(
                        "Bài 27: Phép cộng phân số",
                        "Bài 28: Phép trừ phân số",
                        "Bài 29: Phép nhân phân số",
                        "Bài 30: Phép chia phân số",
                        "Bài 31: Tìm phân số của một số"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 8: Hình bình hành, hình thoi",
                    List.of(
                        "Bài 32: Hình bình hành và diện tích hình bình hành",
                        "Bài 33: Hình thoi và diện tích hình thoi",
                        "Bài 34: Luyện tập chung hình học"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 9: Ôn tập cuối năm",
                    List.of(
                        "Bài 35: Ôn tập số tự nhiên và phân số",
                        "Bài 36: Ôn tập các phép tính",
                        "Bài 37: Ôn tập hình học và đo lường",
                        "Bài 38: Ôn tập chung cuối năm"
                    )
                )
            )
        );
        combineYear("toan_4");

        // ==========================================
        // 5. TOÁN LỚP 5 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_5_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Ôn tập và bổ sung về phân số",
                    List.of(
                        "Bài 1: Ôn tập khái niệm và tính chất cơ bản của phân số",
                        "Bài 2: Ôn tập các phép tính với phân số",
                        "Bài 3: Hỗn số và các phép tính với hỗn số",
                        "Bài 4: Luyện tập chung phân số"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Số thập phân",
                    List.of(
                        "Bài 5: Khái niệm số thập phân",
                        "Bài 6: Hàng của số thập phân. Đọc, viết số thập phân",
                        "Bài 7: Số thập phân bằng nhau",
                        "Bài 8: So sánh hai số thập phân"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Các phép tính với số thập phân",
                    List.of(
                        "Bài 9: Phép cộng số thập phân",
                        "Bài 10: Phép trừ số thập phân",
                        "Bài 11: Phép nhân số thập phân",
                        "Bài 12: Phép chia số thập phân",
                        "Bài 13: Luyện tập chung các phép tính số thập phân"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Hình tam giác, hình thang",
                    List.of(
                        "Bài 14: Hình tam giác. Diện tích hình tam giác",
                        "Bài 15: Hình thang. Diện tích hình thang",
                        "Bài 16: Ôn tập học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "toan_5_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 5: Tỉ số và tỉ số phần trăm",
                    List.of("Bài 17: Tỉ số phần trăm", "Bài 18: Giải toán về tỉ số phần trăm", "Bài 19: Luyện tập chung tỉ số phần trăm")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 6: Hình tròn, hình hộp chữ nhật, hình lập phương",
                    List.of(
                        "Bài 20: Hình tròn. Chu vi và diện tích hình tròn",
                        "Bài 21: Hình hộp chữ nhật, hình lập phương",
                        "Bài 22: Diện tích xung quanh và toàn phần",
                        "Bài 23: Thể tích hình hộp chữ nhật, hình lập phương"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 7: Số đo thời gian và chuyển động đều",
                    List.of(
                        "Bài 24: Bảng đơn vị đo thời gian",
                        "Bài 25: Cộng, trừ số đo thời gian",
                        "Bài 26: Vận tốc",
                        "Bài 27: Quãng đường",
                        "Bài 28: Thời gian"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 8: Ôn tập cuối năm",
                    List.of(
                        "Bài 29: Ôn tập số tự nhiên, phân số, số thập phân",
                        "Bài 30: Ôn tập các phép tính",
                        "Bài 31: Ôn tập hình học và đo lường",
                        "Bài 32: Ôn tập giải toán chuyển động đều"
                    )
                )
            )
        );
        combineYear("toan_5");

        // ==========================================
        // 6. TOÁN LỚP 6 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_6_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Tập hợp các số tự nhiên",
                    List.of(
                        "Bài 1: Tập hợp",
                        "Bài 2: Cách ghi số tự nhiên",
                        "Bài 3: Thứ tự trong tập hợp các số tự nhiên",
                        "Bài 4: Phép cộng và phép trừ số tự nhiên",
                        "Bài 5: Phép nhân và phép chia số tự nhiên",
                        "Bài 6: Lũy thừa với số mũ tự nhiên",
                        "Bài 7: Thứ tự thực hiện các phép tính",
                        "Luyện tập chung chương I"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Tính chia hết trong tập hợp các số tự nhiên",
                    List.of(
                        "Bài 8: Quan hệ chia hết và tính chất",
                        "Bài 9: Dấu hiệu chia hết",
                        "Bài 10: Số nguyên tố. Hợp số",
                        "Bài 11: Ước chung. Ước chung lớn nhất",
                        "Bài 12: Bội chung. Bội chung nhỏ nhất",
                        "Bài tập cuối chương II"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Số nguyên",
                    List.of(
                        "Bài 13: Tập hợp các số nguyên",
                        "Bài 14: Phép cộng và phép trừ số nguyên",
                        "Bài 15: Quy tắc dấu ngoặc",
                        "Bài 16: Phép nhân số nguyên",
                        "Bài 17: Phép chia hết. Ước và bội của một số nguyên",
                        "Bài tập cuối chương III"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IV: Một số hình phẳng trong thực tiễn",
                    List.of(
                        "Bài 18: Tam giác đều. Hình vuông. Lục giác đều",
                        "Bài 19: Hình chữ nhật. Hình thoi. Hình bình hành. Hình thang cân",
                        "Bài 20: Chu vi và diện tích của một số tứ giác đã học"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Tính đối xứng của hình phẳng",
                    List.of("Bài 21: Hình có trục đối xứng", "Bài 22: Hình có tâm đối xứng", "Bài tập cuối chương V")
                )
            )
        );
        catalog.put(
            "toan_6_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương VI: Phân số",
                    List.of(
                        "Bài 23: Mở rộng phân số. Phân số bằng nhau",
                        "Bài 24: So sánh phân số. Hỗn số dương",
                        "Bài 25: Phép cộng và phép trừ phân số",
                        "Bài 26: Phép nhân và phép chia phân số",
                        "Bài 27: Hai bài toán về phân số"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VII: Số thập phân",
                    List.of(
                        "Bài 28: Số thập phân",
                        "Bài 29: Tính toán với số thập phân",
                        "Bài 30: Làm tròn và ước lượng",
                        "Bài 31: Một số bài toán về tỉ số và tỉ số phần trăm"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VIII: Những hình hình học cơ bản",
                    List.of(
                        "Bài 32: Điểm và đường thẳng",
                        "Bài 33: Điểm nằm giữa hai điểm. Tia",
                        "Bài 34: Đoạn thẳng. Độ dài đoạn thẳng",
                        "Bài 35: Trung điểm của đoạn thẳng",
                        "Bài 36: Góc"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IX: Dữ liệu và xác suất thực nghiệm",
                    List.of(
                        "Bài 38: Dữ liệu và thu thập dữ liệu",
                        "Bài 39: Bảng thống kê và biểu đồ tranh",
                        "Bài 40: Biểu đồ cột",
                        "Bài 42: Kết quả có thể và sự kiện trong trò chơi, thí nghiệm",
                        "Bài 43: Xác suất thực nghiệm"
                    )
                )
            )
        );
        combineYear("toan_6");

        // ==========================================
        // 7. TOÁN LỚP 7 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_7_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Số hữu tỉ",
                    List.of(
                        "Bài 1: Tập hợp các số hữu tỉ",
                        "Bài 2: Cộng, trừ, nhân, chia số hữu tỉ",
                        "Bài 3: Luỹ thừa với số mũ tự nhiên của một số hữu tỉ",
                        "Bài 4: Thứ tự thực hiện các phép tính. Quy tắc chuyển vế",
                        "Bài tập cuối chương I"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Số thực",
                    List.of(
                        "Bài 5: Làm quen với số thập phân vô hạn tuần hoàn",
                        "Bài 6: Số vô tỉ. Căn bậc hai số học",
                        "Bài 7: Tập hợp các số thực",
                        "Bài tập cuối chương II"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Góc và đường thẳng song song",
                    List.of(
                        "Bài 8: Góc ở vị trí đặc biệt. Tia phân giác của một góc",
                        "Bài 9: Hai đường thẳng song song và dấu hiệu nhận biết",
                        "Bài 10: Tiên đề Euclid. Tính chất của hai đường thẳng song song",
                        "Bài 11: Định lí và chứng minh định lí"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IV: Tam giác bằng nhau",
                    List.of(
                        "Bài 12: Tổng các góc trong một tam giác",
                        "Bài 13: Hai tam giác bằng nhau. Trường hợp bằng nhau thứ nhất c-c-c",
                        "Bài 14: Trường hợp bằng nhau thứ hai và thứ ba của tam giác",
                        "Bài 15: Các trường hợp bằng nhau của tam giác vuông",
                        "Bài 16: Tam giác cân. Đường trung trực của đoạn thẳng"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Thu thập và biểu diễn dữ liệu",
                    List.of(
                        "Bài 17: Thu thập và phân loại dữ liệu",
                        "Bài 18: Biểu đồ hình quạt tròn",
                        "Bài 19: Biểu đồ đoạn thẳng",
                        "Bài tập cuối chương V"
                    )
                )
            )
        );
        catalog.put(
            "toan_7_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương VI: Tỉ lệ thức và đại lượng tỉ lệ",
                    List.of(
                        "Bài 20: Tỉ lệ thức",
                        "Bài 21: Tính chất của dãy tỉ số bằng nhau",
                        "Bài 22: Đại lượng tỉ lệ thuận",
                        "Bài 23: Đại lượng tỉ lệ nghịch"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VII: Biểu thức đại số và đa thức một biến",
                    List.of(
                        "Bài 24: Biểu thức đại số",
                        "Bài 25: Đa thức một biến",
                        "Bài 26: Phép cộng và phép trừ đa thức một biến",
                        "Bài 27: Phép nhân đa thức một biến",
                        "Bài 28: Phép chia đa thức một biến"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VIII: Làm quen với biến cố và xác suất của biến cố",
                    List.of("Bài 29: Làm quen với biến cố", "Bài 30: Làm quen với xác suất của biến cố")
                ),
                new SgkChapterTemplate(
                    "Chương IX: Quan hệ giữa các yếu tố trong một tam giác",
                    List.of(
                        "Bài 31: Quan hệ giữa góc và cạnh đối diện trong một tam giác",
                        "Bài 32: Quan hệ giữa đường vuông góc và đường xiên",
                        "Bài 33: Quan hệ giữa ba cạnh của một tam giác",
                        "Bài 34: Sự đồng quy của ba đường trung tuyến, ba đường phân giác",
                        "Bài 35: Sự đồng quy của ba đường trung trực, ba đường cao"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương X: Một số hình khối trong thực tiễn",
                    List.of(
                        "Bài 36: Hình hộp chữ nhật và hình lập phương",
                        "Bài 37: Hình lăng trụ đứng tam giác và hình lăng trụ đứng tứ giác"
                    )
                )
            )
        );
        combineYear("toan_7");

        // ==========================================
        // 8. TOÁN LỚP 8 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_8_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Đa thức",
                    List.of(
                        "Bài 1: Đơn thức nhiều biến. Đa thức nhiều biến",
                        "Bài 2: Các phép toán cộng, trừ, nhân đa thức nhiều biến",
                        "Bài 3: Phép chia đa thức cho đơn thức",
                        "Bài tập cuối chương I"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Hằng đẳng thức đáng nhớ và ứng dụng",
                    List.of(
                        "Bài 6: Hiệu hai bình phương. Bình phương của một tổng hay một hiệu",
                        "Bài 7: Lập phương của một tổng hay một hiệu",
                        "Bài 8: Tổng và hiệu hai lập phương",
                        "Bài 9: Phân tích đa thức thành nhân tử"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Tứ giác",
                    List.of(
                        "Bài 10: Tứ giác",
                        "Bài 11: Hình thang cân",
                        "Bài 12: Hình bình hành",
                        "Bài 13: Hình chữ nhật",
                        "Bài 14: Hình thoi và hình vuông"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IV: Định lí Thalès",
                    List.of(
                        "Bài 15: Định lí Thalès trong tam giác",
                        "Bài 16: Đường trung bình của tam giác",
                        "Bài 17: Tính chất đường phân giác của tam giác"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Dữ liệu và biểu đồ",
                    List.of(
                        "Bài 18: Thu thập và phân loại dữ liệu",
                        "Bài 19: Biểu diễn dữ liệu bằng bảng, biểu đồ",
                        "Bài 20: Phân tích số liệu thống kê"
                    )
                )
            )
        );
        catalog.put(
            "toan_8_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương VI: Phân thức đại số",
                    List.of(
                        "Bài 21: Phân thức đại số",
                        "Bài 22: Tính chất cơ bản của phân thức đại số",
                        "Bài 23: Phép cộng và phép trừ phân thức đại số",
                        "Bài 24: Phép nhân và phép chia phân thức đại số"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VII: Phương trình bậc nhất và hàm số bậc nhất",
                    List.of(
                        "Bài 25: Phương trình bậc nhất một ẩn",
                        "Bài 26: Giải bài toán bằng cách lập phương trình",
                        "Bài 27: Khái niệm hàm số và đồ thị của hàm số",
                        "Bài 28: Hàm số bậc nhất y = ax + b",
                        "Bài 29: Hệ số góc của đường thẳng"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VIII: Mở đầu về tính xác suất của biến cố",
                    List.of(
                        "Bài 30: Kết quả có thể và kết quả thuận lợi",
                        "Bài 31: Cách tính xác suất của biến cố",
                        "Bài 32: Mối liên hệ giữa xác suất thực nghiệm với xác suất lí thuyết"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IX: Tam giác đồng dạng",
                    List.of(
                        "Bài 33: Hai tam giác đồng dạng",
                        "Bài 34: Ba trường hợp đồng dạng của hai tam giác",
                        "Bài 35: Định lí Pythagore và ứng dụng",
                        "Bài 36: Các trường hợp đồng dạng của hai tam giác vuông"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương X: Một số hình khối trong thực tiễn",
                    List.of("Bài 38: Hình chóp tam giác đều", "Bài 39: Hình chóp tứ giác đều")
                )
            )
        );
        combineYear("toan_8");

        // ==========================================
        // 9. TOÁN LỚP 9 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "toan_9_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Phương trình và hệ hai phương trình bậc nhất hai ẩn",
                    List.of(
                        "Bài 1: Khái niệm phương trình và hệ hai phương trình bậc nhất hai ẩn",
                        "Bài 2: Giải hệ hai phương trình bậc nhất hai ẩn",
                        "Bài 3: Giải bài toán bằng cách lập hệ phương trình",
                        "Bài tập cuối chương I"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Phương trình và bất phương trình bậc nhất một ẩn",
                    List.of(
                        "Bài 4: Phương trình quy về phương trình bậc nhất một ẩn",
                        "Bài 5: Bất đẳng thức và tính chất",
                        "Bài 6: Bất phương trình bậc nhất một ẩn"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Căn bậc hai và căn bậc ba",
                    List.of(
                        "Bài 7: Căn bậc hai và căn thức bậc hai",
                        "Bài 8: Khai căn bậc hai với phép nhân và phép chia",
                        "Bài 9: Biến đổi đơn giản biểu thức chứa căn thức bậc hai",
                        "Bài 10: Căn bậc ba và căn thức bậc ba"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IV: Hệ thức lượng trong tam giác vuông",
                    List.of(
                        "Bài 11: Tỉ số lượng giác của góc nhọn",
                        "Bài 12: Một số hệ thức về cạnh và góc trong tam giác vuông",
                        "Bài 13: Ứng dụng thực tế các tỉ số lượng giác của góc nhọn"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Đường tròn",
                    List.of(
                        "Bài 14: Cung và dây của một đường tròn",
                        "Bài 15: Độ dài của cung tròn. Diện tích hình quạt tròn và hình vành khuyên",
                        "Bài 16: Vị trí tương đối của đường thẳng và đường tròn. Tiếp tuyến của đường tròn"
                    )
                )
            )
        );
        catalog.put(
            "toan_9_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương VI: Hàm số y = ax² (a ≠ 0). Phương trình bậc hai một ẩn",
                    List.of(
                        "Bài 17: Hàm số y = ax² (a ≠ 0)",
                        "Bài 18: Phương trình bậc hai một ẩn",
                        "Bài 19: Định lí Viète và ứng dụng",
                        "Bài 20: Giải bài toán bằng cách lập phương trình bậc hai"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VII: Tần số và tần số tương đối",
                    List.of("Bài 21: Bảng tần số và biểu đồ tần số", "Bài 22: Bảng tần số tương đối và biểu đồ tần số tương đối")
                ),
                new SgkChapterTemplate(
                    "Chương VIII: Xác suất của biến cố trong một số mô hình xác suất",
                    List.of("Bài 23: Phép thử ngẫu nhiên và không gian mẫu", "Bài 24: Xác suất của biến cố")
                ),
                new SgkChapterTemplate(
                    "Chương IX: Đường tròn ngoại tiếp và đường tròn nội tiếp",
                    List.of(
                        "Bài 25: Góc ở tâm. Góc nội tiếp",
                        "Bài 26: Đường tròn ngoại tiếp và đường tròn nội tiếp của một tam giác",
                        "Bài 27: Tứ giác nội tiếp"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương X: Một số hình khối trong thực tiễn",
                    List.of("Bài 28: Hình trụ", "Bài 29: Hình nón", "Bài 30: Hình cầu")
                )
            )
        );
        combineYear("toan_9");

        // ==========================================
        // 10. LỊCH SỬ VÀ ĐỊA LÍ LỚP 4 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "su_4_hk1",
            List.of(
                new SgkChapterTemplate("Mở đầu", List.of("Bài 1: Làm quen với phương tiện học tập môn Lịch sử và Địa lí")),
                new SgkChapterTemplate(
                    "Chủ đề 1: Địa phương em (Tỉnh, thành phố trực thuộc trung ương)",
                    List.of(
                        "Bài 2: Thiên nhiên và con người địa phương em [Địa lí]",
                        "Bài 3: Lịch sử và văn hoá truyền thống địa phương em [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Vùng Trung du và miền núi Bắc Bộ",
                    List.of(
                        "Bài 4: Thiên nhiên vùng Trung du và miền núi Bắc Bộ [Địa lí]",
                        "Bài 5: Dân cư và hoạt động sản xuất ở vùng Trung du và miền núi Bắc Bộ [Địa lí]",
                        "Bài 6: Một số nét văn hoá ở vùng Trung du và miền núi Bắc Bộ [Lịch sử]",
                        "Bài 7: Đền Hùng và lễ giỗ Tổ Hùng Vương [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Vùng Đồng bằng Bắc Bộ",
                    List.of(
                        "Bài 8: Thiên nhiên vùng Đồng bằng Bắc Bộ [Địa lí]",
                        "Bài 9: Dân cư và hoạt động sản xuất ở vùng Đồng bằng Bắc Bộ [Địa lí]",
                        "Bài 10: Một số nét văn hoá ở vùng Đồng bằng Bắc Bộ [Lịch sử]",
                        "Bài 11: Sông Hồng và văn minh sông Hồng [Lịch sử]",
                        "Bài 12: Thăng Long – Hà Nội [Lịch sử]",
                        "Bài 13: Văn Miếu – Quốc Tử Giám [Lịch sử]",
                        "Bài 14: Ôn tập học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "su_4_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 4: Vùng Duyên hải miền Trung",
                    List.of(
                        "Bài 15: Thiên nhiên vùng Duyên hải miền Trung [Địa lí]",
                        "Bài 16: Dân cư và hoạt động sản xuất ở vùng Duyên hải miền Trung [Địa lí]",
                        "Bài 17: Một số nét văn hoá ở vùng Duyên hải miền Trung [Lịch sử]",
                        "Bài 18: Cố đô Huế [Lịch sử]",
                        "Bài 19: Phố cổ Hội An [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Vùng Tây Nguyên",
                    List.of(
                        "Bài 20: Thiên nhiên vùng Tây Nguyên [Địa lí]",
                        "Bài 21: Dân cư và hoạt động sản xuất ở vùng Tây Nguyên [Địa lí]",
                        "Bài 22: Một số nét văn hoá và truyền thống yêu nước, cách mạng của đồng bào Tây Nguyên [Lịch sử]",
                        "Bài 23: Lễ hội Cồng chiêng Tây Nguyên [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 6: Vùng Nam Bộ",
                    List.of(
                        "Bài 24: Thiên nhiên vùng Nam Bộ [Địa lí]",
                        "Bài 25: Dân cư và hoạt động sản xuất ở vùng Nam Bộ [Địa lí]",
                        "Bài 26: Một số nét văn hoá và truyền thống yêu nước, cách mạng của đồng bào Nam Bộ [Lịch sử]",
                        "Bài 27: Thành phố Hồ Chí Minh [Địa lí - Lịch sử]",
                        "Bài 28: Địa đạo Củ Chi [Lịch sử]",
                        "Bài 29: Ôn tập cuối năm"
                    )
                )
            )
        );
        combineYear("su_4");

        // ==========================================
        // 11. LỊCH SỬ VÀ ĐỊA LÍ LỚP 5 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG (CHUẨN ẢNH 1)
        // ==========================================
        catalog.put(
            "su_5_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Đất nước và con người Việt Nam (Mạch Địa lí)",
                    List.of(
                        "Bài 1: Vị trí địa lí, lãnh thổ, đơn vị hành chính, Quốc kì, Quốc huy, Quốc ca [Địa lí]",
                        "Bài 2: Thiên nhiên Việt Nam [Địa lí]",
                        "Bài 3: Biển, đảo Việt Nam [Địa lí]",
                        "Bài 4: Dân cư và dân tộc ở Việt Nam [Địa lí]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Những quốc gia đầu tiên trên lãnh thổ Việt Nam (Mạch Lịch sử)",
                    List.of(
                        "Bài 5: Nhà nước Văn Lang, Nhà nước Âu Lạc [Lịch sử]",
                        "Bài 6: Vương quốc Phù Nam [Lịch sử]",
                        "Bài 7: Vương quốc Chăm-pa [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Xây dựng và bảo vệ đất nước Việt Nam (Mạch Lịch sử)",
                    List.of(
                        "Bài 8: Đấu tranh giành độc lập thời kì Bắc thuộc [Lịch sử]",
                        "Bài 9: Triều Lý và việc định đô ở Thăng Long [Lịch sử]",
                        "Bài 10: Triều Trần xây dựng đất nước và kháng chiến chống quân Mông – Nguyên xâm lược [Lịch sử]",
                        "Bài 11: Ôn tập học kì 1"
                    )
                )
            )
        );
        catalog.put(
            "su_5_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 3: Xây dựng và bảo vệ đất nước Việt Nam (tiếp theo) (Mạch Lịch sử)",
                    List.of(
                        "Bài 12: Khởi nghĩa Lam Sơn và Triều Hậu Lê [Lịch sử]",
                        "Bài 13: Triều Nguyễn [Lịch sử]",
                        "Bài 14: Cách mạng tháng Tám năm 1945 [Lịch sử]",
                        "Bài 15: Chiến dịch Điện Biên Phủ năm 1954 [Lịch sử]",
                        "Bài 16: Chiến dịch Hồ Chí Minh năm 1975 [Lịch sử]",
                        "Bài 17: Đất nước Đổi mới [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Các nước láng giềng (Tích hợp Địa lí - Lịch sử)",
                    List.of(
                        "Bài 18: Nước Cộng hoà Nhân dân Trung Hoa [Địa lí - Lịch sử]",
                        "Bài 19: Nước Cộng hoà Dân chủ Nhân dân Lào [Địa lí - Lịch sử]",
                        "Bài 20: Vương quốc Cam-pu-chia [Địa lí - Lịch sử]",
                        "Bài 21: Hiệp hội các quốc gia Đông Nam Á [Địa lí - Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Tìm hiểu thế giới (Tích hợp Địa lí - Lịch sử)",
                    List.of(
                        "Bài 22: Các châu lục và đại dương trên thế giới [Địa lí]",
                        "Bài 23: Dân số và các chủng tộc chính trên thế giới [Địa lí]",
                        "Bài 24: Văn minh Ai Cập [Lịch sử]",
                        "Bài 25: Văn minh Hy Lạp [Lịch sử]"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 6: Chung tay xây dựng thế giới",
                    List.of(
                        "Bài 26: Xây dựng thế giới xanh – sạch – đẹp [Địa lí]",
                        "Bài 27: Xây dựng thế giới hoà bình [Lịch sử]",
                        "Bài 28: Ôn tập cuối năm"
                    )
                )
            )
        );
        combineYear("su_5");

        // ==========================================
        // 12. LỊCH SỬ LỚP 6 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "su_6_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Tại sao cần học Lịch sử?",
                    List.of("Bài 1: Lịch sử là gì?", "Bài 2: Thời gian trong lịch sử")
                ),
                new SgkChapterTemplate(
                    "Chương II: Xã hội nguyên thủy",
                    List.of(
                        "Bài 3: Nguồn gốc loài người",
                        "Bài 4: Xã hội nguyên thủy",
                        "Bài 5: Sự chuyển biến từ xã hội nguyên thủy sang xã hội có giai cấp"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Xã hội cổ đại",
                    List.of(
                        "Bài 6: Ai Cập và Lưỡng Hà cổ đại",
                        "Bài 7: Ấn Độ cổ đại",
                        "Bài 8: Trung Quốc từ thời cổ đại đến thế kỉ VII",
                        "Bài 9: Hy Lạp và La Mã cổ đại"
                    )
                )
            )
        );
        catalog.put(
            "su_6_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương IV: Đông Nam Á từ những thế kỉ đầu Công nguyên đến thế kỉ X",
                    List.of(
                        "Bài 10: Sự hình thành các quốc gia cổ đại ở Đông Nam Á",
                        "Bài 11: Các quốc gia phong kiến Đông Nam Á từ thế kỉ VII đến thế kỉ X"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Nước ta thời kì Bắc thuộc và cuộc đấu tranh giành độc lập",
                    List.of(
                        "Bài 12: Chính sách cai trị của các triều đại phong kiến phương Bắc",
                        "Bài 13: Các cuộc khởi nghĩa tiêu biểu từ thế kỉ I đến đầu thế kỉ X",
                        "Bài 14: Bước ngoặt lịch sử đầu thế kỉ X"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VI: Vương quốc Phù Nam và Chăm Pa",
                    List.of("Bài 15: Vương quốc Chăm Pa", "Bài 16: Vương quốc Phù Nam")
                )
            )
        );
        combineYear("su_6");

        // ==========================================
        // 13. LỊCH SỬ LỚP 7 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "su_7_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Tây Âu từ thế kỉ V đến nửa đầu thế kỉ XVI",
                    List.of(
                        "Bài 1: Quá trình hình thành xã hội phong kiến ở Tây Âu",
                        "Bài 2: Các cuộc phát kiến địa lí",
                        "Bài 3: Phong trào Văn hóa Phục hưng và Cải cách tôn giáo"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Trung Quốc và Ấn Độ thời kì phong kiến",
                    List.of("Bài 4: Trung Quốc từ thế kỉ VII đến giữa thế kỉ XIX", "Bài 5: Ấn Độ từ thế kỉ IV đến giữa thế kỉ XIX")
                ),
                new SgkChapterTemplate(
                    "Chương III: Đông Nam Á từ nửa sau thế kỉ X đến nửa đầu thế kỉ XVI",
                    List.of(
                        "Bài 6: Khái quát lịch sử Đông Nam Á từ nửa sau thế kỉ X đến nửa đầu thế kỉ XVI",
                        "Bài 7: Vương quốc Lào và Cam-pu-chia thời kì phong kiến"
                    )
                )
            )
        );
        catalog.put(
            "su_7_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương IV: Đất nước dưới thời Ngô - Đinh - Tiền Lê (939 - 1009)",
                    List.of("Bài 8: Đất nước thời Ngô - Đinh - Tiền Lê")
                ),
                new SgkChapterTemplate(
                    "Chương V: Đại Việt thời Lý (1009 - 1225)",
                    List.of(
                        "Bài 9: Sự thành lập nhà Lý và bảo vệ đất nước",
                        "Bài 10: Cuộc kháng chiến chống quân xâm lược Tống (1075 - 1077)"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VI: Đại Việt thời Trần (1226 - 1400)",
                    List.of(
                        "Bài 11: Nhà Trần thành lập và xây dựng đất nước",
                        "Bài 12: Cuộc kháng chiến chống quân xâm lược Mông - Nguyên",
                        "Bài 13: Tình hình kinh tế, xã hội và sự sụp đổ của nhà Trần"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VII: Đại Việt thời Hồ và khởi nghĩa Lam Sơn (1400 - 1427)",
                    List.of(
                        "Bài 14: Vương triều Hồ và cuộc kháng chiến chống quân Minh",
                        "Bài 15: Khởi nghĩa Lam Sơn",
                        "Bài 16: Đại Việt thời Lê sơ (1428 - 1527)"
                    )
                )
            )
        );
        combineYear("su_7");

        // ==========================================
        // 14. LỊCH SỬ LỚP 8 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "su_8_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Châu Âu và Bắc Mỹ từ nửa sau thế kỉ XVI đến thế kỉ XVIII",
                    List.of(
                        "Bài 1: Cách mạng tư sản Anh và Chiến tranh giành độc lập của 13 thuộc địa Anh ở Bắc Mỹ",
                        "Bài 2: Cách mạng tư sản Pháp cuối thế kỉ XVIII",
                        "Bài 3: Cách mạng công nghiệp nửa sau thế kỉ XVIII - giữa thế kỉ XIX"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Đông Nam Á từ nửa sau thế kỉ XVI đến đầu thế kỉ XX",
                    List.of(
                        "Bài 4: Sự xâm lược của chủ nghĩa tư bản phương Tây vào Đông Nam Á",
                        "Bài 5: Phong trào đấu tranh giải phóng dân tộc ở Đông Nam Á"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Việt Nam từ đầu thế kỉ XVI đến thế kỉ XVIII",
                    List.of(
                        "Bài 6: Xung đột Nam - Bắc triều và Trịnh - Nguyễn",
                        "Bài 7: Phong trào nông dân Tây Sơn",
                        "Bài 8: Tình hình kinh tế, văn hóa thế kỉ XVI - XVIII"
                    )
                )
            )
        );
        catalog.put(
            "su_8_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương IV: Châu Âu và nước Mỹ từ cuối thế kỉ XIX đến đầu thế kỉ XX",
                    List.of(
                        "Bài 9: Các nước đế quốc cuối thế kỉ XIX - đầu thế kỉ XX",
                        "Bài 10: Chiến tranh thế giới thứ nhất (1914 - 1918)"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Châu Á từ nửa sau thế kỉ XIX đến đầu thế kỉ XX",
                    List.of("Bài 11: Phong trào dân tộc ở Ấn Độ, Trung Quốc và Nhật Bản")
                ),
                new SgkChapterTemplate(
                    "Chương VI: Việt Nam từ đầu thế kỉ XIX đến đầu thế kỉ XX",
                    List.of(
                        "Bài 12: Sự thành lập và phát triển của nhà Nguyễn",
                        "Bài 13: Thực dân Pháp xâm lược và cuộc kháng chiến của nhân dân ta (1858 - 1884)",
                        "Bài 14: Phong trào Cần vương và phong trào nông dân Yên Thế"
                    )
                )
            )
        );
        combineYear("su_8");

        // ==========================================
        // 15. LỊCH SỬ LỚP 9 - KẾT NỐI TRI THỨC VỚI CUỘC SỐNG
        // ==========================================
        catalog.put(
            "su_9_hk1",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Thế giới từ năm 1918 đến năm 1945",
                    List.of(
                        "Bài 1: Nước Nga và Liên Xô từ năm 1918 đến năm 1945",
                        "Bài 2: Châu Âu và nước Mỹ giữa hai cuộc chiến tranh thế giới",
                        "Bài 3: Chiến tranh thế giới thứ hai (1939 - 1945)"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương II: Việt Nam từ năm 1918 đến năm 1930",
                    List.of(
                        "Bài 4: Phong trào dân tộc dân chủ ở Việt Nam từ năm 1918 đến năm 1930",
                        "Bài 5: Hoạt động của Nguyễn Ái Quốc và sự thành lập Đảng Cộng sản Việt Nam"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Việt Nam từ năm 1930 đến năm 1945",
                    List.of(
                        "Bài 6: Phong trào cách mạng 1930 - 1935",
                        "Bài 7: Phong trào dân chủ 1936 - 1939 và phong trào giải phóng dân tộc 1939 - 1945",
                        "Bài 8: Cách mạng tháng Tám năm 1945 và sự ra đời của nước Việt Nam Dân chủ Cộng hòa"
                    )
                )
            )
        );
        catalog.put(
            "su_9_hk2",
            List.of(
                new SgkChapterTemplate(
                    "Chương IV: Chiến tranh thế giới thứ hai đến nay",
                    List.of(
                        "Bài 9: Chiến tranh lạnh và trật tự thế giới hai cực I-an-ta",
                        "Bài 10: Liên Xô và các nước Đông Âu sau năm 1945",
                        "Bài 11: Phong trào giải phóng dân tộc ở Á, Phi, Mỹ La-tinh"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Việt Nam từ năm 1945 đến năm 1954",
                    List.of(
                        "Bài 12: Cuộc kháng chiến toàn quốc chống thực dân Pháp bùng nổ",
                        "Bài 13: Bước phát triển mới của cuộc kháng chiến toàn quốc chống Pháp (1951 - 1953)",
                        "Bài 14: Chiến dịch Điện Biên Phủ và Hiệp định Giơ-ne-vơ năm 1954"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương VI: Việt Nam từ năm 1954 đến năm 1975",
                    List.of(
                        "Bài 15: Xây dựng chủ nghĩa xã hội ở miền Bắc và đấu tranh chống đế quốc Mỹ ở miền Nam",
                        "Bài 16: Đại thắng mùa Xuân năm 1975 giải phóng hoàn toàn miền Nam thống nhất đất nước"
                    )
                )
            )
        );
        combineYear("su_9");

        // Giữ thêm Toán 10 và Sử 10, 11
        catalog.put(
            "toan_10",
            List.of(
                new SgkChapterTemplate(
                    "Chương I: Mệnh đề và tập hợp",
                    List.of("Bài 1: Mệnh đề", "Bài 2: Tập hợp và các phép toán trên tập hợp", "Bài tập cuối chương I")
                ),
                new SgkChapterTemplate(
                    "Chương II: Bất phương trình và hệ bất phương trình bậc nhất hai ẩn",
                    List.of(
                        "Bài 3: Bất phương trình bậc nhất hai ẩn",
                        "Bài 4: Hệ bất phương trình bậc nhất hai ẩn",
                        "Bài tập cuối chương II"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương III: Hệ thức lượng trong tam giác",
                    List.of(
                        "Bài 5: Giá trị lượng giác của một góc từ 0° đến 180°",
                        "Bài 6: Hệ thức lượng trong tam giác",
                        "Bài tập cuối chương III"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương IV: Vectơ",
                    List.of(
                        "Bài 7: Các khái niệm mở đầu",
                        "Bài 8: Tổng và hiệu của hai vectơ",
                        "Bài 9: Tích của một vectơ với một số",
                        "Bài 10: Tích vô hướng của hai vectơ",
                        "Bài tập cuối chương IV"
                    )
                ),
                new SgkChapterTemplate(
                    "Chương V: Các số đặc trưng đo xu thế trung tâm",
                    List.of(
                        "Bài 11: Số gần đúng và sai số",
                        "Bài 12: Các số đặc trưng đo xu thế trung tâm",
                        "Bài 13: Các số đặc trưng đo độ phân tán",
                        "Bài tập cuối chương V"
                    )
                )
            )
        );

        catalog.put(
            "su_10",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Lịch sử và Sử học",
                    List.of(
                        "Bài 1: Hiện thực lịch sử và nhận thức lịch sử",
                        "Bài 2: Tri thức lịch sử và cuộc sống",
                        "Bài 3: Sử học với các lĩnh vực khoa học khác",
                        "Bài 4: Sử học với một số lĩnh vực, ngành hiện đại"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Một số nền văn minh thế giới thời kì cổ - trung đại",
                    List.of("Bài 5: Khái niệm văn minh", "Bài 6: Một số nền văn minh phương Đông", "Bài 7: Một số nền văn minh phương Tây")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Các cuộc cách mạng công nghiệp trong lịch sử thế giới",
                    List.of("Bài 8: Cách mạng công nghiệp thời kì cận đại", "Bài 9: Cách mạng công nghiệp thời kì hiện đại")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Văn minh Đông Nam Á thời kì cổ - trung đại",
                    List.of("Bài 10: Hành trình phát triển và thành tựu của văn minh Đông Nam Á thời kì cổ - trung đại")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 5: Một số nền văn minh trên đất nước Việt Nam",
                    List.of("Bài 11: Một số nền văn minh cổ trên đất nước Việt Nam", "Bài 12: Văn minh Đại Việt")
                )
            )
        );

        catalog.put(
            "su_11",
            List.of(
                new SgkChapterTemplate(
                    "Chủ đề 1: Cách mạng tư sản và sự phát triển của chủ nghĩa tư bản",
                    List.of("Bài 1: Một số vấn đề chung về cách mạng tư sản", "Bài 2: Sự xác lập và phát triển của chủ nghĩa tư bản")
                ),
                new SgkChapterTemplate(
                    "Chủ đề 2: Chủ nghĩa xã hội từ năm 1917 đến nay",
                    List.of(
                        "Bài 3: Sự hình thành Liên bang Cộng hòa xã hội chủ nghĩa Xô viết",
                        "Bài 4: Sự phát triển của chủ nghĩa xã hội từ sau Chiến tranh thế giới thứ hai đến nay"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 3: Quá trình giành độc lập dân tộc của các quốc gia Đông Nam Á",
                    List.of(
                        "Bài 5: Quá trình xâm lược và cai trị của chủ nghĩa thực dân ở Đông Nam Á",
                        "Bài 6: Hành trình đi đến độc lập dân tộc ở Đông Nam Á"
                    )
                ),
                new SgkChapterTemplate(
                    "Chủ đề 4: Chiến tranh bảo vệ Tổ quốc và chiến tranh giải phóng dân tộc",
                    List.of(
                        "Bài 7: Chiến tranh bảo vệ Tổ quốc trong lịch sử Việt Nam",
                        "Bài 8: Một số cuộc khởi nghĩa và chiến tranh giải phóng trong lịch sử Việt Nam"
                    )
                )
            )
        );
    }

    private void combineYear(String key) {
        String hk1 = key + "_hk1";
        String hk2 = key + "_hk2";
        if (catalog.containsKey(hk1) && catalog.containsKey(hk2)) {
            List<SgkChapterTemplate> full = new ArrayList<>(catalog.get(hk1));
            full.addAll(catalog.get(hk2));
            catalog.put(key, full);
        }
    }

    private String unaccent(String src) {
        String nfd = Normalizer.normalize(src, Normalizer.Form.NFD);
        return Pattern.compile("\\p{InCombiningDiacriticalMarks}+").matcher(nfd).replaceAll("").replace('đ', 'd').replace('Đ', 'D');
    }
}
