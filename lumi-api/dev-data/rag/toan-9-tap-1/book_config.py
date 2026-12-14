"""Cấu hình riêng của SGK Toán 9, tập một cho dev-data/rag/prepare_book.py.

Mốc dòng trong UNITS và LABEL_RECOVERY trỏ vào full_book.md; RAW_SHA256 chặn việc áp chúng vào bản OCR khác.
"""

PROFILE = 'math'
SUBJECT = 'Toán'
GRADE = 9
BOOK_NAME = 'SGK Toán 9, tập một — Kết nối tri thức với cuộc sống'
TITLE_PREFIX = 'Toán 9, tập một — '
PDF_FILENAME = 'SGK Toán 9, tập một-mau (1).pdf'
RAW_SHA256 = '12e3786d30810b07fb24a14b4619f3f67a55ac44e6494a2fac37b1caa042bc39'
PDF_PAGES = (1, 123)
PRINTED_PAGE_OFFSET = 2          # trang in = trang PDF - 2
CONTENT_PAGES = (7, 121)         # phạm vi phải được phủ hết bởi chunk
NON_CONTENT_PAGES = {120}        # bảng tra cứu theo số trang
EXCLUDED_LINE_PATTERNS = []      # dòng đầu/chân trang lặp lại cần bỏ (regex khớp cả dòng)
EXCLUDED_CONTENT = 'Trang PDF 1–6 (bìa/lời nói đầu/mục lục), 120 (tra cứu từ ngữ theo số trang), 122–123 (xuất bản/bìa sau), chân trang và mốc phân trang Marker.'
SOURCE_NOTE = 'Học liệu trích sách thật, đã hiệu đính các lỗi được ghi trong corrections.json. Chưa được phê duyệt; chưa đối chiếu toàn bộ từng dòng của 123 trang. demoOnly=true giữ trạng thái thử nghiệm của mẫu.'
CHUNKING_NOTE = 'Chia theo bài, mục kiến thức, ví dụ và lời giải, luyện tập, vận dụng, câu bài tập. Không cắt theo trang/kí tự; ghép phần tiếp nối qua trang. Giữ Markdown, LaTeX, ảnh. chunkIndex duy nhất trong toàn sách, lessonChunkIndex đếm lại trong từng file. Ảnh là liên kết tương đối với thư mục chunks; ảnh chưa được embedding hay mô tả bổ sung.'

# Câu bài tập đánh số theo chương: 1.1 ... 5.x
EXERCISE_PATTERN = r'^(?:BÀI TẬP\s*)?(?:\$\$)?([1-5]\.\d+)\.'
# Mục con có tiêu đề không đánh số mà Marker xuất lúc thường lúc đậm.
CONCEPT_SUBTOPIC_PATTERN = (r'^(?:Khái niệm |Nghiệm của bất phương trình$|Tính chất của căn bậc hai$|'
                            r'Tính căn bậc (?:hai|ba) của một số bằng|'
                            r'Giá trị lượng giác |Tỉ số lượng giác của hai góc phụ nhau$|'
                            r'Cách giải phương trình chứa|Diện tích hình quạt|'
                            r'Giải tam giác vuông là gì\?)')
# (bài, tiêu đề luyện tập) không gộp vào ví dụ đứng trước, theo ranh giới của mẫu đã duyệt.
NO_EXAMPLE_PRACTICE_MERGE = [(1, 'Luyện tập 2')]

# Ngữ cảnh đứng đầu embeddingText: "Toán 9, tập một > Chương ... > Bài 10. ... > mục > tiêu đề chunk".
EMBEDDING_LABEL = 'Toán 9, tập một'
# Định nghĩa/định lí/tính chất tách khỏi hoạt động HĐ dẫn dắt đứng trước, để vector bám vào khái niệm.
DEFINITION_PATTERN = r'^(?:Tổng quát, ta (?:có )?định nghĩa|Tính chất:|Định lí(?:\s+\d+)?(?:\s*\(.*\))?$|Định nghĩa$)'
# Bảng giải thích thuật ngữ: mỗi thuật ngữ một chunk thay vì một chunk 2.400 kí tự.
GLOSSARY_UNITS = ['bang-giai-thich-thuat-ngu']
# Câu bài tập dưới 200 kí tự gộp với câu liền trước, tối đa 800 kí tự mỗi nhóm.
SHORT_EXERCISE_CHARS = 200
EXERCISE_GROUP_CHARS = 800
# Sách Toán không cắt theo độ dài: ví dụ dài vẫn đi cùng lời giải.
MAX_CHUNK_CHARS = None

