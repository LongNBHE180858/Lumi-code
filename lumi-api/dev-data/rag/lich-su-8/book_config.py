"""Cấu hình riêng của SGK Lịch sử và Địa lí 8 (chỉ phần Lịch sử) cho dev-data/rag/prepare_book.py.

UNITS lập từ tiêu đề chương/bài trong full_book.md; tên chương/bài lấy từ thân sách (mục lục nằm ngoài
khoảng OCR) và đã sửa lỗi dấu bằng SPELLING. RAW_SHA256 chặn việc áp mốc dòng vào bản OCR khác.
"""

PROFILE = 'history'
SUBJECT = 'Lịch sử'
GRADE = 8
BOOK_NAME = 'SGK Lịch sử và Địa lí 8 — Phần Lịch sử'
TITLE_PREFIX = 'Lịch sử 8 — '
EMBEDDING_LABEL = 'Lịch sử 8'
PDF_FILENAME = 'SGK Lịch sử và Địa lí 8-mau.pdf'
RAW_SHA256 = '58ba1cf0d071034b0643a9b3650ffa5e6d7f6f5b2ae7e3cb8721512a18d72969'
PDF_PAGES = (6, 94)
PRINTED_PAGE_OFFSET = 2          # trang in = trang PDF - 2
CONTENT_PAGES = (8, 94)
NON_CONTENT_PAGES = set()
EXCLUDED_CONTENT = 'Trang PDF 6–7 (hướng dẫn sử dụng sách), toàn bộ phần Địa lí (không OCR), số trang in và mốc phân trang Marker.'
SOURCE_NOTE = 'Học liệu trích sách thật, đã hiệu đính các lỗi được ghi trong corrections.json. Chưa được phê duyệt; chưa đối chiếu toàn bộ từng dòng, đặc biệt tên riêng, mốc thời gian và số liệu.'
CHUNKING_NOTE = 'Chia theo chương, bài, mục lớn và mục nhỏ a), b); "Em có biết?", tư liệu và câu hỏi giữ trong mục chứa nó; đoạn dài hơn MAX_CHUNK_CHARS được cắt tại dòng trống. embeddingText = đường dẫn ngữ cảnh + nội dung bỏ ảnh/HTML; chunkText giữ nguyên để hiển thị và trích dẫn.'

MAX_CHUNK_CHARS = 1800
EXERCISE_PATTERN = r'^$'         # không dùng: sách Sử nhận dạng mục bằng history_label

# Sửa theo cụm; mọi "quân đảo" trong sách là lỗi OCR của "quần đảo" (Hoàng Sa, Trường Sa, Ha-oai).
SPELLING = {'CHỨỚNG': 'CHƯƠNG',
 'CHỨỞNG': 'CHƯƠNG',
 'CHUƠNG': 'CHƯƠNG',
 'TỬ NĂM': 'TỪ NĂM',
 'TỬ NỬA': 'TỪ NỬA',
 'TỬ ĐẦU': 'TỪ ĐẦU',
 'TỬ THẾ KỈ': 'TỪ THẾ KỈ',
 'ĐĚN': 'ĐẾN',
 'ĐÊN': 'ĐẾN',
 'ĐỂN': 'ĐẾN',
 'ĐÂU THẾ KỈ': 'ĐẦU THẾ KỈ',
 'TOÀN CẨU': 'TOÀN CẦU',
 'PHÂN ĐỊA LÍ': 'PHẦN ĐỊA LÍ',
 'TÓM TẤT': 'TÓM TẮT',
 'NĂM ĐÂU': 'NĂM ĐẦU',
 'quân đảo': 'quần đảo',
 'Quân đảo': 'Quần đảo',
 'Luợc đồ': 'Lược đồ',
 'lược đổ': 'lược đồ',
 'Lược đổ': 'Lược đồ',
 'dánh': 'đánh',
 'Tim hiểu': 'Tìm hiểu',
 'thực tiện': 'thực tiễn',
 ' tử năm': ' từ năm',
 'dân dân phân hoá': 'dần dần phân hoá',
 'cần tiến để': 'cần tiền để',
 'kiểm sống': 'kiếm sống',
 'Nghèo đối': 'Nghèo đói'}

