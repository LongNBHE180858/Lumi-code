from docx import Document
from docx.shared import Cm, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_CELL_VERTICAL_ALIGNMENT
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

OUT = r"Tài liệu\LUMI_Khao_sat_nguoi_dung_Chapter_6.docx"

doc = Document()
sec = doc.sections[0]
sec.top_margin = Cm(2)
sec.bottom_margin = Cm(2)
sec.left_margin = Cm(2.2)
sec.right_margin = Cm(2.2)

normal = doc.styles["Normal"]
normal.font.name = "Times New Roman"
normal.font.size = Pt(11)
normal.paragraph_format.space_after = Pt(5)
normal.paragraph_format.line_spacing = 1.08
for name, size in (("Title", 16), ("Heading 1", 12)):
    st = doc.styles[name]
    st.font.name = "Times New Roman"
    st.font.size = Pt(size)
    st.font.bold = True
    st.font.color.rgb = RGBColor(20, 45, 75)
    st.paragraph_format.space_before = Pt(9)
    st.paragraph_format.space_after = Pt(5)

def p(text="", bold_lead=None):
    para = doc.add_paragraph()
    if bold_lead and text.startswith(bold_lead):
        para.add_run(bold_lead).bold = True
        para.add_run(text[len(bold_lead):])
    else:
        para.add_run(text)
    return para

def shade(cell, fill):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), fill)
    tcPr.append(shd)

def table(headers, rows, widths=None):
    t = doc.add_table(rows=1, cols=len(headers))
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    t.style = "Table Grid"
    for j, h in enumerate(headers):
        c = t.rows[0].cells[j]
        c.text = h
        shade(c, "DCE6F1")
        for run in c.paragraphs[0].runs:
            run.bold = True
    for row in rows:
        cells = t.add_row().cells
        for j, value in enumerate(row):
            cells[j].text = value
            cells[j].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
    if widths:
        for row in t.rows:
            for j, w in enumerate(widths):
                row.cells[j].width = Cm(w)
    for row in t.rows:
        for c in row.cells:
            for para in c.paragraphs:
                para.paragraph_format.space_after = Pt(1)
                for run in para.runs:
                    run.font.name = "Times New Roman"
                    run.font.size = Pt(10)
    return t

title = doc.add_paragraph(style="Title")
title.alignment = WD_ALIGN_PARAGRAPH.CENTER
title.add_run("KHẢO SÁT TRẢI NGHIỆM LUMI")
p("Mục đích: đo thay đổi trong bốn khó khăn nêu ở Chapter 1 và ghi nhận mức sử dụng, phản hồi để hoàn thiện Chapter 6 của Report 7. Thời gian trả lời: khoảng 3–4 phút.")
p("Khảo sát ẩn danh, không thu tên, email hoặc kết quả học tập cá nhân. Với học sinh dưới 16 tuổi, chỉ tham gia khi phụ huynh/người giám hộ đồng ý. Người tham gia có thể bỏ qua câu hỏi mở hoặc dừng bất cứ lúc nào.")

doc.add_heading("A. Thông tin chung", level=1)
p("1. Đợt khảo sát:  ☐ Trước khi sử dụng LUMI    ☐ Sau ít nhất 1 tuần sử dụng LUMI")
p("2. Mã tự tạo để ghép hai lần trả lời (không dùng tên thật, ví dụ 4 ký tự + 2 số): __________")
p("3. Vai trò:  ☐ Học sinh    ☐ Phụ huynh    ☐ Giảng viên")
p("4. [Chỉ đợt sau] Trong tuần qua bạn đã dùng LUMI bao nhiêu lần?  ☐ 0    ☐ 1    ☐ 2–3    ☐ Từ 4 lần trở lên")
p("Nếu chọn 0 lần ở đợt sau, chỉ trả lời câu 9 và 10; không đưa vào nhóm so sánh hiệu quả sử dụng.")