# Phrase-specific corrections, không phải bộ sửa chính tả tổng quát.
# Không bao giờ được đổi toán tử, số, hoặc phát biểu sai có chủ ý.
SPELLING = {'HƯỚNG DẦN': 'HƯỚNG DẪN',
 'LỜI NÓI BẢU': 'LỜI NÓI ĐẦU',
 'VỔI CUỘC SỐNG': 'VỚI CUỘC SỐNG',
 'HAI ẤN': 'HAI ẨN',
 'MỘT ẤN': 'MỘT ẨN',
 'hai ấn': 'hai ẩn',
 'một ấn': 'một ẩn',
 'CHỨA ẤN': 'CHỨA ẨN',
 'BẮT PHƯƠNG TRÌNH': 'BẤT PHƯƠNG TRÌNH',
 'CÂM TAY': 'CẦM TAY',
 'BằNG CÁCH': 'BẰNG CÁCH',
 'CUỔI CHƯƠNG': 'CUỐI CHƯƠNG',
 'CUỔI CHƯỜNG': 'CUỐI CHƯƠNG',
 'CUỐI CHƯỚNG': 'CUỐI CHƯƠNG',
 'BIỂN ĐỔI ĐƠN GIẢN': 'BIẾN ĐỔI ĐƠN GIẢN',
 'VỐI PHÉP NHÂN': 'VỚI PHÉP NHÂN',
 'TRỤC CĂN THỨC Ở MẦU': 'TRỤC CĂN THỨC Ở MẪU',
 'MỘT SỔ HỆ THỨC': 'MỘT SỐ HỆ THỨC',
 'CẠNH HUYÊN': 'CẠNH HUYỀN',
 'MỞ ĐẢU VỀ': 'MỞ ĐẦU VỀ',
 'Dường tròn': 'Đường tròn',
 'ĐƯỜNG THẮNG': 'ĐƯỜNG THẲNG',
 'TƯƠNG ĐỔI': 'TƯƠNG ĐỐI',
 'HìNH QUAT TRÒN': 'HÌNH QUẠT TRÒN',
 'hình quat tròn': 'hình quạt tròn',
 'Hình quat tròn': 'Hình quạt tròn',
 'hình quát tròn': 'hình quạt tròn',
 'Hình quát tròn': 'Hình quạt tròn',
 'TÍNH CHIỄU CAO': 'TÍNH CHIỀU CAO',
 'TRA CỨU TỬ NGỮ': 'TRA CỨU TỪ NGỮ',
 'bất đảng thức': 'bất đẳng thức',
 'Bất đảng thức': 'Bất đẳng thức',
 'BẤT ĐẪNG THỨC': 'BẤT ĐẲNG THỨC',
 'căn thúc': 'căn thức',
 'biểu thúc': 'biểu thức',
 'đẳng thúc': 'đẳng thức',
 'Chúng minh': 'Chứng minh',
 'Chúng tỏ': 'Chứng tỏ',
 'Quy động mẫu': 'Quy đồng mẫu',
 'quy động mẫu': 'quy đồng mẫu',
 'thoát mãn': 'thoả mãn',
 'bắc cẩu': 'bắc cầu',
 'cùng chiếu': 'cùng chiều',
 'ngược chiếu': 'ngược chiều',
 'bao nhiều': 'bao nhiêu',
 'đúng yên': 'đứng yên',
 'hiệu điện thể': 'hiệu điện thế',
 'hiệu điện thê': 'hiệu điện thế',
 'huống dẫn': 'hướng dẫn',
 'cánh buôm': 'cánh buồm',
 'tượng trung': 'tượng trưng',
 'đường viên': 'đường viền',
 'Chia ba mỗi quả quýt rổi': 'Chia ba mỗi quả quýt rồi',
 'Trực căn thức': 'Trục căn thức',
 'c) Về hai đường thẳng': 'c) Vẽ hai đường thẳng',
 'trên via hè': 'trên vỉa hè',
 'cạnh kể với góc': 'cạnh kề với góc',
 'cần tại đỉnh': 'cân tại đỉnh',
 'để đựng đổ': 'để đựng đồ',
 'Một phân hình tròn': 'Một phần hình tròn',
 '| Phân nằm giữa': '| Phần nằm giữa',
 'Bác dụ định': 'Bác dự định',
 'Hồi  $x$': 'Hỏi  $x$',
 'Tuân tới': 'Tuần tới',
 'thấy thể dục': 'thầy thể dục',
 'Thay đấu “?”': 'Thay dấu “?”',
 'Cộng từng về': 'Cộng từng vế',
 'Chia hai về': 'Chia hai vế',
 'cạnh kê': 'cạnh kề',
 'ở hai bên hổ nước': 'ở hai bên hồ nước',
 'Tứ giác lỗi': 'Tứ giác lồi',
 'toà chung cu': 'toà chung cư'}

