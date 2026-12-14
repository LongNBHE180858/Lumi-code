"""Cấu hình riêng của SGK Toán 9, tập hai cho dev-data/rag/prepare_book.py.

full_book.md ghép từ hai lần chạy Marker (xem README.md, run_info.json). Mốc dòng trong UNITS trỏ vào
full_book.md; RAW_SHA256 chặn việc áp chúng vào bản OCR khác.
"""

PROFILE = 'math'
SUBJECT = 'Toán'
GRADE = 9
BOOK_NAME = 'SGK Toán 9, tập hai — Kết nối tri thức với cuộc sống'
TITLE_PREFIX = 'Toán 9, tập hai — '
EMBEDDING_LABEL = 'Toán 9, tập hai'
# PDF đầy đủ (trang 68–132); trang 1–67 OCR từ bản mẫu có cùng cách đánh số, mã băm cả hai trong run_info.json.
PDF_FILENAME = 'sach-giao-khoa-toan-9-tap-2-ket-noi-tri-thuc-voi-cuoc-song.pdf'
RAW_SHA256 = '99687c2fe6382177c9041935fd49d2e90c760f02559e976b2e06971ad03db839'
PDF_PAGES = (1, 132)
PRINTED_PAGE_OFFSET = 1          # trang in = trang PDF - 1
CONTENT_PAGES = (5, 132)
NON_CONTENT_PAGES = {131}        # bảng tra cứu từ ngữ theo số trang
EXCLUDED_CONTENT = 'Trang PDF 1–4 (bìa/hướng dẫn/mục lục), 131 (tra cứu từ ngữ theo số trang), chân trang và mốc phân trang Marker. Trang 133–134 (xuất bản/bìa sau) không OCR.'
SOURCE_NOTE = 'Học liệu trích sách thật, đã hiệu đính các lỗi được ghi trong corrections.json. Chưa được phê duyệt; chưa đối chiếu toàn bộ từng dòng của 132 trang. Ghép OCR từ hai bản PDF có cùng cách đánh số trang.'
CHUNKING_NOTE = 'Chia theo bài, mục kiến thức, định nghĩa/định lí, ví dụ và lời giải, luyện tập, vận dụng, câu bài tập (câu ngắn liên tiếp được gộp), mỗi thuật ngữ một chunk. Không cắt theo trang/kí tự. embeddingText = đường dẫn ngữ cảnh + nội dung bỏ ảnh/HTML; chunkText giữ nguyên để hiển thị và trích dẫn.'

# Câu bài tập đánh số theo chương: 6.1 ... 10.x
EXERCISE_PATTERN = r'^(?:BÀI TẬP\s*)?(?:\$\$)?((?:[6-9]|10)\.\d+)\.'
CONCEPT_SUBTOPIC_PATTERN = None
NO_EXAMPLE_PRACTICE_MERGE = []
DEFINITION_PATTERN = r'^(?:Tổng quát, ta (?:có )?định nghĩa|Tính chất:|Định lí(?:\s+\d+)?(?:\s*\(.*\))?$|Định nghĩa$)'
GLOSSARY_UNITS = ['bang-giai-thich-thuat-ngu']
SHORT_EXERCISE_CHARS = 200
EXERCISE_GROUP_CHARS = 800
MAX_CHUNK_CHARS = None
# Phần trải nghiệm: mỗi HĐ/bước là một chunk; ôn tập cuối năm: câu đánh số "9.", "10." là bài tập.
EXTRA_LABELS = [
    (r'^trai-nghiem', r'HĐ\d+\s+\S.*', 'activity', '{0}', True),
    (r'^trai-nghiem', r'(?:Mục tiêu|Chuẩn bị|Thực hiện|Mô phỏng|PHIẾU THĂM DÒ|THỰC HÀNH|Thực hành(?:\s+\d+)?)\s*:?$',
     'activity', '{0}', True),
    (r'^on-tap-cuoi-nam', r'(\d+)\.\s', 'exercise', 'Câu ôn tập {0}', False),
]

