# Toán 9, tập hai — bản OCR Marker đã ghép

Nguồn: **SGK Toán 9, tập hai — Kết nối tri thức với cuộc sống**, 132 trang PDF nội dung, OCR bằng Marker 2.0.0 (Surya qua vLLM, `--force_ocr`, không dùng LLM sửa lỗi).

## Chunk

```powershell
python dev-data/rag/prepare_book.py toan-9-tap-2
python dev-data/rag/prepare_book.py toan-9-tap-2 --validate
```

Cấu hình riêng nằm trong `book_config.py`. Kết quả: **`chunks/book.chunks.json` gồm 334 chunk** (Bài 18–32, luyện tập chung, bài tập cuối chương, 4 hoạt động trải nghiệm, ôn tập cuối năm, 25 thuật ngữ), mỗi chunk có `chunkText` để hiển thị/trích dẫn và `embeddingText` để embedding; `full_book.corrected.md` và `corrections.json` ghi 576 thao tác sửa (134 sửa chính tả theo cụm, 442 chuẩn hoá định dạng). Kiểm tra PASS, kể cả checksum PDF đầy đủ đặt trong thư mục này.

Khác với Tập một: phần trải nghiệm được chia theo từng HĐ/bước và ôn tập cuối năm theo từng câu (`EXTRA_LABELS`); định lí góc nội tiếp tách khỏi Ví dụ 1 đứng trước nó thành chunk `definition`. Định nghĩa không có dấu hiệu chung (ví dụ "**Đa giác đều** là…" ngay sau HĐ1) vẫn nằm trong chunk mục kiến thức. Chưa có sửa công thức đối chiếu PDF (`FORMULAS` rỗng).

## Ghép từ hai lần chạy

| Trang PDF | Nguồn | Thư mục batch |
| --- | --- | --- |
| 1–67 | Bản PDF mẫu 68 trang (`SGK Toán 9, tập hai-mau (1).pdf`), lần chạy `full_book_20261126_203249`. Bỏ trang 68 (bìa sau của bản mẫu). | `batch_001_025`, `batch_026_050`, `batch_051_068` |
| 68–132 | Bản PDF đầy đủ 134 trang (`sach-giao-khoa-toan-9-tap-2-ket-noi-tri-thuc-voi-cuoc-song.pdf`), lần chạy `full_book_20261127_060747`. Trang 133–134 là thông tin xuất bản/bìa, không OCR. | `batch_068_092`, `batch_093_117`, `batch_118_132` |

Hai bản PDF có cùng cách đánh số: **trang in = trang PDF − 1** trên toàn bộ phần nội dung (Tập một là PDF − 2). Đã kiểm tra số trang in ở cuối từng trang của cả 132 trang; không có trang lệch. `run_info.json` ghi SHA-256 của cả hai PDF.

`full_book.md` giữ mốc trang của Marker `{n}-----`, với `n` = trang PDF − 1 (đếm từ 0). Đường dẫn ảnh tương đối từ thư mục này, nên giữ nguyên các thư mục `batch_*`; thư mục `batch_051_068` còn ảnh của trang bìa sau đã bỏ, không được tham chiếu.

## Nội dung

Mục lục (PDF 4), Chương VI–X (Bài 18–32, luyện tập chung, bài tập cuối chương), Hoạt động thực hành trải nghiệm (PDF 112–127), Bài tập ôn tập cuối năm (PDF 128–130), Bảng tra cứu từ ngữ (PDF 131), Bảng giải thích thuật ngữ (PDF 132).

## Lỗi OCR đã biết (đã xử lý trong `book_config.py`)

- Sai dấu ở chữ hoa: `TẤN SỐ`, `ẤN` (ẩn), `HÀM SÔ`, `CHƯỚNG`, `CUỔI CHƯƠNG`, `TỬ NGỮ`; trong thân bài thỉnh thoảng `tấn số`, `biểu đố`, `thực tiến`, `một ấn`.
- Bài 32 (PDF 102, 116): `hình cấu`, `mặt cấu` thay cho `cầu` (22 lần). PDF 102 có dòng bị dính: `Bài 32HÌNH CẦU`, số trang in dính vào chú thích `Hình 10.20101`.
- Bài 29: `định lí vế tổng` (đúng là `về`).
- 17 liên kết ảnh rỗng `![]()` do Marker sinh ra (thường là biểu tượng nhãn mục); không phải ảnh bị mất. Đã xoá, ghi nhật ký dạng `format`.
- Bài 30: `DA GIÁC ĐÊU`, `đa giác lỗi` (lồi).
- Tiêu đề bài không đồng nhất: `Bài 28`, `Bài 29` là dòng thường không có `#`; cần nhận diện ranh giới bài theo nội dung `Bài N`, không theo cấp tiêu đề Markdown.

Chưa đối chiếu từng dòng với PDF. Đã xem trực quan trang in 69 (định lí góc nội tiếp): kí hiệu cung, `sđ`, phân số và ba trường hợp chứng minh khớp bản gốc.
