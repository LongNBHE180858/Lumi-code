# Lịch sử 8 — bản OCR Marker đã ghép (chỉ phần Lịch sử)

Nguồn: **SGK Lịch sử và Địa lí 8** (`SGK Lịch sử và Địa lí 8-mau.pdf`), OCR bằng Marker 2.0.0 (Surya qua vLLM, `--force_ocr`, không dùng LLM sửa lỗi).

## Chunk

```powershell
python dev-data/rag/prepare_book.py lich-su-8
python dev-data/rag/prepare_book.py lich-su-8 --validate
```

`book_config.py` (`PROFILE = 'history'`) cho **143 chunk** trong `chunks/book.chunks.json`, 19 file bài. Chia theo bài → mục lớn "1 …" → mục nhỏ "a) …"; "Em có biết?", tư liệu và câu hỏi "?" giữ trong mục chứa nó vì chúng thường chen giữa rồi nội dung mục tiếp tục. Mục dài hơn 1.800 kí tự được cắt đều tại dòng trống, không cắt giữa bảng (còn 2 chunk vượt 1.800 vì bảng/đoạn liền). Trang mở đầu chương (tên chương + lược đồ) gộp vào đầu bài đầu tiên của chương; tên chương có trong `headingPath`/`embeddingText` của mọi chunk. Tên chương/bài lấy từ thân sách (viết hoa) vì mục lục (PDF 4) nằm ngoài khoảng OCR. Kiểm tra PASS, kể cả checksum PDF đặt trong thư mục này.

Hiệu đính: 53 sửa chính tả theo cụm, 155 chuẩn hoá định dạng (`corrections.json`). **Mọi "quân đảo" (25 lần) là lỗi của "quần đảo"**, gồm quần đảo Hoàng Sa, Trường Sa; kiểm tra bắt buộc bản hiệu đính không còn cụm sai nào trong `SPELLING`. **Chưa soát tên riêng, mốc thời gian, số liệu** với PDF.

## Phạm vi và nguồn

| Trang PDF | Lần chạy | Thư mục batch |
| --- | --- | --- |
| 6–92 | `full_book_20261126_210631` | `batch_006_030` … `batch_081_092` |
| 93–94 | `full_book_20261127_064141` | `batch_093_096` |

Cả hai lần chạy cùng một PDF (SHA-256 ghi trong `run_info.json`). Lấy từ "Hướng dẫn sử dụng sách" (PDF 6) đến hết **Bài 19** (PDF 94, trang in 92); đủ **Bài 1–19**. Bỏ phần Địa lí bắt đầu từ PDF 95 (trang bìa "Phần ĐỊA LÍ", rồi bản đồ hành chính); `batch_093_096` còn ảnh của PDF 95–96 nhưng không được tham chiếu.

**Trang in = trang PDF − 2.** Đã kiểm tra số trang in ở cuối cả 89 trang, không có trang lệch. Mốc trang `{n}-----` trong `full_book.md` có `n` = trang PDF − 1.

## Lỗi OCR đã biết (đã xử lý trong `book_config.py`)

- Sai dấu ở tiêu đề viết hoa: `CHỨỚNG`/`CHỨỞNG` (chương), `TỬ` (từ), `ĐĚN`/`ĐỂN` (đến), `ĐÂU THẾ KỈ` (đầu).
- Thân bài: `quân đảo` (quần đảo), `lược đổ`, `dân dân phân hoá`, `cần tiến`, `kiểm sống`.
- Số trang in đứng riêng cuối trang được loại khỏi chunk. Không có dòng đầu trang lặp lại; chữ "Địa lí" trong file chỉ nằm trong đường dẫn ảnh (`SGK Lịch sử và Địa lí 8-mau/…`), và đường dẫn ảnh bị bỏ khỏi `embeddingText`.
- Ảnh (lược đồ, tranh, tư liệu) chỉ là liên kết, chưa được mô tả.

Ghép bằng `tools/rag/merge-marker-runs.py`.