doc.add_heading("B. Khó khăn khi thực hiện công việc của bạn", level=1)
p("5. Chỉ trả lời các dòng đúng vai trò. Trong 7 ngày gần đây, việc sau khó đến mức nào đối với bạn? Chọn một mức cho mỗi dòng: 1 = rất dễ; 2 = dễ; 3 = bình thường; 4 = khó; 5 = rất khó. Dùng cùng câu hỏi và thang điểm ở cả hai đợt.")
table(["Vai trò", "Công việc / khó khăn", "Mức 1–5"], [
    ("Học sinh", "Tự giải bài khó và nhận ra nguyên nhân làm sai", "1  2  3  4  5"),
    ("Học sinh", "Hiểu bài học khi tài liệu có nhiều chữ", "1  2  3  4  5"),
    ("Phụ huynh", "Theo dõi tiến độ học của con", "1  2  3  4  5"),
    ("Phụ huynh", "Nhận ra phần kiến thức con còn yếu", "1  2  3  4  5"),
    ("Giảng viên", "Theo dõi quá trình học sinh làm bài kiểm tra trực tuyến", "1  2  3  4  5"),
], [2.5, 10.0, 2.5])

doc.add_heading("C. Chỉ hỏi ở đợt sau", level=1)
p("6. Bạn đã dùng chức năng nào? Chọn tất cả mục phù hợp:  ☐ Học bài/PDF & AI giải thích  ☐ Luyện tập/kiểm tra  ☐ Theo dõi tiến độ của con  ☐ Tạo hoặc theo dõi bài kiểm tra  ☐ Khác: __________")
p("7. Nhìn chung, LUMI hữu ích cho công việc học tập/theo dõi/giảng dạy của bạn ở mức nào?  1 = hoàn toàn không hữu ích; 5 = rất hữu ích.    1  2  3  4  5")
p("8. Bạn có muốn tiếp tục dùng LUMI không?  ☐ Có    ☐ Chưa chắc    ☐ Không")
p("9. Bạn gặp lỗi hoặc điểm bất tiện nào đáng chú ý?  ☐ Không    ☐ Có, mô tả ngắn: ______________________________")
p("10. Một điều bạn muốn cải thiện nhất: ______________________________________________________________")

doc.add_heading("Gợi ý tổng hợp cho Chapter 6 (không đưa vào biểu mẫu)", level=1)
p("Tổ chức hai đợt với cùng nhóm người và cùng mã tự tạo; đợt sau thực hiện sau tối thiểu một tuần trải nghiệm. Báo riêng số người được mời, số trả lời mỗi đợt, số cặp hợp lệ theo vai trò và số người thực sự đã dùng LUMI.")
p("Với từng khó khăn ở câu 5, báo số cặp (n), điểm trung bình trước/sau, mức thay đổi = điểm trước − điểm sau, và tỷ lệ người có điểm giảm ít nhất 1. Điểm giảm cho thấy người tham gia tự báo cáo rằng công việc bớt khó hơn; không đồng nghĩa với tăng điểm học tập hay chứng minh quan hệ nhân quả.")
p("Báo tỷ lệ đã dùng từ 2 lần trở lên, điểm hữu ích trung bình ở câu 7, tỷ lệ chọn ‘Có’ ở câu 8, cùng 2–3 nhóm phản hồi ở câu 9–10. Không tính người chưa sử dụng vào chỉ số thay đổi. Nếu số cặp nhỏ hoặc thiếu nhóm vai trò, nêu rõ giới hạn và chỉ kết luận trong mẫu khảo sát.")

