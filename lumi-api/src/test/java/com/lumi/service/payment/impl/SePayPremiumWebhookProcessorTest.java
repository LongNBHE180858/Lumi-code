package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.config.SePayProperties;
import com.lumi.domain.Authority;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.Payment;
import com.lumi.domain.SePayWebhookEvent;
import com.lumi.domain.SystemPlan;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.SePayWebhookStatus;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.PremiumOrderRepository;
import com.lumi.repository.SePayWebhookEventRepository;
import com.lumi.repository.UserRepository;
import com.lumi.service.dto.SePayWebhookRequestDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SePayPremiumWebhookProcessorTest {

    @Mock
    SePayWebhookEventRepository events;

    @Mock
    PremiumOrderRepository orders;

    @Mock
    UserRepository users;

    @Mock
    PaymentRepository payments;

    SePayProperties properties;
    PremiumSePayWebhookProcessor processor;
    SePayWebhookEvent event;
    CourseOrder order;
    Instant transactionAt;

    @BeforeEach
    void setUp() {
        properties = new SePayProperties();
        properties.setAccountNumber("123456789");
        properties.setBankCode("MB");
        properties.setBankName("MB Bank");
        processor = new PremiumSePayWebhookProcessor(events, orders, users, payments, properties);
        event = new SePayWebhookEvent();
        transactionAt = Instant.parse("2026-11-24T08:00:00Z");
        User parent = new User();
        parent.setId(19L);
        parent.setActivated(true);
        Authority authority = new Authority();
        authority.setName("ROLE_PARENT");
        parent.setAuthorities(Set.of(authority));
        order = new CourseOrder();
        order.setId(31L);
        order.setBuyer(parent);
        SystemPlan plan = new SystemPlan();
        plan.setPlanType("FAMILY");
        plan.setTargetRole("PARENT");
        order.setPlan(plan);
        order.setPlanSnapshot("{}");
        order.setPricingSnapshot("{}");
        order.setOrderType("PREMIUM");
        order.setStatus(OrderStatus.PENDING);
        order.setFinalPrice(new BigDecimal("120000"));
        order.setCreatedAt(transactionAt.minusSeconds(60));
        order.setExpiresAt(transactionAt.plusSeconds(600));
        order.setAccessDurationValue(30);
        order.setAccessDurationUnit("DAY");
    }

    @Test
    void confirmsPremiumPaymentWithoutCourseEnrollmentOrInstructorWallet() {
        arrangePayment();
        when(orders.findByBuyerIdAndOrderTypeAndStatus(19L, "PREMIUM", OrderStatus.PAID)).thenReturn(List.of());
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(call -> call.getArgument(0));

        processor.process(request("120000"), transactionAt, transactionAt.plusSeconds(2), 31L);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaidAt()).isEqualTo(transactionAt);
        assertThat(order.getEntitlementExpiresAt()).isAfter(transactionAt);
        assertThat(order.getEntitlementStatus()).isEqualTo("PENDING_SETUP");
        assertThat(event.getProcessingStatus()).isEqualTo(SePayWebhookStatus.PROCESSED);
        assertThat(event.getPayment()).isNotNull();
    }

    @Test
    void wrongAmountRequiresReviewAndDoesNotActivatePackage() {
        arrangePayment();

        processor.process(request("119000"), transactionAt, transactionAt.plusSeconds(2), 31L);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(event.getProcessingStatus()).isEqualTo(SePayWebhookStatus.REVIEW_REQUIRED);
        assertThat(event.getProcessingReason()).isEqualTo("AMOUNT_MISMATCH");
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void flagsDiscontinuedClassPaymentForReview() {
        Authority instructor = new Authority();
        instructor.setName("ROLE_INSTRUCTOR");
        order.getBuyer().setAuthorities(Set.of(instructor));
        order.getPlan().setPlanType("CLASS");
        order.getPlan().setTargetRole("INSTRUCTOR");
        arrangePayment();
        processor.process(request("120000"), transactionAt, transactionAt.plusSeconds(2), 31L);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(event.getProcessingStatus()).isEqualTo(SePayWebhookStatus.REVIEW_REQUIRED);
        assertThat(event.getProcessingReason()).isEqualTo("PACKAGE_DISCONTINUED");
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void flagsDiscontinuedParentPersonalPaymentForReview() {
        order.getPlan().setPlanType("PERSONAL");
        order.getPlan().setTargetRole("PARENT");
        arrangePayment();
        processor.process(request("120000"), transactionAt, transactionAt.plusSeconds(2), 31L);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(event.getProcessingStatus()).isEqualTo(SePayWebhookStatus.REVIEW_REQUIRED);
        assertThat(event.getProcessingReason()).isEqualTo("PACKAGE_DISCONTINUED");
        verify(payments, never()).saveAndFlush(any());
    }

    private void arrangePayment() {
        when(events.reserveEvent(any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        when(events.findByProviderEventId("9001")).thenReturn(Optional.of(event));
        PremiumOrderRepository.PremiumPaymentBuyer buyer = () -> 19L;
        when(orders.findPremiumPaymentBuyer(31L)).thenReturn(Optional.of(buyer));
        when(users.findForPurchaseAccess(19L)).thenReturn(Optional.of(order.getBuyer()));
        when(orders.findPremiumForPaymentUpdate(31L)).thenReturn(Optional.of(order));
    }

    private SePayWebhookRequestDTO request(String amount) {
        return SePayWebhookRequestDTO.builder()
            .id(9001L)
            .gateway("MB")
            .accountNumber("123456789")
            .transactionDate("2026-11-24 15:00:00")
            .content("LUMI31")
            .transferType("in")
            .transferAmount(new BigDecimal(amount))
            .referenceCode("BANK-9001")
            .build();
    }
}
