# Toán 9, tập một — dữ liệu chuẩn bị cho embedding

Nguồn: PDF **SGK Toán 9, tập một — Kết nối tri thức với cuộc sống** đi kèm thư mục, 123 trang PDF. Giữ nguyên `full_book.md`, các batch Marker, PDF và file mẫu cũ.

## File dùng cho bước tiếp theo

- **`chunks/book.chunks.json`**: danh sách chung gồm **355 chunk**, `chunkIndex` liên tục **0–354**. Dùng file này để nhập toàn bộ quyển vào **một** tài liệu nguồn.

### Thay đổi so với bản 376 chunk ban đầu

Bản đầu có 376 chunk và chỉ embedding `chunkText`. Bản hiện tại thêm:

- **`embeddingText`** cho mỗi chunk: đường dẫn ngữ cảnh `Toán 9, tập một > Chương … > Bài N. … > mục > tiêu đề` cộng nội dung đã bỏ liên kết ảnh, HTML và kẻ bảng. `chunkText` giữ nguyên để hiển thị, trích dẫn và truy ngược `sourceRanges`. Runner cần embedding `embeddingText` thay cho `chunkText`.
- **Tách định nghĩa/định lí/tính chất** (`contentType: definition`, 9 chunk) khỏi hoạt động HĐ dẫn dắt đứng trước, ví dụ định nghĩa căn bậc ba không còn nằm sau bảng thể tích hình lập phương.
- **Bảng giải thích thuật ngữ** tách thành **26 chunk**, mỗi thuật ngữ một chunk (`glossary`), thay vì một chunk 2.430 kí tự.
- **Gộp câu bài tập ngắn** (< 200 kí tự) liên tiếp thành nhóm tối đa 800 kí tự, ví dụ `Bài tập 2.1–2.3`: số chunk `exercise` từ 169 xuống 114.

Các quy tắc nằm trong `book_config.py` (`EMBEDDING_LABEL`, `DEFINITION_PATTERN`, `GLOSSARY_UNITS`, `SHORT_EXERCISE_CHARS`). Hiệu đính OCR (`full_book.corrected.md`, `corrections.json`) không đổi. Vì ranh giới chunk đã đổi, dữ liệu trong DB nạp từ bản 376 chunk phải được nạp lại với `index_version` mới.
- **`chunks/bai-01.chunks.json` … `chunks/bai-17.chunks.json`**: nội dung từng bài để đọc/kiểm tra. Bài 1 nay có cả phần cuối bài trên trang in 9–10, vượt phạm vi mẫu cũ.
- Các file `chuong-*.chunks.json`: mở đầu chương, luyện tập chung, bài tập cuối chương, đọc thêm.
- `trai-nghiem-01.chunks.json`, `trai-nghiem-02.chunks.json`, `bang-giai-thich-thuat-ngu.chunks.json`: nội dung bổ sung của sách.
- **`full_book.corrected.md`**: Markdown đã hiệu đính, cùng số dòng với bản Marker để dễ đối chiếu. Vẫn giữ mốc trang/chân trang để truy vết; các phần này đã được loại khỏi chunk.
- **`corrections.json`**: nhật ký từng lần thay thế, trang PDF, dòng, trước/sau và loại sửa.
- **`validation-report.json`**: thống kê, các kiểm tra cấu trúc và danh mục 39 file nội dung.

Không nhập đồng thời file tổng và các file bài/chương: nội dung sẽ bị lặp. `chunkIndex` trong file bài/chương cũng là chỉ số toàn sách; `lessonChunkIndex` đếm lại từ 0 trong từng file. Vì vậy runner yêu cầu chỉ số liên tục từ 0 phải đọc **file tổng**.

## Cách chia và truy vết

Giữ các trường của mẫu: `chunkIndex`, `pageNumber`, `pageEndNumber`, `printedPageNumbers`, `title`, `headingPath`, `chunkText`, `sourceRanges`, `imageRefs`.

