package com.lumi.service.payment.impl;

import com.lumi.config.SePayProperties;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.Payment;
import com.lumi.domain.SePayWebhookEvent;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.AccessDurationUnit;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.PremiumPackageType;
import com.lumi.domain.enumeration.SePayWebhookStatus;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.PremiumOrderRepository;
import com.lumi.repository.SePayWebhookEventRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.SePayWebhookRequestDTO;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class PremiumSePayWebhookProcessor {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final SePayWebhookEventRepository events;
    private final PremiumOrderRepository orders;
    private final UserRepository users;
    private final PaymentRepository payments;
    private final SePayProperties properties;

    public PremiumSePayWebhookProcessor(
        SePayWebhookEventRepository events,
        PremiumOrderRepository orders,
        UserRepository users,
        PaymentRepository payments,
        SePayProperties properties
    ) {
        this.events = events;
        this.orders = orders;
        this.users = users;
        this.payments = payments;
        this.properties = properties;
    }

    @Transactional
    public void process(SePayWebhookRequestDTO request, Instant transactionAt, Instant receivedAt, Long orderId) {
        String eventId = request.getId().toString();
        int inserted = events.reserveEvent(
            eventId,
            request.getReferenceCode(),
            request.getAccountNumber(),
            request.getTransferType(),
            request.getTransferAmount(),
            transactionAt,
            receivedAt
        );
        if (inserted == 0) return;

        SePayWebhookEvent event = events.findByProviderEventId(eventId).orElseThrow();
        if ("out".equals(request.getTransferType())) {
            event.setProcessingStatus(SePayWebhookStatus.IGNORED);
            event.setProcessingReason("OUTGOING_TRANSFER");
            return;
        }
        if (!isExpectedAccount(request) || !isExpectedBank(request.getGateway())) {
            requireReview(event, "RECEIVING_ACCOUNT_MISMATCH");
            return;
        }

        var premiumBuyer = orders.findPremiumPaymentBuyer(orderId).orElse(null);
        if (premiumBuyer == null) {
            requireReview(event, "ORDER_NOT_FOUND");
            return;
        }
        Long buyerId = premiumBuyer.getBuyerId();
        users.findForPurchaseAccess(buyerId).orElseThrow();
        CourseOrder order = orders.findPremiumForPaymentUpdate(orderId).orElseThrow();
        event.setOrder(order);
        String reviewReason = getReviewReason(order, buyerId, request, transactionAt, receivedAt);
        if (reviewReason != null) {
            requireReview(event, reviewReason);
            return;
        }
        Instant accessExpiresAt = calculateAccessExpiry(order, transactionAt);
        if (accessExpiresAt == null) {
            requireReview(event, "ORDER_DURATION_INVALID");
            return;
        }

        Payment payment = new Payment();
        payment.setGateway("SEPAY");
        payment.setTransactionNo("SEPAY:" + request.getId());
        payment.setProviderEventId(eventId);
        payment.setPaymentReference(request.getReferenceCode());
        payment.setOrder(order);
        payment.setAmount(request.getTransferAmount());
        payment.setStatus("SUCCESS");
        payment.setPaidAt(transactionAt);
        payment.setReceivedAt(receivedAt);
        payment = payments.saveAndFlush(payment);

        order.setStatus(OrderStatus.PAID);
        order.setPaidAt(transactionAt);
        order.setEntitlementStartsAt(transactionAt);
        order.setEntitlementExpiresAt(accessExpiresAt);
        order.setEntitlementStatus(accessExpiresAt.isAfter(receivedAt) ? "PENDING_SETUP" : "EXPIRED");
        order.setUpdatedAt(receivedAt);
        event.setPayment(payment);
        event.setProcessingStatus(SePayWebhookStatus.PROCESSED);
        event.setProcessingReason(null);
    }

    private String getReviewReason(
        CourseOrder order,
        Long buyerId,
        SePayWebhookRequestDTO request,
        Instant transactionAt,
        Instant receivedAt
    ) {
        if (
            order.getBuyer() == null ||
            !buyerId.equals(order.getBuyer().getId()) ||
            order.getPlan() == null ||
            order.getStudent() != null ||
            order.getCourse() != null ||
            order.getPlanSnapshot() == null ||
            order.getPricingSnapshot() == null
        ) return "ORDER_DATA_INVALID";
        PremiumPackageType type = PremiumPackageType.from(order.getPlan().getPlanType(), order.getPlan().getTargetRole());
        if (type == null) return "ORDER_DATA_INVALID";
        if (order.getStatus() == OrderStatus.PAID) return "ORDER_ALREADY_PAID";
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.EXPIRED) return "ORDER_NOT_PAYABLE";
        if (type.isDiscontinued()) return "PACKAGE_DISCONTINUED";
        if (
            order.getFinalPrice() == null ||
            order.getFinalPrice().signum() <= 0 ||
            request.getTransferAmount().compareTo(order.getFinalPrice()) != 0
        ) return "AMOUNT_MISMATCH";
        if (
            order.getCreatedAt() == null ||
            order.getExpiresAt() == null ||
            transactionAt.isBefore(order.getCreatedAt().truncatedTo(ChronoUnit.SECONDS)) ||
            transactionAt.isAfter(receivedAt.truncatedTo(ChronoUnit.SECONDS))
        ) return "TRANSACTION_TIME_INVALID";
        if (!transactionAt.isBefore(order.getExpiresAt())) return "PAYMENT_AFTER_DEADLINE";
        if (!isActiveBuyer(order.getBuyer(), type)) return "ACCOUNT_NOT_ELIGIBLE";
        boolean activeOtherOrder = orders
            .findByBuyerIdAndOrderTypeAndStatus(buyerId, "PREMIUM", OrderStatus.PAID)
            .stream()
            .anyMatch(other -> other.getEntitlementExpiresAt() == null || other.getEntitlementExpiresAt().isAfter(transactionAt));
        if (activeOtherOrder) return "ACTIVE_PREMIUM_EXISTS";
        return null;
    }

    private boolean isActiveBuyer(User user, PremiumPackageType type) {
        String role = "PARENT".equals(type.getTargetRole()) ? AuthoritiesConstants.PARENT : AuthoritiesConstants.INSTRUCTOR;
        return (
            user.isActivated() &&
            user
                .getAuthorities()
                .stream()
                .anyMatch(authority -> role.equals(authority.getName()))
        );
    }

    private Instant calculateAccessExpiry(CourseOrder order, Instant startsAt) {
        try {
            if (
                order.getAccessDurationValue() == null || order.getAccessDurationValue() <= 0 || order.getAccessDurationUnit() == null
            ) return null;
            var start = startsAt.atZone(VIETNAM);
            return switch (AccessDurationUnit.valueOf(order.getAccessDurationUnit())) {
                case DAY -> start.plusDays(order.getAccessDurationValue()).toInstant();
                case MONTH -> start.plusMonths(order.getAccessDurationValue()).toInstant();
                case YEAR -> start.plusYears(order.getAccessDurationValue()).toInstant();
            };
        } catch (IllegalArgumentException | DateTimeException | ArithmeticException exception) {
            return null;
        }
    }

    private boolean isExpectedAccount(SePayWebhookRequestDTO request) {
        String configured = properties.getAccountNumber().trim();
        return configured.equals(request.getAccountNumber()) || configured.equals(request.getSubAccount());
    }

    private boolean isExpectedBank(String gateway) {
        String actual = normalizeBank(gateway);
        return (
            actual.equals(normalizeBank(properties.getBankCode())) ||
            (StringUtils.hasText(properties.getBankName()) && actual.equals(normalizeBank(properties.getBankName())))
        );
    }

    private String normalizeBank(String value) {
        String bank = value.trim().toUpperCase(Locale.ROOT);
        if (bank.equals("MB") || bank.equals("MBBANK") || bank.equals("970422")) return "MB";
        if (bank.equals("VCB") || bank.equals("VIETCOMBANK") || bank.equals("970436")) return "VCB";
        return bank;
    }

    private void requireReview(SePayWebhookEvent event, String reason) {
        event.setProcessingStatus(SePayWebhookStatus.REVIEW_REQUIRED);
        event.setProcessingReason(reason);
    }
}
