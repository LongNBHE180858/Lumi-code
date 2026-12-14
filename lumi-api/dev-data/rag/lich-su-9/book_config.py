"""Cấu hình riêng của SGK Lịch sử và Địa lí 9 (chỉ phần Lịch sử) cho dev-data/rag/prepare_book.py.

UNITS lập từ tiêu đề chương/bài trong full_book.md; tên chương/bài lấy từ thân sách (mục lục nằm ngoài
khoảng OCR) và đã sửa lỗi dấu bằng SPELLING. RAW_SHA256 chặn việc áp mốc dòng vào bản OCR khác.
"""

PROFILE = 'history'
SUBJECT = 'Lịch sử'
GRADE = 9
BOOK_NAME = 'SGK Lịch sử và Địa lí 9 — Phần Lịch sử'
TITLE_PREFIX = 'Lịch sử 9 — '
EMBEDDING_LABEL = 'Lịch sử 9'
PDF_FILENAME = 'SGK Lịch sử và Địa lí 9-mau.pdf'
RAW_SHA256 = '663b554e4ba56d0d1efb7c022b661a1dbb3988abd0b14568573098c5c68aea83'
PDF_PAGES = (6, 117)
PRINTED_PAGE_OFFSET = 2          # trang in = trang PDF - 2
CONTENT_PAGES = (8, 117)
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
UNITS = [(96, 229, 'bai-01', 'NƯỚC NGA VÀ LIÊN XÔ TỪ NĂM 1918 ĐẾN NĂM 1945', 1, 1),
 (229, 392, 'bai-02', 'CHÂU ÂU VÀ NƯỚC MỸ TỪ NĂM 1918 ĐẾN NĂM 1945', 1, 2),
 (392, 542, 'bai-03', 'CHÂU Á TỪ NĂM 1918 ĐẾN NĂM 1945', 1, 3),
 (542, 691, 'bai-04', 'CHIẾN TRANH THẾ GIỚI THỨ HAI (1939 – 1945)', 1, 4),
 (691, 840, 'bai-05', 'PHONG TRÀO DÂN TỘC DÂN CHỦ TRONG NHỮNG NĂM 1918 – 1930', 2, 5),
 (840, 995, 'bai-06', 'HOẠT ĐỘNG CỦA NGUYỄN ÁI QUỐC VÀ SỰ THÀNH LẬP ĐẢNG CỘNG SẢN VIỆT NAM', 2, 6),
 (995, 1140, 'bai-07', 'PHONG TRÀO CÁCH MẠNG VIỆT NAM THỜI KÌ 1930 – 1939', 2, 7),
 (1140, 1373, 'bai-08', 'CÁCH MẠNG THÁNG TÁM NĂM 1945', 2, 8),
 (1373, 1464, 'bai-09', 'CHIẾN TRANH LẠNH (1947 – 1989)', 3, 9),
 (1464, 1639, 'bai-10', 'LIÊN XÔ VÀ ĐÔNG ÂU TỪ NĂM 1945 ĐẾN NĂM 1991', 3, 10),
 (1639, 1743, 'bai-11', 'NƯỚC MỸ VÀ TÂY ÂU TỪ NĂM 1945 ĐẾN NĂM 1991', 3, 11),
 (1743, 2056, 'bai-12', 'KHU VỰC MỸ LA-TINH VÀ CHÂU Á TỪ NĂM 1945 ĐẾN NĂM 1991', 3, 12),
 (2056, 2274, 'bai-13', 'VIỆT NAM TRONG NĂM ĐẦU SAU CÁCH MẠNG THÁNG TÁM NĂM 1945', 4, 13),
 (2274, 2489, 'bai-14', 'VIỆT NAM KHÁNG CHIẾN CHỐNG THỰC DÂN PHÁP XÂM LƯỢC GIAI ĐOẠN 1946 – 1950', 4, 14),
 (2489, 2721, 'bai-15', 'VIỆT NAM KHÁNG CHIẾN CHỐNG THỰC DÂN PHÁP XÂM LƯỢC GIAI ĐOẠN 1951 – 1954', 4, 15),
 (2721,
  2910,
  'bai-16',
  'VIỆT NAM KHÁNG CHIẾN CHỐNG MỸ, CỨU NƯỚC, THỐNG NHẤT ĐẤT NƯỚC GIAI ĐOẠN 1954 – 1965',
  4,
  16),
 (2910,
  3168,
  'bai-17',
  'VIỆT NAM KHÁNG CHIẾN CHỐNG MỸ, CỨU NƯỚC, THỐNG NHẤT ĐẤT NƯỚC GIAI ĐOẠN 1965 – 1975',
  4,
  17),
 (3168,
  3293,
  'bai-18',
  'TRẬT TỰ THẾ GIỚI MỚI TỪ NĂM 1991 ĐẾN NAY. LIÊN BANG NGA VÀ NƯỚC MỸ TỪ NĂM 1991 ĐẾN NAY',
  5,
  18),
 (3293, 3465, 'bai-19', 'CHÂU Á TỪ NĂM 1991 ĐẾN NAY', 5, 19),
 (3465, 3825, 'bai-20', 'VIỆT NAM TỪ NĂM 1976 ĐẾN NAY', 6, 20),
 (3825, 3992, 'bai-21', 'CÁCH MẠNG KHOA HỌC – KĨ THUẬT VÀ XU THẾ TOÀN CẦU HOÁ', 7, 21)]

CHAPTERS = {1: 'THẾ GIỚI TỪ NĂM 1918 ĐẾN NĂM 1945',
 2: 'VIỆT NAM TỪ NĂM 1918 ĐẾN NĂM 1945',
 3: 'THẾ GIỚI TỪ NĂM 1945 ĐẾN NĂM 1991',
 4: 'VIỆT NAM TỪ NĂM 1945 ĐẾN NĂM 1975',
 5: 'THẾ GIỚI TỪ NĂM 1991 ĐẾN NAY',
 6: 'VIỆT NAM TỪ NĂM 1976 ĐẾN NAY',
 7: 'CÁCH MẠNG KHOA HỌC – KĨ THUẬT VÀ XU THẾ TOÀN CẦU HOÁ'}
LESSONS = range(1, 22)

# Lỗi OCR "quân đảo" làm sai tên quần đảo Hoàng Sa/Trường Sa; bản hiệu đính không được còn lỗi này.
REQUIRED_SOURCE_FRAGMENTS = ['quần đảo Trường Sa']
CHUNK_REGRESSIONS = []