# start, end-exclusive (dòng trong full_book.md), tên file, tiêu đề, chương, số bài
UNITS = [(80, 245, 'bai-01', 'CÁCH MẠNG TƯ SẢN ANH VÀ CHIẾN TRANH GIÀNH ĐỘC LẬP CỦA 13 THUỘC ĐỊA ANH Ở BẮC MỸ', 1, 1),
 (245, 349, 'bai-02', 'CÁCH MẠNG TƯ SẢN PHÁP CUỐI THẾ KỈ XVIII', 1, 2),
 (349, 476, 'bai-03', 'CÁCH MẠNG CÔNG NGHIỆP (NỬA SAU THẾ KỈ XVIII – GIỮA THẾ KỈ XIX)', 1, 3),
 (476, 582, 'bai-04', 'ĐÔNG NAM Á TỪ NỬA SAU THẾ KỈ XVI ĐẾN GIỮA THẾ KỈ XIX', 2, 4),
 (582, 750, 'bai-05', 'CUỘC XUNG ĐỘT NAM – BẮC TRIỂU VÀ TRỊNH – NGUYỄN', 3, 5),
 (750, 843, 'bai-06', 'CÔNG CUỘC KHAI PHÁ VÙNG ĐẤT PHÍA NAM TỪ THẾ KỈ XVI ĐẾN THẾ KỈ XVIII', 3, 6),
 (843, 948, 'bai-07', 'KHỞI NGHĨA NÔNG DÂN Ở ĐÀNG NGOÀI THẾ KỈ XVIII', 3, 7),
 (948, 1166, 'bai-08', 'PHONG TRÀO TÂY SƠN', 3, 8),
 (1166, 1313, 'bai-09', 'TÌNH HÌNH KINH TẾ, VĂN HOÁ, TÔN GIÁO TRONG CÁC THẾ KỈ XVI – XVIII', 3, 9),
 (1313,
  1456,
  'bai-10',
  'SỰ HÌNH THÀNH CHỦ NGHĨA ĐẾ QUỐC Ở CÁC NƯỚC ÂU – MỸ (CUỐI THẾ KỈ XIX – ĐẦU THẾ KỈ XX)',
  4,
  10),
 (1456,
  1608,
  'bai-11',
  'PHONG TRÀO CÔNG NHÂN TỪ CUỐI THẾ KỈ XVIII ĐẾN ĐẦU THẾ KỈ XX VÀ SỰ RA ĐỜI CỦA CHỦ NGHĨA XÃ HỘI KHOA HỌC',
  4,
  11),
 (1608,
  1746,
  'bai-12',
  'CHIẾN TRANH THẾ GIỚI THỨ NHẤT (1914 – 1918) VÀ CÁCH MẠNG THÁNG MƯỜI NGA NĂM 1917',
  4,
  12),
 (1746,
  1891,
  'bai-13',
  'SỰ PHÁT TRIỂN CỦA KHOA HỌC, KĨ THUẬT, VĂN HỌC, NGHỆ THUẬT TRONG CÁC THẾ KỈ XVIII – XIX',
  5,
  13),
 (1891, 2079, 'bai-14', 'TRUNG QUỐC VÀ NHẬT BẢN TỪ NỬA SAU THẾ KỈ XIX ĐẾN ĐẦU THẾ KỈ XX', 6, 14),
 (2079, 2212, 'bai-15', 'ẤN ĐỘ VÀ ĐÔNG NAM Á TỪ NỬA SAU THẾ KỈ XIX ĐẾN ĐẦU THẾ KỈ XX', 6, 15),
 (2212, 2411, 'bai-16', 'VIỆT NAM DƯỚI THỜI NGUYỄN (NỬA ĐẦU THẾ KỈ XIX)', 7, 16),
 (2411, 2627, 'bai-17', 'CUỘC KHÁNG CHIẾN CHỐNG THỰC DÂN PHÁP XÂM LƯỢC TỪ NĂM 1858 ĐẾN NĂM 1884', 7, 17),
 (2627, 2766, 'bai-18', 'PHONG TRÀO CHỐNG PHÁP TRONG NHỮNG NĂM 1885 – 1896', 7, 18),
 (2766, 2917, 'bai-19', 'PHONG TRÀO YÊU NƯỚC CHỐNG PHÁP Ở VIỆT NAM TỪ ĐẦU THẾ KỈ XX ĐẾN NĂM 1917', 7, 19)]

CHAPTERS = {1: 'CHÂU ÂU VÀ BẮC MỸ TỪ NỬA SAU THẾ KỈ XVI ĐẾN THẾ KỈ XVIII',
 2: 'ĐÔNG NAM Á TỪ NỬA SAU THẾ KỈ XVI ĐẾN GIỮA THẾ KỈ XIX',
 3: 'VIỆT NAM TỪ ĐẦU THẾ KỈ XVI ĐẾN THẾ KỈ XVIII',
 4: 'CHÂU ÂU VÀ NƯỚC MỸ TỪ CUỐI THẾ KỈ XVIII ĐẾN ĐẦU THẾ KỈ XX',
 5: 'SỰ PHÁT TRIỂN CỦA KHOA HỌC, KĨ THUẬT, VĂN HỌC, NGHỆ THUẬT TRONG CÁC THẾ KỈ XVIII – XIX',
 6: 'CHÂU Á TỪ NỬA SAU THẾ KỈ XIX ĐẾN ĐẦU THẾ KỈ XX',
 7: 'VIỆT NAM TỪ THẾ KỈ XIX ĐẾN ĐẦU THẾ KỈ XX'}
LESSONS = range(1, 20)

# Lỗi OCR "quân đảo" làm sai tên quần đảo Hoàng Sa/Trường Sa; bản hiệu đính không được còn lỗi này.
REQUIRED_SOURCE_FRAGMENTS = ['quần đảo Trường Sa']
CHUNK_REGRESSIONS = []