# Cụm từ của Tập một (cùng kiểu lỗi Marker) cộng lỗi đếm được trong Tập hai. Chỉ sửa theo cụm, không theo chữ đơn.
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
 'toà chung cu': 'toà chung cư',
 'TẤN SỐ': 'TẦN SỐ',
 'TÂN SỐ': 'TẦN SỐ',
 'tấn số': 'tần số',
 'Tấn số': 'Tần số',
 'MỘT ẢN': 'MỘT ẨN',
 'HÀM SÔ': 'HÀM SỐ',
 'ĐẠI SÔ': 'ĐẠI SỐ',
 'MỘT SÔ': 'MỘT SỐ',
 'BIỂN CÔ': 'BIẾN CỐ',
 'HÌNH KHÔI': 'HÌNH KHỐI',
 'biểu đố': 'biểu đồ',
 'Biểu đố': 'Biểu đồ',
 'thực tiến': 'thực tiễn',
 'CHƯỚNG': 'CHƯƠNG',
 'CUỔI': 'CUỐI',
 'TỬ NGỮ': 'TỪ NGỮ',
 'hình cấu': 'hình cầu',
 'Hình cấu': 'Hình cầu',
 'hình cẩu': 'hình cầu',
 'mặt cấu': 'mặt cầu',
 'Mặt cấu': 'Mặt cầu',
 'định lí vế tổng': 'định lí về tổng',
 'toàn phân': 'toàn phần',
 'hai đây cung': 'hai dây cung',
 'Ân các đường': 'Ẩn các đường',
 'VÀ VỀ ĐỒ THỊ': 'VÀ VẼ ĐỒ THỊ',
 '3 VỀ ĐỒ THỊ': '3 VẼ ĐỒ THỊ',
 'VỀ CÁC BIỂU ĐỒ': 'VẼ CÁC BIỂU ĐỒ',
 'VỀ HÌNH ĐỐN GIẢN VỐI PHẢN MÊM': 'VẼ HÌNH ĐƠN GIẢN VỚI PHẦN MỀM',
 'VỐI PHÀN MỀM': 'VỚI PHẦN MỀM',
 'Bài 32HÌNH CẦU': 'Bài 32 HÌNH CẦU',
 'Hình 10.20101': 'Hình 10.20',
 'DA GIÁC ĐÊU': 'ĐA GIÁC ĐỀU',
 'đa giác lỗi': 'đa giác lồi',
 'Đa giác lỗi': 'Đa giác lồi'}

