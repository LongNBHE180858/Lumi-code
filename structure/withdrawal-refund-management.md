# Cấu trúc Withdrawal & Refund Management

## Phạm vi hiện tại

Giảng viên xem số dư ví, lịch sử giao dịch, thuế LUMI giữ để nộp thay, gửi và xem yêu cầu rút tiền tại `/instructor/wallet`; yêu cầu chỉ nhập số tiền và dùng tài khoản ngân hàng từ hồ sơ đã duyệt. Phụ huynh đã thanh toán xem và gửi yêu cầu hoàn tiền tại `/refund-requests`. Admin xem chi tiết yêu cầu rút có QR, duyệt hoặc từ chối và ghi mã giao dịch sau khi chuyển khoản thủ công tại `/admin/finance`. Trang quản trị này là một route với hai khung riêng: yêu cầu rút tiền và yêu cầu hoàn tiền. Admin đối soát thuế giảng viên tại route riêng `/admin/tax-remittances`.

## Backend

```text
lumi-api/src/main/java/com/lumi/
├─ web/rest/
│  └─ FinanceResource.java                       [CHÍNH] API /api/finance cho giảng viên, phụ huynh và admin
├─ service/
│  ├─ finance/
│  │  ├─ FinanceService.java                     [CHÍNH] Ghi nhận ví, giữ/giải phóng tiền, rút tiền và hoàn tiền
│  │  └─ FinanceDTOs.java                       Request/response riêng cho API tài chính
│  └─ payment/impl/
│     └─ SePayWebhookProcessorImpl.java         Gọi ghi nhận doanh thu ví khi thanh toán thành công
├─ repository/
│  ├─ InstructorWalletRepository.java            Tìm và khóa ví khi cập nhật số dư
│  ├─ WalletTransactionRepository.java           Lịch sử ví, kiểm tra giao dịch đã ghi và doanh thu đơn
│  ├─ PayoutRequestRepository.java               Danh sách, khóa đơn rút và kiểm tra giới hạn mỗi ngày
│  ├─ RefundRepository.java                      Danh sách, khóa đơn hoàn và kiểm tra yêu cầu trùng
│  ├─ CourseOrderRepository.java                 Khóa đơn COURSE khi gửi/duyệt/hoàn tất yêu cầu; loại đơn Premium khỏi luồng hoàn
│  ├─ PaymentRepository.java                     Tìm khoản thanh toán thành công, doanh thu chưa ghi ví
│  ├─ CourseEnrollmentRepository.java            Tìm quyền học để thu hồi sau khi duyệt hoàn
│  ├─ UserRepository.java                        Xác định tài khoản thực hiện yêu cầu hoặc duyệt
│  └─ AuditLogRepository.java                    Ghi nhật ký quyết định và hoàn tất chuyển khoản
├─ domain/
│  ├─ InstructorWallet.java                      [JHipster có sẵn] Tiền chờ và tiền có thể rút
│  ├─ WalletTransaction.java                     [JHipster có sẵn] Bút toán ví
│  ├─ PayoutRequest.java                         [JHipster có sẵn] Yêu cầu rút và thông tin chuyển khoản
│  ├─ Refund.java                                [JHipster có sẵn] Yêu cầu hoàn, kết quả xử lý và quyền học
│  └─ CourseOrder.java                           Snapshot doanh thu và lịch sử nộp thay thuế
└─ config/
   └─ SecurityConfiguration.java                 Chặn API CRUD JHipster tài chính cũ

lumi-api/src/main/resources/config/liquibase/
├─ changelog/
│  ├─ 20261012230456_added_entity_Refund.xml           Tạo bảng refunds
│  ├─ 20261012230457_added_entity_InstructorWallet.xml Tạo bảng instructor_wallets
│  ├─ 20261012230458_added_entity_WalletTransaction.xml Tạo bảng wallet_transactions
│  ├─ 20261012230459_added_entity_PayoutRequest.xml    Tạo bảng payout_requests
│  └─ 20261211010000_order_tax_remittance.xml          Thêm cột JSON đối soát thuế vào orders
└─ master.xml                                           Include các changeset có sẵn

lumi-api/lumi.jdl                                      Mô tả bốn entity tài chính có sẵn
lumi.jdl                                               Bản JDL đồng bộ ở gốc workspace

lumi-api/src/test/java/com/lumi/
├─ service/finance/FinanceServiceTest.java       Kiểm tra ghi ví, rút, hoàn, phân trang admin và tương thích lý do cũ
└─ web/rest/FinanceResourceIT.java               Kiểm tra phân quyền, API phân trang trên DB thử nghiệm
```

