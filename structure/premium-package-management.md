# Cấu trúc Premium Package Management

## Phạm vi hiện tại

- Phụ huynh mua gói gia đình (`PARENT_FAMILY`, tối đa 4 người tính cả phụ huynh). Giảng viên mua gói cá nhân (`INSTRUCTOR_PERSONAL`). Loại `PARENT_PERSONAL` và `INSTRUCTOR_CLASS` đã ngừng bán: không tạo, sửa, bật bán hoặc mua mới; mã loại còn được đọc để giữ tương thích dữ liệu lịch sử.
- Danh mục gói đang bán là công khai nên học sinh vẫn xem được. Tài khoản chỉ có `ROLE_STUDENT`/`ROLE_USER` không có nút mua; FE hiển thị “Chỉ phụ huynh và giảng viên được mua” ngay cả khi thanh toán chưa sẵn sàng. BE chỉ cho `ROLE_PARENT` hoặc `ROLE_INSTRUCTOR` tạo đơn và trả `403` cho học sinh.
- Thanh toán thật một lần bằng chuyển khoản QR qua SePay; không tự động gia hạn. Hệ thống chặn đơn mới nếu người mua có gói còn hạn hoặc đơn Premium đang chờ thanh toán.
- Khi thanh toán thành công, hệ thống lưu đơn, giao dịch, giá và thông tin gói tại thời điểm mua, cùng thời điểm bắt đầu/hết hạn. Giai đoạn này chưa cấp lượt AI, dung lượng hoặc gán học sinh cho gói gia đình. `entitlement_status=PENDING_SETUP` thể hiện phần lõi chưa kích hoạt.
- Đơn Premium đã thanh toán không có luồng yêu cầu hoàn tiền. Giao dịch sai tiền, trùng hoặc quá hạn được giữ để đối soát; không tự động cấp gói.
- Admin tạo gói ở trạng thái ngừng bán; có thể bật/ngừng bán và sửa gói. Sửa tạo bản ghi phiên bản mới cùng `package_key`, đánh dấu bản cũ `SUPERSEDED`; danh sách admin chỉ hiển thị bản hiện hành. Không có thao tác xóa gói.

## Backend

```text
lumi-api/src/main/java/com/lumi/
├─ web/rest/
│  ├─ AdminPremiumPackageResource.java      Danh sách, tạo, sửa và bật/ngừng bán gói
│  └─ PremiumOrderResource.java             Danh mục, đơn, QR, lịch sử người mua và đơn admin
├─ service/
│  ├─ AdminPremiumPackageService.java       Tạo và quản lý phiên bản gói
│  ├─ dto/
│  │  ├─ PremiumPackageDTO.java             Thông tin gói cho admin
│  │  ├─ PremiumPackageRequest.java         Dữ liệu tạo/sửa gói
│  │  ├─ PremiumPackageAvailabilityRequest.java Bật/ngừng bán
│  │  └─ PremiumPurchaseDTOs.java           Dữ liệu danh mục, đơn, thanh toán và đối soát
│  └─ payment/
│     ├─ PremiumOrderService.java           Tạo đơn, chốt giá, chống trùng, kiểm tra SePay, đọc đơn
│     └─ impl/
│        ├─ SePayWebhookRoutingProcessor.java Điều phối webhook theo loại đơn
│        └─ PremiumSePayWebhookProcessor.java Xác nhận thanh toán Premium riêng
├─ repository/
│  ├─ SystemPlanRepository.java              Lưu và phân trang các phiên bản gói
│  ├─ PremiumPlanRepository.java             Tìm gói đang bán
│  ├─ PremiumOrderRepository.java            Tạo, tìm và khóa đơn Premium
│  └─ PremiumWebhookEventRepository.java     Tra cứu giao dịch Premium cần đối soát
└─ domain/
   ├─ SystemPlan.java                      Định nghĩa gói
   └─ CourseOrder.java                     Đơn COURSE hoặc PREMIUM; student tùy chọn
```

Luồng Premium: `PremiumOrderResource` → `PremiumOrderService` → `system_plans/orders` → `SePayQrServiceImpl` → webhook SePay → `SePayWebhookRoutingProcessor` → `PremiumSePayWebhookProcessor` → `payments` và cập nhật `orders`. Bộ xử lý COURSE trước đây giữ nguyên; nhánh Premium không tạo `course_enrollments` và không ghi ví giảng viên.

## Frontend