# start, end-exclusive (dòng trong full_book.md), tên file, tiêu đề, chương, số bài
UNITS = [(145, 155, 'chuong-06-mo-dau', 'Mở đầu chương VI', 6, None),
 (155, 418, 'bai-18', 'Hàm số y = ax² (a ≠ 0)', 6, 18),
 (418, 824, 'bai-19', 'Phương trình bậc hai một ẩn', 6, 19),
 (824, 944, 'chuong-06-luyen-tap-chung-01', 'Luyện tập chung — Bài 18 và Bài 19', 6, None),
 (944, 1184, 'bai-20', 'Định lí Viète và ứng dụng', 6, 20),
 (1184, 1306, 'bai-21', 'Giải bài toán bằng cách lập phương trình', 6, 21),
 (1306, 1392, 'chuong-06-luyen-tap-chung-02', 'Luyện tập chung — Bài 20 và Bài 21', 6, None),
 (1392, 1477, 'chuong-06-bai-tap', 'Bài tập cuối chương VI', 6, None),
 (1477, 1491, 'chuong-07-mo-dau', 'Mở đầu chương VII', 7, None),
 (1491, 1753, 'bai-22', 'Bảng tần số và biểu đồ tần số', 7, 22),
 (1753, 2017, 'bai-23', 'Bảng tần số tương đối và biểu đồ tần số tương đối', 7, 23),
 (2017, 2163, 'chuong-07-luyen-tap-chung', 'Luyện tập chung — Bài 22 và Bài 23', 7, None),
 (2163, 2467, 'bai-24', 'Bảng tần số, tần số tương đối ghép nhóm và biểu đồ', 7, 24),
 (2467, 2530, 'chuong-07-doc-them', 'Em có biết? — Chương VII', 7, None),
 (2530, 2621, 'chuong-07-bai-tap', 'Bài tập cuối chương VII', 7, None),
 (2621, 2632, 'chuong-08-mo-dau', 'Mở đầu chương VIII', 8, None),
 (2632, 2806, 'bai-25', 'Phép thử ngẫu nhiên và không gian mẫu', 8, 25),
 (2806, 3015, 'bai-26', 'Xác suất của biến cố liên quan tới phép thử', 8, 26),
 (3015, 3122, 'chuong-08-luyen-tap-chung', 'Luyện tập chung — Chương VIII', 8, None),
 (3122, 3188, 'chuong-08-bai-tap', 'Bài tập cuối chương VIII', 8, None),
 (3188, 3200, 'chuong-09-mo-dau', 'Mở đầu chương IX', 9, None),
 (3200, 3412, 'bai-27', 'Góc nội tiếp', 9, 27),
 (3412, 3654, 'bai-28', 'Đường tròn ngoại tiếp và đường tròn nội tiếp của một tam giác', 9, 28),
 (3654, 3681, 'chuong-09-doc-them', 'Em có biết? — Chương IX', 9, None),
 (3681, 3771, 'chuong-09-luyen-tap-chung-01', 'Luyện tập chung — Bài 27 và Bài 28', 9, None),
 (3771, 3981, 'bai-29', 'Tứ giác nội tiếp', 9, 29),
 (3981, 4322, 'bai-30', 'Đa giác đều', 9, 30),
 (4322, 4413, 'chuong-09-luyen-tap-chung-02', 'Luyện tập chung — Bài 29 và Bài 30', 9, None),
 (4413, 4469, 'chuong-09-bai-tap', 'Bài tập cuối chương IX', 9, None),
 (4469, 4480, 'chuong-10-mo-dau', 'Mở đầu chương X', 10, None),
 (4480, 4839, 'bai-31', 'Hình trụ và hình nón', 10, 31),
 (4839, 5055, 'bai-32', 'Hình cầu', 10, 32),
 (5055, 5152, 'chuong-10-luyen-tap-chung', 'Luyện tập chung — Chương X', 10, None),
 (5152, 5251, 'chuong-10-bai-tap', 'Bài tập cuối chương X', 10, None),
 (5251,
  5402,
  'trai-nghiem-01',
  'Giải phương trình, hệ phương trình và vẽ đồ thị hàm số với phần mềm GeoGebra',
  None,
  None),
 (5402, 5558, 'trai-nghiem-02', 'Vẽ hình đơn giản với phần mềm GeoGebra', None, None),
 (5558, 5718, 'trai-nghiem-03', 'Xác định tần số, tần số tương đối, vẽ các biểu đồ bằng Excel', None, None),
 (5718, 5806, 'trai-nghiem-04', 'Gene trội trong các thế hệ lai', None, None),
 (5806, 5858, 'on-tap-cuoi-nam-dai-so', 'Bài tập ôn tập cuối năm — Đại số', None, None),
 (5858, 5902, 'on-tap-cuoi-nam-hinh-hoc', 'Bài tập ôn tập cuối năm — Hình học và đo lường', None, None),
 (5902,
  5934,
  'on-tap-cuoi-nam-thong-ke-xac-suat',
  'Bài tập ôn tập cuối năm — Thống kê và xác suất',
  None,
  None),
 (6040, 6071, 'bang-giai-thich-thuat-ngu', 'Bảng giải thích thuật ngữ', None, None)]

FORMULAS = []
PDF_COMPARISON_PAGES = [4, 70]
LABEL_RECOVERY = []

CHAPTERS = {
    6: 'Hàm số y = ax² (a ≠ 0). Phương trình bậc hai một ẩn',
    7: 'Tần số và tần số tương đối',
    8: 'Xác suất của biến cố trong một số mô hình xác suất đơn giản',
    9: 'Đường tròn ngoại tiếp và đường tròn nội tiếp',
    10: 'Một số hình khối trong thực tiễn',
}
LESSONS = range(18, 33)

REQUIRED_SOURCE_FRAGMENTS = ['Bài 32 HÌNH CẦU']
# Định lí góc nội tiếp (trang in 69) phải nằm trong chunk định nghĩa/định lí, không bị gộp vào Ví dụ 1 trước nó.
CHUNK_REGRESSIONS = [
    ('số đo của góc nội tiếp bằng nửa số đo của cung bị chắn', 'Trường hợp 3', 'definition'),
]
