# Huấn luyện `Qwen3-8B` QLoRA Phân tích Điểm mạnh / Yếu & Unified Multi-LoRA Server

Bộ công cụ này xây dựng trọn quy trình **Tạo Dataset chuẩn SGK -> Fine-tune `Qwen3-8B` bằng QLoRA (Unsloth) -> Phục vụ đồng thời 2 tính năng AI trên 1 GPU / 1 URL duy nhất** cho nền tảng giáo dục **LUMI**:
- `"model": "qwen3-8b-lumi"` -> Adapter **Tóm tắt bài học 5 ý** (`LessonSummaryService`).
- `"model": "qwen3-8b-roadmap"` -> Adapter **Phân tích Điểm mạnh / Điểm yếu & Đề xuất Lộ trình** (`StudentRoadmapServiceImpl`).

---

## 1. Cấu trúc Thư mục

| File | Chức năng |
|---|---|
| `extract_sgk_curriculum.py` | Đọc trực tiếp `SgkCurriculumCatalog.java` để xuất cây chương trình Toán (Lớp 1–9) & Lịch sử (Lớp 4–9) kèm chuỗi tiên quyết ra `data/sgk_curriculum.json`. |
| `generate_roadmap_dataset.py` | Sinh `1.500` mẫu SFT (`1.350` train + `150` val) phủ đều 8 chân dung học sinh, khớp 100% công thức `50/35/15` + làm mượt Bayes ($m=5, C=0.5$) + gom cụm câu tương tự `0.8`. |
| `validate_and_evaluate.py` | Kiểm định 100% mẫu `.jsonl` không lỗi JSON / không bịa số `%` (`--check-dataset`) và bắn tập validation vào API để lấy bảng chỉ số thực nghiệm cho báo cáo đồ án (`--eval-endpoint`). |
| `qwen3_8b_roadmap_qlora_colab.ipynb` | Notebook chạy trên **Google Colab / Kaggle GPU T4 (16GB)** để train `lora_roadmap` (~60 MB) và chạy **Unified Multi-LoRA FastAPI + Cloudflare Tunnel**. |

---

## 2. Bước 1: Sinh & Kiểm định Dataset (Chạy tại thư mục `lumi-api`)

```powershell
# 1. Trích xuất cây danh mục SGK thực tế từ code Java
python dev-data/fine-tuning/roadmap/extract_sgk_curriculum.py

# 2a. Sinh ngay 1.500 mẫu ở chế độ Offline (mặc định, hoàn thành sau vài giây)
python dev-data/fine-tuning/roadmap/generate_roadmap_dataset.py --count 1500 --mode offline

# 2b. (Tùy chọn) Sinh ở chế độ Distillation qua Gemini API để biến tấu thêm văn phong
python dev-data/fine-tuning/roadmap/generate_roadmap_dataset.py --count 1500 --mode distill --api-key "<GEMINI_API_KEY>"

# 3. Kiểm định chất lượng JSON, độ dài stepReasons và độ khớp số học 50/35/15 + Bayes
python dev-data/fine-tuning/roadmap/validate_and_evaluate.py --check-dataset
```

Sau khi chạy xong, 2 file `roadmap_sft_train.jsonl` và `roadmap_sft_val.jsonl` sẽ nằm trong `dev-data/fine-tuning/roadmap/data/`.

---

## 3. Bước 2: Train QLoRA & Mở Multi-LoRA API trên Google Colab (T4 16GB)

1. Mở [Google Colab](https://colab.research.google.com/), chọn **Runtime -> Change runtime type -> T4 GPU** rồi upload `qwen3_8b_roadmap_qlora_colab.ipynb`.
2. Upload 2 file `roadmap_sft_train.jsonl` và `roadmap_sft_val.jsonl` vào thư mục `/content/` trên Colab.
3. *(Nếu bạn đã có bộ adapter tóm tắt bài học trước đó)*: Đặt thư mục adapter đó vào `/content/drive/MyDrive/LUMI_AI_Models/lora_summary` (nếu chưa đặt, server vẫn chạy an toàn và tự dùng Base `Qwen3-8B` cho tóm tắt).
4. Chạy tuần tự **Phần 1 -> Phần 4** để train (~25–35 phút cho 2 epochs) và lưu `lora_roadmap` vào Google Drive.
5. Chạy **Phần 5** để khởi động server Multi-LoRA + `cloudflared` và nhận đường link dạng `https://<xxxx>.trycloudflare.com/v1/`.

---

## 4. Bước 3: Kết nối vào Backend `lumi-api` & Chấm điểm Báo cáo

Chỉ cần truyền **1 URL duy nhất** qua biến môi trường khi chạy `lumi-api` (cả `LessonSummaryService` và `StudentRoadmapServiceImpl` sẽ tự động dùng chung URL này):

```powershell
$env:LUMI_AI_SUMMARY_BASE_URL = "https://<xxxx>.trycloudflare.com/v1/"
$env:LUMI_AI_SUMMARY_API_KEY = "lumi-local"
.\mvnw.cmd spring-boot:run
```

Để xuất bảng thống kê **JSON Valid Rate (%)**, **Step Alignment (%)**, **Numerical Faithfulness (%)** và **Latency (ms)** đưa vào báo cáo bảo vệ đồ án SEP460:

```powershell
python dev-data/fine-tuning/roadmap/validate_and_evaluate.py --eval-endpoint "https://<xxxx>.trycloudflare.com/v1/" --api-key "lumi-local" --model "qwen3-8b-roadmap"
```