```text
lumi-webapp/src/main/webapp/app/
├─ modules/premium-purchase/
│  ├─ premium-plans.tsx                    Thẻ chọn gói và xác nhận trước khi thanh toán
│  ├─ premium-payment.tsx                  QR, hướng dẫn chuyển khoản và theo dõi trạng thái
│  ├─ my-premium.tsx                       Gói hiện tại và lịch sử đơn của người mua
│  ├─ premium-api.ts                       Kiểu dữ liệu và lời gọi API
│  └─ premium-purchase.scss                Màu xanh/xanh đậm cùng hệ giao diện admin
├─ modules/administration/premium-packages/
│  ├─ admin-premium-management.tsx         Trang quản trị chung cho gói và đơn Premium
│  ├─ admin-premium-packages.tsx           Quản trị gói hiện có
│  ├─ premium-package-form.tsx             Form quản trị gói hiện có, giữ nguyên
│  ├─ admin-premium-orders.tsx             Đơn, mã giao dịch và lý do cần đối soát
│  ├─ admin-premium-pagination.tsx         Phân trang dùng chung cho danh sách gói và đơn
│  ├─ premium-packages-api.ts              Lời gọi API quản trị gói
│  └─ admin-premium-packages.scss          Giao diện bảng và phân trang admin Premium
├─ routes.tsx                              /premium, /premium/my, /premium/orders/:id/payment
└─ shared/layout/menus/account.tsx         Liên kết Gói Premium của tôi cho phụ huynh và giảng viên
```

Admin truy cập `/admin/premium-packages` để xem bảng gói và bảng đơn trên cùng một trang, dưới một mục sidebar Premium. URL cũ `/admin/premium-orders` chuyển đến phần đơn của trang chung. Trang `/premium` công khai: phụ huynh chỉ thấy gói gia đình, giảng viên chỉ thấy gói cá nhân của giảng viên; học sinh và khách có thể xem cả hai loại đang bán nhưng không thể tạo đơn bằng tài khoản học sinh. Khi thanh toán sẵn sàng, khách thấy liên kết đăng nhập, người mua hợp lệ thấy nút chọn gói. Trước khi tạo đơn, người mua xác nhận loại gói, thời hạn và số tiền. Trang thanh toán và Gói của tôi chỉ dành cho phụ huynh/giảng viên.

Form admin nhập tên, loại gói, giá VNĐ, thời hạn, dung lượng mỗi người, tổng lượt AI mỗi người trong kỳ và kỳ tính `DAY`/`MONTH`/`PACKAGE_TERM`; gói giảng viên còn yêu cầu số lớp tối đa. `features` được BE ghi `[]` khi lượt AI bằng 0, ngược lại ghi `["AI_REQUESTS"]`. Form/API admin hiện cho phép giá 0, nhưng danh mục công khai chỉ trả gói có giá nguyên dương, kể cả khi admin đã bật bán. Đây mới là thông tin gói và snapshot lúc mua, chưa có logic cấp hạn mức hoặc quyền lợi cho thành viên.

Hai danh sách admin dùng phân trang giống Quản lý người dùng: hiện phạm vi bản ghi, tối đa 5 số trang, nút trang đầu/trước/sau/cuối và ẩn phân trang khi chưa có dữ liệu. Mỗi danh sách lấy 10 bản ghi một trang và phân trang độc lập.

## API

