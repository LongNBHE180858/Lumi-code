# Cấu trúc Withdrawal & Refund Management

## Phạm vi hiện tại

Giảng viên xem `Tạm khóa`, `Có thể rút`, `Đang xử lý rút`, lịch sử giao dịch và thuế LUMI giữ để nộp thay tại `/instructor/wallet`. Khi rút, giảng viên chỉ nhập số tiền; ngân hàng, số tài khoản và chủ tài khoản được chụp từ hồ sơ thuế/ngân hàng đã được admin duyệt. Phụ huynh chọn đơn đủ điều kiện và gửi yêu cầu hoàn tại `/refund-requests`. Admin xử lý rút và hoàn thủ công ở `/admin/finance` qua hai khung riêng, mỗi khung có phân trang độc lập; đối soát thuế giảng viên ở `/admin/tax-remittances`.

## Backend

```text
lumi-api/src/main/java/com/lumi/
├─ web/rest/
│  └─ FinanceResource.java                       [CHÍNH] API /api/finance cho giảng viên, phụ huynh và admin
├─ service/
│  ├─ finance/
│  │  ├─ FinanceService.java                     [CHÍNH] Ghi nhận ví, giữ/giải phóng tiền, rút tiền và hoàn tiền
│  │  └─ FinanceDTOs.java                       Request/response riêng cho API tài chính
│  ├─ TeacherTaxVerificationService.java        Các trạng thái hồ sơ thuế/ngân hàng dùng để xét rút tiền
│  ├─ BankAccountLookupService.java             Tạo URL VietQR từ tài khoản trên yêu cầu rút
│  ├─ impl/TeacherTaxVerificationServiceImpl.java Duyệt/xác minh lại tài khoản theo luồng OTP
│  └─ payment/impl/
│     ├─ CourseOrderServiceImpl.java             Chốt tỷ lệ phí, thuế và tiền ví khi tạo đơn COURSE
│     └─ SePayWebhookProcessorImpl.java         Gọi ghi nhận doanh thu ví khi thanh toán thành công
├─ security/
│  └─ SensitiveDataCipher.java                   Giải mã tài khoản đã xác minh để chụp vào yêu cầu rút
├─ repository/
│  ├─ InstructorWalletRepository.java            Tìm và khóa ví khi cập nhật số dư
│  ├─ WalletTransactionRepository.java           Lịch sử ví, kiểm tra giao dịch đã ghi và doanh thu đơn
│  ├─ PayoutRequestRepository.java               Danh sách, khóa đơn rút và kiểm tra giới hạn mỗi ngày
│  ├─ RefundRepository.java                      Danh sách, khóa đơn hoàn và kiểm tra yêu cầu trùng
│  ├─ CourseOrderRepository.java                 Khóa đơn COURSE khi gửi/duyệt/hoàn tất yêu cầu; loại đơn Premium khỏi luồng hoàn
│  ├─ PaymentRepository.java                     Tìm khoản thanh toán thành công, doanh thu chưa ghi ví
│  ├─ CourseEnrollmentRepository.java            Đọc/khóa tiến độ dưới 20% và thu hồi quyền học sau khi duyệt hoàn
│  ├─ TeacherVerificationRepository.java         Tìm hồ sơ ngân hàng hiện hành, đối chiếu tài khoản yêu cầu rút
│  ├─ UserRepository.java                        Xác định tài khoản thực hiện yêu cầu hoặc duyệt
│  └─ AuditLogRepository.java                    Ghi nhật ký quyết định và hoàn tất chuyển khoản
├─ domain/
│  ├─ InstructorWallet.java                      [JHipster có sẵn] Tiền chờ và tiền có thể rút
│  ├─ WalletTransaction.java                     [JHipster có sẵn] Bút toán ví
│  ├─ PayoutRequest.java                         [JHipster có sẵn] Yêu cầu rút và thông tin chuyển khoản
│  ├─ Refund.java                                [JHipster có sẵn] Yêu cầu hoàn, kết quả xử lý và quyền học
│  ├─ TeacherVerification.java                   Trạng thái và thời điểm duyệt hồ sơ ngân hàng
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
├─ service/finance/FinanceServiceTest.java       Kiểm tra ghi ví, rút, hoàn, xác minh ngân hàng, thuế và tương thích lý do cũ
└─ web/rest/FinanceResourceIT.java               Kiểm tra phân quyền, API phân trang trên DB thử nghiệm
```