# (trang PDF, đoạn OCR chính xác, đoạn đã sửa) — đã đối chiếu trực quan với PDF.
FORMULAS = [(17, '[MODE 5](#) [1](#)', '[MODE] [5] [1]'),
 (17, '[2](#) [3](#) [4](#) [5](#) [6](#) [7](#) [8](#)', '[2] [=] [3] [=] [4] [=] [5] [=] [6] [=] [7] [=]'),
 (17, '[8](#)', '[=]'),
 (17, '[AC](#)', '[AC]'),
 (17, '[▲](#)', '[▲]'),
 (17, '[▼](#)', '[▼]'),
 (47, 'Bấm các phím  $\\sqrt{a}$  1 1 • 1 =  $\\sqrt[3]{a}$', 'Bấm các phím [√] [1] [1] [.] [1] [=] [S⇔D]'),
 (50, '$3\\sqrt{x^2 - x + 1}$', '$3\\sqrt{x^2} - x + 1$'),
 (51, '$\\sqrt{100} \\cdot 4$', '$\\sqrt{100 \\cdot 4}$'),
 (52, '$\\sqrt{100} : 4$', '$\\sqrt{100 : 4}$'),
 (52,
  '\\frac{\\sqrt{A}}{\\sqrt{B}} = \\frac{\\sqrt{A}}{\\sqrt{B}}',
  '\\frac{\\sqrt{A}}{\\sqrt{B}} = \\sqrt{\\frac{A}{B}}'),
 (52, '= \\sqrt{8} : 2 =', '= \\sqrt{8 : 2} ='),
 (52, '= \\sqrt{52a^3} : (13a) =', '= \\sqrt{52a^3 : (13a)} ='),
 (53, '$a \\cdot \\frac{\\sqrt{2}}{a^2} =', '$a \\cdot \\sqrt{\\frac{2}{a^2}} ='),
 (53, '$(a^2 - 1) \\cdot \\frac{5}{\\sqrt{(a-1)^2}}$', '$(a^2 - 1) \\cdot \\sqrt{\\frac{5}{(a-1)^2}}$'),
 (57, '\\sqrt{\\left(\\frac{2}{7}\\right)^2} \\cdot 7', '\\sqrt{\\left(\\frac{2}{7}\\right)^2 \\cdot 7}'),
 (59, '\\frac{C}{\\sqrt{A+B}}', '\\frac{C}{\\sqrt{A}+B}'),
 (60, '\\sqrt{75} = \\sqrt{3 \\cdot 5}', '\\sqrt{75} = \\sqrt{3 \\cdot 5^2}'),
 (60, '\\sqrt{x-1}', '\\sqrt{x}-1'),
 (60, '\\sqrt{x+1}', '\\sqrt{x}+1'),
 (63, 'SHIFT $\\sqrt{3}$ $\\boxed{3}$ $\\boxed{4}$ $\\boxed{3}$ $\\boxed{3}$', 'SHIFT [√] [3] [4] [3] [=]'),
 (63, 'SHIFT $\\sqrt{12}$ $\\boxed{1}$ $\\boxed{2}$ $\\boxed{3}$', 'SHIFT [√] [1] [2] [=]'),
 (63,
  'SHIFT  $\\sqrt{3}$   $\\boxed{3}$   $\\boxed{4}$   $\\boxed{2}$   $\\boxed{5}$   $\\boxed{3}$',
  'SHIFT [√] [3] [.] [2] [5] [=]'),
 (65, '- \\sqrt{3(\\sqrt{3}+1)} + 2', '- \\sqrt{3}(\\sqrt{3}+1) + 2'),
 (73, "$\\sin 2 7^\\circ 11' \\equiv$", '[sin] [2] [7] [°′″] [=]'),
 (73, "$\\cos 3 2^\\circ 11' 1 5^\\circ 11' \\equiv$", '[cos] [3] [2] [°′″] [1] [5] [°′″] [=]'),
 (73, "$\\tan 5 2^\\circ 11' 1 2^\\circ 11' \\equiv$", '[tan] [5] [2] [°′″] [1] [2] [°′″] [=]'),
 (73,
  "$\\tan 3 5^\\circ 11' 2 3^\\circ 11' \\equiv x^3 \\equiv$",
  '[tan] [3] [5] [°′″] [2] [3] [°′″] [=] [x⁻¹] [=]'),
 (74, 'Bấm tiếp $\\cos$', 'Bấm tiếp [°′″]'),
 (74, '$\\sin 0 \\cdot 3 \\cdot 2 \\cdot 1 \\cdot 4 = 3$', '[SHIFT] [sin] [0] [.] [3] [2] [1] [4] [=]'),
 (74, '$\\cos 0 \\cdot 4 \\cdot 3 \\cdot 2 \\cdot 1 = 4$', '[SHIFT] [cos] [0] [.] [4] [3] [2] [1] [=]'),
 (74, '$\\tan 1 \\cdot 2 \\cdot 7 \\cdot 4 \\cdot 2 = 7$', '[SHIFT] [tan] [1] [.] [2] [7] [4] [2] [=]'),
 (74,
  '$\\cot 1 \\cdot 5 \\cdot 3 \\cdot 8 \\cdot 4 \\cdot 8 = 5$',
  '[SHIFT] [tan] [1] [.] [5] [3] [8] [4] [x⁻¹] [=]'),
 (74, 'khoảng cách  $AB$  chứa?', 'khoảng cách  $AB$  chưa?'),
 (109, "( $O; R$ ) và ( $O; R'$ )", "( $O; R$ ) và ( $O'; R'$ )"),
 (109, 'đụng', 'đựng'),
 (111, "\\Delta POA \\approx \\Delta PO'B", "\\Delta POA \\sim \\Delta PO'B")]