| Endpoint                                                | Quyền                   | Hành vi                                                                                                                                            |
| ------------------------------------------------------- | ------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GET /api/admin/premium-packages`                     | Admin                    | Danh sách gói hiện hành có phân trang; ẩn bản `SUPERSEDED`                                                                                |
| `GET /api/admin/premium-packages/{id}`                | Admin                    | Chi tiết gói hiện hành                                                                                                                          |
| `POST /api/admin/premium-packages`                    | Admin                    | Tạo gói mới ở trạng thái `UNAVAILABLE`                                                                                                      |
| `PUT /api/admin/premium-packages/{id}`                | Admin                    | Tạo phiên bản mới, giữ `package_key`, chuyển bản trước sang `SUPERSEDED`                                                               |
| `PATCH /api/admin/premium-packages/{id}/availability` | Admin                    | Chuyển giữa `AVAILABLE` và `UNAVAILABLE`                                                                                                     |
| `GET /api/premium-packages`                           | Công khai               | Các loại gói đang bán và có giá nguyên dương; báo trạng thái cấu hình thanh toán                                                   |
| `POST /api/premium-orders`                            | Phụ huynh, giảng viên | Tạo đơn PENDING cho loại gói đúng vai trò bằng `planId` và `Idempotency-Key` UUID; hạn thanh toán 15 phút. Học sinh nhận `403` |
| `GET /api/premium-orders/my`                          | Phụ huynh, giảng viên | Lịch sử đơn của chính mình                                                                                                                   |
| `GET /api/premium-orders/{id}`                        | Chủ đơn               | Chi tiết và trạng thái đơn                                                                                                                    |
| `GET /api/premium-orders/{id}/payment-info`           | Chủ đơn               | QR, số tiền và nội dung chuyển khoản của đơn còn hạn                                                                                     |
| `GET /api/admin/premium-orders`                       | Admin                    | Danh sách đơn phân trang, mã giao dịch và lý do cần đối soát                                                                            |
| `POST /api/payments/sepay/webhook`                    | SePay                    | Xác thực chữ ký, đối chiếu đơn và ghi thanh toán; xử lý COURSE/PREMIUM riêng                                                          |

`paymentReady` của Premium chỉ đúng khi BE nhận đủ `SEPAY_QR_ENABLED=true`, `SEPAY_WEBHOOK_ENABLED=true`, `SEPAY_BANK_CODE`, `SEPAY_BANK_NAME`, `SEPAY_ACCOUNT_NUMBER`, `SEPAY_ACCOUNT_NAME` và `SEPAY_WEBHOOK_SECRET`. Nếu thiếu, danh mục vẫn xem được nhưng FE ẩn nút mua và BE từ chối tạo đơn với `503`. Luồng QR khóa học hiện chỉ kiểm tra cờ QR và bốn thông tin ngân hàng; vì vậy QR khóa học hoạt động chưa chứng minh webhook đã sẵn sàng cho Premium.

## Database và JHipster

- Trước hai changeset Premium, `orders` đã có `buyer_id`, `plan_id`, `plan_snapshot`, giá và thời hạn; `payments` đã có `order_id`, còn `orders.student_id` mang ràng buộc `NOT NULL`. Đây là trạng thái trước migration, không phải mô tả schema sau khi chạy đầy đủ `master.xml`.
- Changeset mới `20261124000000_premium_order_student_optional.xml` chỉ bỏ ràng buộc `NOT NULL` của `orders.student_id`. Không thêm bảng hoặc cột, không sửa changeset cũ. `master.xml` include changeset mới.
- Changeset `20261125000000_orders_student_by_type.xml` thêm CHECK constraint: đơn không phải Premium vẫn bắt buộc có `student_id`. Java Bean Validation áp dụng cùng điều kiện trước khi lưu; `lumi.jdl` và metadata JHipster chỉ mô tả quan hệ tùy chọn vì không biểu diễn được điều kiện theo `order_type`.
- `CourseOrder.java` chỉ bỏ ràng buộc `student` bắt buộc ở mapping vì cùng bảng `orders` lưu đơn Premium không gắn học sinh. `CourseOrderRepository.java` và `SePayWebhookProcessorImpl.java` không bị sửa; mã Premium dùng repository và processor riêng.
- Hai `lumi.jdl` và hai `.jhipster/CourseOrder.json` đồng bộ quan hệ `student` tùy chọn và `buyer`. Không chạy sinh lại JHipster.
- `plan_snapshot` giữ thông tin gói và hạn mức tại lúc mua; `pricing_snapshot` giữ giá VNĐ và chính sách không hoàn. Việc áp quyền lợi từ snapshot thuộc đợt hoàn thiện lõi sau này.

## Kiểm thử

- BE unit: tạo đơn gia đình không có student, chốt giá/snapshot, lọc gói lớp đã ngừng bán khỏi danh mục, chặn mua gói này, phân quyền vai trò và tách webhook Premium.
- BE integration với PostgreSQL Testcontainers: migration, điều kiện `student_id` theo loại đơn, quyền phụ huynh và giảng viên, học sinh tạo đơn nhận `403`, QR, webhook SePay có chữ ký, lưu payment và từ chối hoàn tiền Premium.
- FE unit: danh mục theo vai trò, học sinh chỉ xem và không có nút mua kể cả khi SePay chưa sẵn sàng, xác nhận mua, QR đúng/sai số tiền, gói của tôi, danh sách đơn admin và lời gọi API. Playwright hiện kiểm thử phần quản trị gói và phân trang; chưa có E2E chuyển khoản Premium.
- Chưa thực hiện chuyển khoản ngân hàng thật trong kiểm thử tự động. Việc này cần tài khoản ngân hàng và webhook SePay đã cấu hình tại môi trường chạy thực.