Chia theo đơn vị nội dung: khái niệm/định nghĩa, ví dụ **kèm lời giải**, luyện tập, vận dụng, câu bài tập, thảo luận. Ví dụ ngắn có thể đi cùng luyện tập ngay sau nó. Phần tiếp nối qua trang được ghép; bảng và công thức không bị cắt giữa chừng. Bảy chunk đầu Bài 1 giữ ranh giới và nội dung của mẫu, chỉ khác chuẩn hoá dấu đầu dòng, căn bảng và đường dẫn ảnh.

- `pageNumber` / `pageEndNumber`: số trang trong PDF, đếm từ **1**.
- `ocrPageId`: chỉ số trang Marker, đếm từ **0**.
- `printedPageNumbers`: số in trên sách. Trong phần nội dung của bản PDF này, bằng số trang PDF **trừ 2**.
- `sourceRanges`: dòng bắt đầu/kết thúc, **đếm từ 1 và gồm cả hai đầu**, trong `full_book.corrected.md`. Hiệu đính giữ nguyên số dòng nên cùng vị trí cũng tra được ở `full_book.md`.
- `imageRefs` và liên kết ảnh trong `chunkText`: tính tương đối từ thư mục **`chunks/`**. Giữ các thư mục `batch_*` khi chuyển dữ liệu.
- `contentType`: phân biệt kiến thức, ví dụ, bài tập, tranh luận… Đặc biệt, `discussion` có thể chứa **phát biểu sai có chủ ý của nhân vật**, kèm câu hỏi đánh giá; không coi phát biểu đó là định lí hoặc đáp án đúng.
- `contextChunkIndexes`: các chunk ngữ cảnh cần lấy thêm, ví dụ bài toán mở đầu khi một mục Vận dụng chỉ dẫn ngược về đầu bài. Chỉ số này luôn thuộc cùng đơn vị nội dung.

Phạm vi chunk bao gồm toàn bộ nội dung học tập trên trang PDF **7–119 và 121**. Loại bìa, lời nói đầu, mục lục, bảng tra cứu theo số trang (PDF 120), thông tin xuất bản/bìa sau và chân trang. Bảng **giải thích thuật ngữ** vẫn được giữ.

## Hiệu đính và mức độ rà soát

Nhật ký hiện có **468 thao tác sửa tại dòng**, gồm 146 sửa chính tả/thuật ngữ, 43 thao tác sửa theo PDF đã xem, 3 phục hồi nhãn và 276 chuẩn hoá định dạng. Có **490 lần thay thế** tính cả các cụm lặp trên cùng một dòng; con số này **không phải 490 lỗi kiến thức**.

Các sửa công thức đáng chú ý: phạm vi dấu căn ở Bài 7–9, hệ thức khai căn một thương, mẫu `√x − 1` / `√x + 1`, bảng phím bấm giải hệ và tính lượng giác. Phục hồi nhãn Tranh luận/Thử thách nhỏ bị Marker biến thành ảnh rỗng. Phím máy tính được chép thành `[sin]`, `[SHIFT]`, `[=]`, `[°′″]`… thay vì các công thức sai do OCR.

**Chưa đối chiếu toàn bộ từng dòng của 123 trang PDF.** `pdfComparisonPages` ghi những trang đã xem phần nghi lỗi, không phải chứng nhận đã soát hết mỗi trang. Các sửa `spelling` là chuẩn hoá cụm từ, không được gắn nhãn đã kiểm chứng trực quan cho từng lần xuất hiện. Những đoạn chưa được xác nhận vẫn giữ nội dung OCR và toàn bộ đầu ra có `reviewStatus: NEEDS_FULL_SOURCE_REVIEW`. `demoOnly: true` giữ trạng thái thử nghiệm như mẫu; không đồng nghĩa đây là nội dung tự soạn. Các cờ này không ngăn việc thử embedding local và không thay thế quy trình duyệt học liệu của LUMI (`DBR-05`).

Ảnh chỉ được giữ dưới dạng liên kết, **chưa được mô tả hoặc embedding ảnh**. Text embedding sẽ không tự đọc hình học, đồ thị hay lời thoại chỉ có trong ảnh. Kiểm tra cân bằng LaTeX/đường dẫn không xác nhận tính đúng toán học hoặc chất lượng render của mọi công thức.

## Khi embedding vào DB sau này

Đọc `chunks/book.chunks.json`, duyệt mảng `chunks`. Các trường tương ứng hiện có:

| JSON | Lưu trữ hiện tại |
| --- | --- |
| `chunkIndex` | `pdf_chunks.chunk_index` |
| `pageNumber` | `pdf_chunks.page_number` — trang PDF, không phải trang in |
| `chunkText` | `pdf_chunks.chunk_text` |
| Vector do model trả về | `pdf_chunks.embedding`, hiện là `vector(768)` |
| Metadata nguồn và chunk | Giữ cùng tài liệu nguồn để tra trang in, hình ảnh, bài/chương và trạng thái rà soát |

Để embedding có ngữ cảnh, có thể ghép `bookName`, `headingPath`, `title` với `chunkText` làm đầu vào model. Khi truy hồi, lấy thêm các `contextChunkIndexes` cần thiết. Đây là gợi ý cho bước tích hợp; **chưa thay đổi cách embedding của backend**.

**Nạp vào DB:** bật `lumi.ai.preview-chunks=true` khi chạy backend. `BookChunksPreviewRunner` đọc `dev-data/rag/<sách>/chunks/book.chunks.json` cho từng sách trong `lumi.ai.ingestion.books` (mặc định `toan-9-tap-1,toan-9-tap-2,lich-su-8,lich-su-9`); đường dẫn file là `file_object_key`, nên mỗi sách là một tài liệu riêng. Runner embedding `embeddingText` (bắt buộc có) và lưu `chunkText` để hiển thị. Chunk ghi với `index_version = PdfChunkRepository.INDEX_VERSION` (hiện là **2**); chatbot chỉ truy hồi đúng phiên bản này, nên chunk phiên bản 1 (bản 376 chunk, embedding `chunkText`) còn trong DB nhưng không được dùng. Tài liệu chỉ mở lại cho chatbot khi đủ embedding phiên bản 2. Bước chuẩn bị dữ liệu (`prepare_book.py`) **không gọi model, không sinh vector và không ghi DB**.

## Tái tạo và kiểm tra offline

Chạy từ thư mục `lumi-api`, dùng Python **3.10+**, chỉ cần thư viện chuẩn:

```powershell
python dev-data/rag/prepare_book.py toan-9-tap-1
python dev-data/rag/prepare_book.py toan-9-tap-1 --validate
```

`prepare_book.py` là bộ xử lý dùng chung cho mọi cuốn; mọi thứ riêng của Tập một (danh mục hiệu đính, mốc dòng `UNITS`, độ lệch trang in, nhãn phục hồi, hồi quy) nằm trong `book_config.py`. Bộ dùng chung tái tạo **đúng từng byte** `full_book.corrected.md`, `corrections.json` và cả 40 file chunk so với `prepare_chunks.py` cũ. `prepare_chunks.py` và `validate_chunks.py` cũ được giữ lại để tham khảo nhưng không còn chạy được: chúng cần thư mục `sach-mau` và PDF không còn trong repo, và so checksum theo byte nên hỏng khi git đổi xuống dòng sang CRLF. Bộ dùng chung tính checksum trên nội dung đã quy về LF, và bỏ qua checksum PDF (ghi rõ trong báo cáo) khi PDF không có trong thư mục.

Nếu thay bản OCR/PDF, phải rà lại các anchor thay vì bỏ qua kiểm tra checksum. Muốn bổ sung hiệu đính, sửa danh mục trong `book_config.py` rồi tái tạo; không sửa tay các file chunk vì lần tái tạo tiếp theo sẽ ghi lại chúng.

Kiểm tra đã chạy thành công (trước khi thêm embeddingText và các quy tắc tách/gộp mới): checksum, 123 mốc trang liên tục, đủ 17 bài, độ phủ toàn bộ dòng nội dung đã chọn, chỉ số toàn sách, khớp file tổng/file con, truy ngược đúng văn bản từ `sourceRanges`, 209 tệp ảnh được dẫn tới đều tồn tại, cân bằng dấu toán/cặp môi trường LaTeX, phát lại nhật ký hiệu đính và so sánh bảy chunk mẫu. Đây là kiểm tra dữ liệu offline, chưa phải kiểm thử gọi embedding hoặc nạp DB.