doc.add_heading("Phụ lục: kịch bản số liệu mục tiêu cho 50 người", level=1)
p("Các số dưới đây chỉ là ví dụ để chuẩn bị biểu mẫu và cách trình bày; chưa phải kết quả khảo sát. Không chép các tỷ lệ này vào Chapter 6 như dữ liệu đã đo. Mục tiêu là 50 người có đủ hai lượt trả lời (100 phiếu), gồm 25 học sinh, 15 phụ huynh và 10 giảng viên. Có thể mời khoảng 60 người để dự phòng người bỏ dở, nhưng mẫu phân tích chỉ tính các cặp hợp lệ.")
table(["Câu", "Số liệu minh họa / tỷ lệ mục tiêu"], [
    ("1. Đợt", "50 phiếu trước (50% của 100 phiếu); 50 phiếu sau (50%)."),
    ("2. Mã ghép", "50/50 người có mã khớp ở hai đợt (100% số người đưa vào phân tích)."),
    ("3. Vai trò", "25 học sinh (50%); 15 phụ huynh (30%); 10 giảng viên (20%)."),
    ("4. Số lần dùng", "0 lần: 0 (0%); 1 lần: 5 (10%); 2–3 lần: 25 (50%); ≥4 lần: 20 (40%). Có 45/50 (90%) dùng ít nhất 2 lần."),
    ("6. Chức năng", "PDF/AI: 20/50 (40%); luyện tập/kiểm tra: 22/50 (44%); theo dõi con: 13/50 (26%); tạo/theo dõi kiểm tra: 9/50 (18%); khác: 3/50 (6%). Chọn nhiều đáp án nên tổng có thể >100%."),
    ("7. Hữu ích", "Mức 1: 0%; mức 2: 4% (2); mức 3: 10% (5); mức 4: 48% (24); mức 5: 38% (19). Trung bình 4,20/5; mức 4–5: 86%."),
    ("8. Tiếp tục dùng", "Có: 39/50 (78%); chưa chắc: 8/50 (16%); không: 3/50 (6%)."),
    ("9. Lỗi/bất tiện", "Có: 12/50 (24%); không: 38/50 (76%). Chỉ tổng hợp nhóm lỗi sau khi đọc nội dung trả lời."),
    ("10. Muốn cải thiện", "Có trả lời: 40/50 (80%); bỏ trống: 10/50 (20%). Trong 40 câu trả lời: giao diện 14 (35%), nội dung 12 (30%), tốc độ 8 (20%), khác 6 (15%)."),
], [3.2, 11.8])
p("Câu 5 được báo riêng theo từng vai trò và từng khó khăn; ‘khó’ là chọn mức 4 hoặc 5. Mẫu trước/sau và số người cải thiện ít nhất 1 điểm phải được tính từ chính các cặp trả lời thực tế.")
table(["Câu 5: khó khăn", "Trước: mức 4–5", "Sau: mức 4–5", "Giảm ≥1 điểm"], [
    ("Học sinh: giải bài khó/sai (n=25)", "20/25 (80%)", "8/25 (32%)", "18/25 (72%)"),
    ("Học sinh: tài liệu nhiều chữ (n=25)", "15/25 (60%)", "6/25 (24%)", "15/25 (60%)"),
    ("Phụ huynh: theo dõi tiến độ (n=15)", "10/15 (66,7%)", "4/15 (26,7%)", "10/15 (66,7%)"),
    ("Phụ huynh: nhận ra lỗ hổng (n=15)", "9/15 (60%)", "4/15 (26,7%)", "9/15 (60%)"),
    ("Giảng viên: theo dõi kiểm tra (n=10)", "8/10 (80%)", "3/10 (30%)", "7/10 (70%)"),
], [6.5, 2.9, 2.9, 2.7])
p("Ngay cả khi tỷ lệ thực tế đạt mức minh họa, chỉ nên kết luận rằng người tham gia tự báo cáo công việc bớt khó và có ý định tiếp tục dùng LUMI. Mẫu thuận tiện khoảng 50 người và câu hỏi tự báo cáo không chứng minh cải thiện điểm số hoặc hiệu quả nhân quả.")

footer = sec.footer.paragraphs[0]
footer.alignment = WD_ALIGN_PARAGRAPH.CENTER
footer.add_run("LUMI | Mẫu khảo sát đánh giá sau sử dụng")

doc.save(OUT)
print(OUT)
