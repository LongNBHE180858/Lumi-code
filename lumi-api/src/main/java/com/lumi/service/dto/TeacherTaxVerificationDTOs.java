package com.lumi.service.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class TeacherTaxVerificationDTOs {

    private TeacherTaxVerificationDTOs() {}

    public record MyTaxVerificationView(
        Long id,
        String status,
        boolean hasExistingProfile,
        String maskedNationalId,
        String maskedTaxId,
        String bankCode,
        String bankName,
        String maskedBankAccount,
        String accountHolderName,
        String registeredFullName,
        boolean bankLookupEnabled,
        Instant consentAcceptedAt,
        String consentPolicyVersion,
        Instant submittedAt,
        Instant reviewedAt,
        Instant approvedAt,
        String rejectionReason
    ) {}

    public record UpsertTaxVerificationRequest(
        @NotBlank(message = "Số CCCD/Mã số thuế không được để trống")
        @Pattern(regexp = "^\\d{12}$", message = "Số CCCD/Mã số thuế phải gồm đúng 12 chữ số")
        String nationalId,

        @Pattern(regexp = "^$|^\\d{12}$", message = "Mã số thuế cá nhân phải gồm đúng 12 chữ số") String taxId,

        @NotBlank(message = "Vui lòng chọn ngân hàng") @Size(max = 50) String bankCode,

        @Size(max = 255) String bankName,

        @NotBlank(message = "Số tài khoản ngân hàng không được để trống")
        @Pattern(regexp = "^\\d{6,25}$", message = "Số tài khoản ngân hàng phải từ 6 đến 25 chữ số")
        String bankAccount,

        @NotBlank(message = "Tên chủ tài khoản không được để trống") @Size(max = 255) String accountHolderName,

        @NotNull(message = "Vui lòng xác nhận đồng ý cung cấp và xử lý dữ liệu")
        @AssertTrue(message = "Vui lòng xác nhận đồng ý cung cấp và xử lý dữ liệu theo Nghị định 13/2023/NĐ-CP")
        Boolean consentAccepted,

        @Size(max = 50) String policyVersion,

        @Size(max = 10) String otpCode
    ) {}

    public record BankLookupRequest(
        @NotBlank @Size(max = 50) String bankCode,
        @NotBlank @Pattern(regexp = "^\\d{6,25}$") String bankAccount
    ) {}

    public record BankLookupResponse(String accountHolderName, boolean verifiedViaProvider) {}

    public record RevealedTaxVerificationView(
        Long id,
        String nationalId,
        String taxId,
        String bankCode,
        String bankName,
        String bankAccount,
        String accountHolderName,
        String vietQrImageUrl,
        String taxPortalLookupUrl
    ) {}

    public record AdminTaxVerificationView(
        Long id,
        Long userId,
        String login,
        String fullName,
        String email,
        String phoneNumber,
        String status,
        String maskedNationalId,
        String maskedTaxId,
        String bankCode,
        String bankName,
        String maskedBankAccount,
        String accountHolderName,
        Instant consentAcceptedAt,
        String consentPolicyVersion,
        Instant submittedAt,
        Instant reviewedAt,
        Instant approvedAt,
        String reviewedByLogin,
        String rejectionReason
    ) {}

    public record RejectTaxVerificationRequest(
        @NotBlank(message = "Vui lòng nhập lý do từ chối")
        @Size(max = 2000, message = "Lý do từ chối không vượt quá 2000 ký tự")
        String reason
    ) {}
}
