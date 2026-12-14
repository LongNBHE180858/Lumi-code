package com.lumi.service.finance;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class FinanceDTOs {

    private FinanceDTOs() {}

    public record WalletView(BigDecimal pendingAmount, BigDecimal availableAmount, BigDecimal processingPayoutAmount) {}

    public record CursorPage<T>(List<T> items, String nextCursor) {}

    public record TransactionView(
        Long id,
        String type,
        BigDecimal amount,
        String status,
        String balanceBucket,
        Instant occurredAt,
        Long orderId
    ) {}

    public record TaxRecordView(
        Long orderId,
        String instructorLogin,
        Instant paidAt,
        BigDecimal paidAmount,
        BigDecimal platformFee,
        BigDecimal instructorBeforeTax,
        BigDecimal instructorVat,
        BigDecimal instructorPit,
        BigDecimal withheldTax,
        BigDecimal refundedTax,
        BigDecimal remainingTax,
        BigDecimal remittedTax,
        String remittanceStatus,
        Instant remittedAt,
        String remittanceReference,
        String remittanceDocument
    ) {}

    public record TaxRemittanceCreate(
        @NotNull BigDecimal amount,
        @NotNull Instant remittedAt,
        @NotBlank @Size(max = 255) String reference,
        @NotBlank @Size(max = 1000) String documentReference
    ) {}

    public record PayoutCreate(
        @NotNull @DecimalMin("50000") @DecimalMax("10000000") @Digits(integer = 10, fraction = 0) BigDecimal amount
    ) {}

    public record PayoutView(
        Long id,
        String instructorLogin,
        BigDecimal amount,
        String bankCode,
        String bankAccount,
        String accountHolderName,
        String status,
        Instant createdAt,
        Instant processedAt,
        String rejectionReason,
        String transferReference,
        String qrImageUrl,
        Instant bankVerifiedAt,
        String bankVerificationStatus
    ) {}

    public record RefundCreate(
        @NotNull Long orderId,
        @NotBlank String reason,
        @NotBlank @Size(max = 50) String bankCode,
        @NotBlank @Size(max = 100) String bankAccount,
        @NotBlank @Size(max = 255) String accountHolderName
    ) {}

    public record RefundEligibleOrderView(Long orderId, String courseTitle) {}

    public record RefundView(
        Long id,
        Long orderId,
        String buyerLogin,
        BigDecimal amount,
        String reason,
        String bankCode,
        String bankAccount,
        String accountHolderName,
        String status,
        Instant createdAt,
        Instant processedAt,
        String reviewNote,
        String refundReference,
        BigDecimal instructorReversal,
        BigDecimal platformFeeReversal,
        BigDecimal platformVatReversal,
        BigDecimal instructorTaxReversal
    ) {}

    public record Decision(@NotBlank String action, String reason) {}

    public record Transfer(@NotBlank @Size(max = 255) String reference) {}
}
