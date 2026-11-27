package com.lumi.service.dto;

import com.lumi.domain.enumeration.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;

public final class PremiumPurchaseDTOs {

    private PremiumPurchaseDTOs() {}

    public record PlanView(
        Long id,
        String name,
        String packageType,
        BigDecimal price,
        Integer durationDays,
        Integer coveredPeople,
        boolean paymentReady
    ) {}

    public record CreateOrderRequest(Long planId) {}

    public record OrderView(
        Long orderId,
        Long buyerId,
        Long planId,
        String packageKey,
        String planName,
        String packageType,
        BigDecimal amount,
        OrderStatus status,
        Instant createdAt,
        Instant expiresAt,
        Instant paidAt,
        Instant entitlementStartsAt,
        Instant entitlementExpiresAt,
        boolean paymentRequired,
        Instant serverTime
    ) {}

    public record PaymentView(
        Long orderId,
        OrderStatus status,
        boolean paymentRequired,
        Instant expiresAt,
        Instant serverTime,
        PaymentInfoDTO paymentInfo
    ) {}

    public record AdminOrderView(OrderView order, String buyerLogin, String paymentReference, String paymentStatus, String reviewReason) {}
}