## Frontend

```text
lumi-webapp/src/main/webapp/app/
├─ modules/finance/
│  ├─ instructor-finance.tsx                     [CHÍNH] Ví, form rút và ba danh sách tự nối khi cuộn
│  ├─ instructor-finance.spec.tsx                Kiểm tra lọc, tìm kiếm và phân trang cursor của ví
│  ├─ parent-refunds.tsx                         [CHÍNH] Chọn đơn đủ điều kiện, form hoàn và lịch sử của phụ huynh
│  ├─ admin-finance.tsx                          [CHÍNH] Một trang với hai khung rút/hoàn tiền, duyệt/từ chối, xác nhận chuyển khoản
│  ├─ admin-tax-remittances.tsx                  Đối soát thuế, nộp thiếu và xử lý nộp thừa
│  ├─ admin-tax-remittances.spec.tsx             Kiểm tra form và điều kiện ghi nhận thuế
│  ├─ admin-finance-pagination.tsx               Bộ nút phân trang dùng cho cả hai khung quản trị
│  ├─ admin-finance-dialog.tsx                   Chi tiết rút có QR, sao chép thông tin, trạng thái xác minh; duyệt/từ chối/chuyển khoản
│  ├─ admin-finance.spec.tsx                     Kiểm tra phân trang admin, chi tiết rút và trạng thái xác minh
│  ├─ bank-selector.tsx                          Tìm và chọn ngân hàng nhận hoàn tiền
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

Luồng rút tiền: `instructor-finance.tsx` → `finance-api.ts` → `FinanceResource` → `FinanceService` → `TeacherVerificationRepository`/`InstructorWalletRepository`/`PayoutRequestRepository`/`WalletTransactionRepository`. `FinanceService` giải mã tài khoản đã duyệt khi tạo yêu cầu, giữ tiền khỏi số dư khả dụng và lưu bản chụp tài khoản vào `payout_requests`. Khi trả `PayoutView`, service đối chiếu hồ sơ ngân hàng hiện hành với bản chụp này, đưa `bankVerificationStatus`, `bankVerifiedAt` và URL VietQR cho hộp chi tiết admin. Không có khóa ngoại từ yêu cầu rút đến hồ sơ xác minh; nếu hồ sơ đã đổi và không còn khớp, API không thể xác nhận lại thời điểm duyệt lịch sử.

Luồng hoàn tiền: `course-payment.tsx` → `parent-refunds.tsx` → `finance-api.ts` → `FinanceResource` → `FinanceService` → `CourseOrderRepository`/`RefundRepository`/`PaymentRepository`/`CourseEnrollmentRepository`. Danh sách đơn đủ điều kiện và bước gửi đều kiểm tra hạn 7 ngày, `progress_percent` và yêu cầu hoàn trùng. Admin dùng `/api/finance/admin/...` để duyệt hoặc từ chối, sau khi chuyển khoản mới ghi mã giao dịch; các thao tác được ghi vào `AuditLogRepository`.

## API và quy tắc

| Vai trò | Thao tác | Endpoint |
| --- | --- | --- |
| Giảng viên | Xem số dư và giao dịch ví | `GET /api/finance/wallet`, `GET /api/finance/wallet/transactions` |
| Giảng viên | Xem thuế đã giữ và chứng từ nộp thay | `GET /api/finance/wallet/taxes` |
| Giảng viên | Xem và gửi yêu cầu rút tiền | `GET /api/finance/payouts/my`, `POST /api/finance/payouts` |
| Phụ huynh | Xem đơn đủ điều kiện, lịch sử và gửi yêu cầu hoàn | `GET /api/finance/refunds/eligible-orders`, `GET /api/finance/refunds/my`, `POST /api/finance/refunds` |
| Admin | Xem và xử lý yêu cầu rút | `GET /api/finance/admin/payouts?page=0&size=10`, `POST /api/finance/admin/payouts/{id}/decision`, `POST /api/finance/admin/payouts/{id}/complete` |
| Admin | Xem và xử lý yêu cầu hoàn | `GET /api/finance/admin/refunds?page=0&size=10`, `POST /api/finance/admin/refunds/{id}/decision`, `POST /api/finance/admin/refunds/{id}/complete` |
| Admin | Đối soát và ghi nhận nộp thay thuế | `GET /api/finance/admin/taxes?page=0&size=10`, `POST /api/finance/admin/taxes/{orderId}/remittance` |

Doanh thu đơn COURSE mới được tính phí LUMI trên số phụ huynh trả; phí công bố đã gồm VAT, mặc định 8% VAT trong phí. Thuế GTGT/TNCN giảng viên mặc định 5%/2% được giữ riêng để LUMI nộp thay; phần sau khấu trừ ghi nhận vào ví. Admin chỉnh các tỷ lệ qua `settings` (xem `structure/system-settings.md`); phí LUMI mặc định 20% và tối đa bằng 100% trừ tổng hai mức thuế giảng viên, tức 93% với mức mặc định. `CourseOrderServiceImpl` chốt tỷ lệ, số tiền và `pricing_snapshot` khi tạo đơn COURSE, không tính lại đơn cũ. Tiền giảng viên ở `Tạm khóa` trong 7 ngày trước khi thành `Có thể rút`; yêu cầu hoàn đang chờ hoặc đã duyệt ngăn giải phóng phần tiền của đơn đó.

Giảng viên chỉ gửi yêu cầu rút khi hồ sơ thuế/ngân hàng mới nhất ở trạng thái `APPROVED`, có tài khoản hợp lệ. Mỗi yêu cầu từ 50.000 đến 10.000.000 VND, không vượt số dư khả dụng và tối đa một yêu cầu mỗi ngày theo ngày Việt Nam. Khi gửi, số tiền chuyển sang `Đang xử lý rút`; nếu admin từ chối thì hoàn lại số dư khả dụng. Duyệt chuyển `PENDING → APPROVED` nhưng chưa ghi đã chuyển; admin dùng QR hoặc thông tin sao chép, chuyển khoản thủ công, nhập mã giao dịch không trùng lệnh rút đã hoàn tất rồi chuyển `APPROVED → COMPLETED`.

Popup rút tiền đối chiếu đúng ngân hàng, số tài khoản và chủ tài khoản đã lưu trên yêu cầu với hồ sơ hiện hành: `APPROVED` trước lúc gửi thì hiện ngày xác minh; `PENDING` cùng tài khoản thì hiện `Chưa xác minh` màu vàng; không đối chiếu được thì hiện `Không xác minh` màu đỏ. Nhãn này là thông tin đối chiếu khi xem, không đổi tài khoản đã chụp trên yêu cầu hoặc tự thay đổi trạng thái rút tiền.

Chỉ phụ huynh đứng tên đơn COURSE đã thanh toán được yêu cầu hoàn trước đúng mốc 7 ngày từ lúc thanh toán thành công, khi `course_enrollments.progress_percent` của học sinh nhỏ hơn 20%. Thiếu bản ghi hoặc thiếu tiến độ, đúng 20% trở lên đều không đủ điều kiện. Số tiền hoàn bằng 80% số tiền thực trả; phụ huynh chọn đơn bằng ba số cuối mã đơn cùng tên khóa học và nhập lý do, ngân hàng, số tài khoản, tên chủ tài khoản. Học sinh giữ quyền học lúc yêu cầu `PENDING`; khi admin duyệt, hệ thống thu hồi quyền học, đảo doanh thu ví giảng viên và đối soát phần phí/thuế đã chốt. Sau khi chuyển khoản thủ công, admin nhập mã giao dịch để đánh dấu `COMPLETED` và cập nhật đơn thành `REFUNDED`. Ngân hàng nhận hoàn tiền lấy từ danh sách tìm kiếm VietQR, có dữ liệu dự phòng.

Trang thuế tự tính khoản đã giữ, phần thuế đảo khi hoàn, số phải nộp còn lại, số đã nộp, còn thiếu hoặc nộp thừa theo đơn. Admin nhập số tiền giao dịch thực tế, ngày nộp/xử lý, mã giao dịch và mã hoặc liên kết chứng từ; tất cả trường này bắt buộc ở FE. Ngày không được trước thời điểm đơn thanh toán hoặc tạo đơn (lấy mốc muộn hơn), cũng không được ở tương lai. Đơn còn trong 7 ngày có thể yêu cầu hoàn hoặc còn yêu cầu hoàn đang xử lý không được ghi nhận nộp thuế; nếu hoàn hoàn tất sớm thì số thuế sau hoàn được chốt để đối soát. Khi xử lý nộp thừa, admin nhập số dương, FE gửi giá trị âm cho API để điều chỉnh tổng đã nộp; backend lưu cùng lịch sử JSON trong `orders.tax_remittance_data`, không yêu cầu admin tự tính chênh lệch.

Hai khung trên trang quản trị được phân trang riêng ở máy chủ, mặc định 10 yêu cầu mỗi trang, sắp xếp theo thời điểm gửi và mã yêu cầu mới nhất trước. API nhận `page` bắt đầu từ 0 và `size` từ 1 đến 100, trả tổng số qua header `X-Total-Count`. Giao diện giữ trang đang xem trong hai tham số URL độc lập `payoutPage` và `refundPage` (bắt đầu từ 1); mỗi khung có nút trang đầu, trang trước, số trang, trang sau và trang cuối như trang Quản lý người dùng. Nút Làm mới và thao tác duyệt/chuyển khoản tải lại cả hai khung.

Tại `/instructor/wallet`, lịch sử rút, thuế theo đơn và giao dịch ví dùng cursor dựa trên ID, mỗi lần API lấy tối đa 10 bản ghi và trả `items`/`nextCursor`. Giao diện tự tải trang kế tiếp khi cuộn gần cuối từng danh sách; không có nút chuyển trang. Lịch sử rút lọc theo trạng thái; thuế tìm theo mã đơn; giao dịch ví tìm theo mã giao dịch hoặc mã đơn và lọc theo loại, khoản `Tạm khóa`/`Có thể rút`. Tổng `Đang xử lý rút` được tính độc lập với số dòng đã tải. Lịch sử hoàn của phụ huynh hiện vẫn tải toàn bộ, chưa phân trang.

## Schema và mã JHipster còn lại

Các bảng `instructor_wallets`, `wallet_transactions`, `payout_requests`, `refunds` và changeset tạo chúng đã có sẵn trước luồng nghiệp vụ này. Rút/hoàn tiền không tạo thêm bảng hoặc cột; thông tin ngân hàng nhận hoàn và phần đối soát được lưu dạng JSON có phiên bản trong `refunds.reason`, vẫn đọc được lý do văn bản cũ. Cấu hình tỷ lệ dùng bảng `settings` chung được tạo ở `20261211000000_settings.xml` (xem `structure/system-settings.md`); lịch sử nộp thay thuế dùng cột `orders.tax_remittance_data` được thêm ở `20261211010000_order_tax_remittance.xml`. Hai `lumi.jdl` và metadata `.jhipster` vẫn mô tả các entity tài chính có sẵn.

Các resource, service, DTO và màn CRUD JHipster cho ví, giao dịch ví, yêu cầu rút và hoàn tiền vẫn tồn tại trong mã. `SecurityConfiguration` chặn các endpoint CRUD cũ; menu và route entity tương ứng đã được gỡ khỏi giao diện. Luồng nghiệp vụ hiện dùng `FinanceResource`, `FinanceService` và `modules/finance/`.
