# Lịch sử 9 — bản OCR Marker đã ghép (chỉ phần Lịch sử)

Nguồn: **SGK Lịch sử và Địa lí 9** (`SGK Lịch sử và Địa lí 9-mau.pdf`), OCR bằng Marker 2.0.0 (Surya qua vLLM, `--force_ocr`, không dùng LLM sửa lỗi).

## Chunk

```powershell
python dev-data/rag/prepare_book.py lich-su-9
python dev-data/rag/prepare_book.py lich-su-9 --validate
```

`book_config.py` (`PROFILE = 'history'`) cho **201 chunk** trong `chunks/book.chunks.json`, 21 file bài. Cách chia giống Lịch sử 8: bài → mục lớn → mục nhỏ a), b); "Em có biết?", tư liệu, câu hỏi giữ trong mục; mục > 1.800 kí tự cắt đều tại dòng trống, không cắt giữa bảng (còn 6 chunk vượt 1.800, chủ yếu do bảng niên biểu/thành tựu dài); trang mở đầu chương gộp vào bài đầu chương. Kiểm tra PASS, kể cả checksum PDF đặt trong thư mục này.

Hiệu đính: 31 sửa chính tả theo cụm, 243 chuẩn hoá định dạng. Mọi "quân đảo" (5 lần: Trường Sa, Hoàng Sa, Ha-oai) là lỗi của "quần đảo". **Chưa soát tên riêng, mốc thời gian, số liệu** với PDF.

## Phạm vi và nguồn

| Trang PDF | Lần chạy | Thư mục batch |
| --- | --- | --- |
| 6–92 | `full_book_20261126_213813` | `batch_006_030` … `batch_081_092` |
| 93–117 | `full_book_20261127_065124` | `batch_093_117` |

Cả hai lần chạy cùng một PDF (SHA-256 ghi trong `run_info.json`). Lấy từ "Hướng dẫn sử dụng sách" (PDF 6) đến hết **Bài 21** (PDF 117, trang in 115); đủ **Bài 1–21** (Chương 1–7). Bỏ phần Địa lí bắt đầu từ PDF 118 (trang bìa "Phần ĐỊA LÍ"); thư mục `batch_118_118` vẫn được chép theo lần chạy nhưng không được tham chiếu.

**Trang in = trang PDF − 2.** Đã kiểm tra số trang in ở cuối các trang; không có trang lệch, riêng PDF 44 không đọc được số trang in. Mốc trang `{n}-----` trong `full_book.md` có `n` = trang PDF − 1.

## Lỗi OCR đã biết (đã xử lý trong `book_config.py`)

- Sai dấu: `TỬ` (từ), `ĐÊN` (đến), `NĂM ĐÂU` (đầu), `PHÂN ĐỊA LÍ` (phần), `quân đảo` (quần đảo), `dánh` (đánh), `Tim hiểu` (Tìm hiểu), `lược đổ` (lược đồ), `TOÀN CẨU HOÁ` (cầu), `TÓM TẤT` (tắt), `Nghèo đối` (đói).
- 1 liên kết ảnh rỗng `![]()` do Marker sinh ra; đã xoá.
- Số trang in đứng riêng cuối trang được loại khỏi chunk; không có dòng đầu trang lặp lại.
- Ảnh (lược đồ, tranh, tư liệu) chỉ là liên kết, chưa được mô tả.

Ghép bằng `tools/rag/merge-marker-runs.py`.