## Frontend

```text
lumi-webapp/src/main/webapp/app/
├─ modules/finance/
│  ├─ instructor-finance.tsx                     [CHÍNH] Ví, giao dịch, form rút và danh sách yêu cầu
│  ├─ parent-refunds.tsx                         [CHÍNH] Form hoàn tiền và danh sách yêu cầu của phụ huynh
│  ├─ admin-finance.tsx                          [CHÍNH] Một trang với hai khung rút/hoàn tiền, duyệt/từ chối, xác nhận chuyển khoản
│  ├─ admin-tax-remittances.tsx                  Đối soát thuế giảng viên và ghi nhận chứng từ admin
│  ├─ admin-finance-pagination.tsx               Bộ nút phân trang dùng cho cả hai khung quản trị
│  ├─ admin-finance-dialog.tsx                   Hộp thoại duyệt, nhập lý do từ chối và mã chuyển khoản
│  ├─ admin-finance.spec.tsx                     Kiểm tra hai danh sách quản trị chuyển trang độc lập
│  ├─ bank-selector.tsx                          Tìm và chọn ngân hàng nhận tiền cho hai biểu mẫu
│  ├─ banks.ts                                   Danh sách VietQR và ngân hàng dự phòng
│  ├─ bank-selector.spec.tsx                     Kiểm tra tìm kiếm và chọn ngân hàng
│  ├─ parent-refunds.spec.tsx                    Kiểm tra gửi yêu cầu với mã ngân hàng đã chọn
│  ├─ finance-api.ts                             Kiểu dữ liệu, lời gọi /api/finance và nhãn hiển thị
│  └─ finance.scss                              Kiểu dáng trang tài chính và hai khung admin
├─ modules/course-purchase/
│  └─ course-payment.tsx                        Liên kết từ đơn đã thanh toán tới form hoàn tiền
├─ modules/instructor/
│  └─ index.tsx                                 Route /instructor/wallet
├─ modules/administration/
│  ├─ index.tsx                                 Route /admin/finance
│  └─ layout/admin-sidebar.tsx                  Liên kết rút tiền và hoàn tiền cho admin
├─ shared/layout/menus/
│  └─ account.tsx                               Liên kết ví giảng viên và yêu cầu hoàn tiền
└─ routes.tsx                                   Route /refund-requests cho ROLE_PARENT
```

Luồng rút tiền: `instructor-finance.tsx` → `finance-api.ts` → `FinanceResource` → `FinanceService` → `InstructorWalletRepository`/`PayoutRequestRepository`/`WalletTransactionRepository` → các bảng ví và rút tiền. Luồng hoàn tiền: `course-payment.tsx` → `parent-refunds.tsx` → `finance-api.ts` → `FinanceResource` → `FinanceService` → `CourseOrderRepository`/`RefundRepository`/`PaymentRepository`/`CourseEnrollmentRepository` → yêu cầu hoàn, thanh toán và quyền học. Admin dùng các endpoint `/api/finance/admin/...` trong cùng `FinanceResource` để duyệt hoặc từ chối, rồi ghi mã giao dịch sau khi chuyển khoản; các thao tác được ghi vào `AuditLogRepository`.

## API và quy tắc

| Vai trò | Thao tác | Endpoint |
| --- | --- | --- |
| Giảng viên | Xem số dư và giao dịch ví | `GET /api/finance/wallet`, `GET /api/finance/wallet/transactions` |
| Giảng viên | Xem thuế đã giữ và chứng từ nộp thay | `GET /api/finance/wallet/taxes` |
| Giảng viên | Xem và gửi yêu cầu rút tiền | `GET /api/finance/payouts/my`, `POST /api/finance/payouts` |
| Phụ huynh | Xem và gửi yêu cầu hoàn tiền | `GET /api/finance/refunds/my`, `POST /api/finance/refunds` |
| Admin | Xem và xử lý yêu cầu rút | `GET /api/finance/admin/payouts?page=0&size=10`, `POST /api/finance/admin/payouts/{id}/decision`, `POST /api/finance/admin/payouts/{id}/complete` |
| Admin | Xem và xử lý yêu cầu hoàn | `GET /api/finance/admin/refunds?page=0&size=10`, `POST /api/finance/admin/refunds/{id}/decision`, `POST /api/finance/admin/refunds/{id}/complete` |
| Admin | Đối soát và ghi nhận nộp thay thuế | `GET /api/finance/admin/taxes?page=0&size=10`, `POST /api/finance/admin/taxes/{orderId}/remittance` |