PDF_COMPARISON_PAGES = [4, 7, 17, 47, 50, 51, 52, 53, 56, 57, 58, 59, 60, 63, 65, 73, 74, 103, 105, 109, 111, 121]

# (dòng trong full_book.md, nhãn thay cho ảnh rỗng '![]()')
LABEL_RECOVERY = [(2476, '**Tranh luận.** '), (4915, '**Thử thách nhỏ.** '), (5111, '**Tranh luận.** ')]

# start, end-exclusive (dòng trong full_book.md), tên file, tiêu đề, chương, số bài
UNITS = [(179, 191, 'chuong-01-mo-dau', 'Mở đầu chương I', 1, None),
 (191, 488, 'bai-01', 'Khái niệm phương trình và hệ hai phương trình bậc nhất hai ẩn', 1, 1),
 (490, 799, 'bai-02', 'Giải hệ hai phương trình bậc nhất hai ẩn', 1, 2),
 (801,
  882,
  'chuong-01-doc-them',
  'Giải hệ hai phương trình bậc nhất hai ẩn bằng phương pháp hình học',
  1,
  None),
 (884, 984, 'chuong-01-luyen-tap-chung', 'Luyện tập chung — Chương I', 1, None),
 (986, 1114, 'bai-03', 'Giải bài toán bằng cách lập hệ phương trình', 1, 3),
 (1116, 1165, 'chuong-01-bai-tap', 'Bài tập cuối chương I', 1, None),
 (1167, 1178, 'chuong-02-mo-dau', 'Mở đầu chương II', 2, None),
 (1178, 1401, 'bai-04', 'Phương trình quy về phương trình bậc nhất một ẩn', 2, 4),
 (1403, 1683, 'bai-05', 'Bất đẳng thức và tính chất', 2, 5),
 (1685, 1781, 'chuong-02-luyen-tap-chung', 'Luyện tập chung — Chương II', 2, None),
 (1783, 2014, 'bai-06', 'Bất phương trình bậc nhất một ẩn', 2, 6),
 (2016, 2076, 'chuong-02-bai-tap', 'Bài tập cuối chương II', 2, None),
 (2076, 2096, 'chuong-02-doc-them', 'Bất đẳng thức giữa trung bình cộng và trung bình nhân', 2, None),
 (2098, 2112, 'chuong-03-mo-dau', 'Mở đầu chương III', 3, None),
 (2112, 2341, 'bai-07', 'Căn bậc hai và căn thức bậc hai', 3, 7),
 (2343, 2510, 'bai-08', 'Khai căn bậc hai với phép nhân và phép chia', 3, 8),
 (2512, 2594, 'chuong-03-luyen-tap-chung-01', 'Luyện tập chung — Bài 7 và Bài 8', 3, None),
 (2596, 2861, 'bai-09', 'Biến đổi đơn giản và rút gọn biểu thức chứa căn thức bậc hai', 3, 9),
 (2863, 2991, 'bai-10', 'Căn bậc ba và căn thức bậc ba', 3, 10),
 (2993, 3073, 'chuong-03-luyen-tap-chung-02', 'Luyện tập chung — Bài 9 và Bài 10', 3, None),
 (3075, 3122, 'chuong-03-bai-tap', 'Bài tập cuối chương III', 3, None),
 (3124, 3135, 'chuong-04-mo-dau', 'Mở đầu chương IV', 4, None),
 (3135, 3520, 'bai-11', 'Tỉ số lượng giác của góc nhọn', 4, 11),
 (3522, 3772, 'bai-12', 'Một số hệ thức giữa cạnh, góc trong tam giác vuông và ứng dụng', 4, 12),
 (3774, 3880, 'chuong-04-luyen-tap-chung', 'Luyện tập chung — Chương IV', 4, None),
 (3882, 3990, 'chuong-04-bai-tap', 'Bài tập cuối chương IV', 4, None),
 (3992, 4004, 'chuong-05-mo-dau', 'Mở đầu chương V', 5, None),
 (4004, 4186, 'bai-13', 'Mở đầu về đường tròn', 5, 13),
 (4188, 4390, 'bai-14', 'Cung và dây của một đường tròn', 5, 14),
 (4392, 4608, 'bai-15', 'Độ dài của cung tròn. Diện tích hình quạt tròn và hình vành khuyên', 5, 15),
 (4610, 4719, 'chuong-05-luyen-tap-chung-01', 'Luyện tập chung — Bài 13 đến Bài 15', 5, None),
 (4721, 4932, 'bai-16', 'Vị trí tương đối của đường thẳng và đường tròn', 5, 16),
 (4934, 5143, 'bai-17', 'Vị trí tương đối của hai đường tròn', 5, 17),
 (5145, 5300, 'chuong-05-luyen-tap-chung-02', 'Luyện tập chung — Bài 16 và Bài 17', 5, None),
 (5302, 5400, 'chuong-05-bai-tap', 'Bài tập cuối chương V', 5, None),
 (5402, 5476, 'trai-nghiem-01', 'Pha chế dung dịch theo nồng độ yêu cầu', None, None),
 (5478, 5532, 'trai-nghiem-02', 'Tính chiều cao và xác định khoảng cách', None, None),
 (5638, 5671, 'bang-giai-thich-thuat-ngu', 'Bảng giải thích thuật ngữ', None, None)]

CHAPTERS = {1: 'Phương trình và hệ hai phương trình bậc nhất hai ẩn',
 2: 'Phương trình và bất phương trình bậc nhất một ẩn',
 3: 'Căn bậc hai và căn bậc ba',
 4: 'Hệ thức lượng trong tam giác vuông',
 5: 'Đường tròn'}
LESSONS = range(1, 18)

# Hồi quy: công thức mất dấu căn đã được sửa; phát biểu sai có chủ ý vẫn nằm trong chunk tranh luận/thử thách.
REQUIRED_SOURCE_FRAGMENTS = [r'\frac{\sqrt{A}}{\sqrt{B}} = \sqrt{\frac{A}{B}}']
CHUNK_REGRESSIONS = [
    (r'Vì  $\sqrt{(-3)^2} = -3$', 'cách làm của Vuông có đúng không', 'discussion'),
    ('Nói “hai đường tròn không cắt nhau”', 'Tròn đúng hay sai', 'discussion'),
    ('Cho góc  $xMy$', '$xMy$', 'challenge'),
]
