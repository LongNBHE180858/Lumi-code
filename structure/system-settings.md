# Cấu trúc Cài đặt hệ thống

## Phạm vi

Admin chỉnh tỷ lệ hoa hồng LUMI và ba mức thuế cho đơn COURSE tại `/admin/settings`: GTGT giảng viên mặc định 5%, TNCN giảng viên 2%, VAT trong phí LUMI 8%. Mỗi mức hỗ trợ tối đa hai chữ số thập phân. Giới hạn phí LUMI bằng 100% trừ tổng thuế giảng viên; phần giảng viên trước thuế bằng 100% trừ phí LUMI. Đơn mới chốt tỷ lệ khi tạo. Đơn đang chờ thanh toán, đơn đã thanh toán và Premium giữ nguyên dữ liệu đã có.

## Giao diện và API

`lumi-webapp/src/main/webapp/app/modules/administration/settings/admin-settings.tsx` gọi `shared/util/course-commission-api.ts` để đọc cấu hình qua `GET /api/settings/course-commission`, lưu hoa hồng qua `PUT /api/settings/course-commission` và lưu thuế qua `PUT /api/settings/course-commission/tax-rates`. Trang học phí giảng viên `modules/instructor/course-builder/pricing/course-pricing.tsx` gọi cùng API GET để tính và hiển thị phân chia doanh thu.

## Backend và DB

`CourseCommissionResource` chỉ cho tài khoản đã đăng nhập đọc tỷ lệ và chỉ cho admin sửa. `CourseCommissionService` kiểm tra phạm vi, độ chính xác thập phân và đọc/ghi qua `SettingRepository`. `CourseOrderServiceImpl` dùng tỷ lệ hiện hành khi tạo đơn COURSE; số tiền và các mức thuế được chốt trong các trường và `pricing_snapshot` có sẵn của `orders`.

Changeset `20261211000000_settings.xml` tạo bảng `settings` dùng chung, gồm `id`, `setting_key` duy nhất, `setting_value` và `version`. Các khóa hiện dùng là `course.lumiCommissionPercent`, `course.instructorVatPercent`, `course.instructorPitPercent`, `course.lumiVatPercent`. Nếu chưa có bản ghi, service dùng tỷ lệ mặc định tương ứng. Thay đổi cấu hình thuế không cần migration mới.