Doanh thu đơn COURSE mới được tính phí LUMI trên số phụ huynh trả; phí này đã gồm VAT 8%. Thuế giảng viên được giữ riêng để nộp thay và phần còn lại được ghi vào ví. Tỷ lệ LUMI trong `settings` mặc định 20%, giới hạn 93% với mức thuế hiện tại; tỷ lệ và số tiền được lưu trên đơn khi tạo, nên đơn cũ không bị tính lại. Tiền giảng viên được giữ 7 ngày trước khi có thể rút; yêu cầu hoàn đang chờ hoặc đã duyệt ngăn giải phóng phần tiền của đơn đó. Mỗi yêu cầu rút từ 50.000 đến 10.000.000 VND, không vượt số dư khả dụng; mỗi giảng viên gửi tối đa một yêu cầu mỗi ngày.

Chỉ phụ huynh đứng tên đơn được gửi yêu cầu hoàn trước mốc 7 ngày từ lúc thanh toán thành công; số tiền hoàn bằng 80% số tiền thực trả. Tạm chưa áp điều kiện đã học dưới 20% thời lượng. Học sinh giữ quyền học khi yêu cầu chờ duyệt; quyền học bị thu hồi lúc admin duyệt. Cả rút và hoàn tiền đều chuyển khoản thủ công, có mã giao dịch mới đánh dấu hoàn tất.

Trang thuế tự tính khoản phải nộp, đã nộp sau đối soát, còn thiếu và nộp thừa theo đơn. Admin chỉ ghi số tiền thực tế đã nộp hoặc đã được hoàn/bù trừ cùng ngày, mã giao dịch và chứng từ. Đơn còn trong 7 ngày có thể yêu cầu hoàn hoặc còn yêu cầu hoàn đang xử lý không được ghi nhận nộp thuế; nếu hoàn hoàn tất sớm thì số thuế sau hoàn được chốt để đối soát. Trường hợp nộp thừa được hiển thị và xử lý riêng, admin nhập số dương; backend lưu bút toán điều chỉnh trong lịch sử hiện có.

Hai khung trên trang quản trị được phân trang riêng ở máy chủ, mặc định 10 yêu cầu mỗi trang, sắp xếp theo thời điểm gửi và mã yêu cầu mới nhất trước. API nhận `page` bắt đầu từ 0 và `size` từ 1 đến 100, trả tổng số qua header `X-Total-Count`. Giao diện giữ trang đang xem trong hai tham số URL độc lập `payoutPage` và `refundPage` (bắt đầu từ 1); mỗi khung có nút trang đầu, trang trước, số trang, trang sau và trang cuối như trang Quản lý người dùng. Nút Làm mới và thao tác duyệt/chuyển khoản tải lại cả hai khung. Danh sách của giảng viên và phụ huynh hiện chưa phân trang.

## Schema và mã JHipster còn lại

Các bảng `instructor_wallets`, `wallet_transactions`, `payout_requests` và `refunds` cùng Liquibase changeset tạo bảng đã có sẵn. Nhóm chức năng này không thêm bảng, cột hay migration mới. Thông tin ngân hàng nhận hoàn tiền được lưu bằng JSON có phiên bản trong cột `refunds.reason` hiện có; lý do dạng văn bản cũ vẫn đọc được. Hai `lumi.jdl` và metadata `.jhipster` vẫn mô tả các entity có sẵn.

Các resource, service, DTO và màn CRUD JHipster cho ví, giao dịch ví, yêu cầu rút và hoàn tiền vẫn tồn tại trong mã. `SecurityConfiguration` chặn các endpoint CRUD cũ; menu và route entity tương ứng đã được gỡ khỏi giao diện. Luồng nghiệp vụ hiện dùng `FinanceResource`, `FinanceService` và `modules/finance/`.
