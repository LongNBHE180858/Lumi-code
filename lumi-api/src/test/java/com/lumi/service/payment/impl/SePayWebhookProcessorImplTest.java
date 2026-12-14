package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lumi.config.SePayProperties;
import com.lumi.domain.Authority;
import com.lumi.domain.Course;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.SePayWebhookEvent;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.SePayWebhookStatus;
import com.lumi.repository.CourseEnrollmentRepository;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.SePayWebhookEventRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.SePayWebhookRequestDTO;
import com.lumi.service.finance.FinanceService;
import com.lumi.service.payment.CoursePaymentCompletedEvent;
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
import org.springframework.context.ApplicationEventPublisher;

/** Chỉ kiểm tra việc phát sự kiện biên nhận; các quy tắc đối soát khác nằm ngoài phạm vi test này. */
@ExtendWith(MockitoExtension.class)
class SePayWebhookProcessorImplTest {

    private static final Instant RECEIVED_AT = Instant.parse("2026-12-01T01:00:10Z");
    private static final Instant TRANSACTION_AT = Instant.parse("2026-12-01T01:00:00Z");

    @Mock
    private SePayWebhookEventRepository eventRepository;

    @Mock
    private CourseOrderRepository orderRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ParentStudentLinkRepository linkRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private CourseEnrollmentRepository enrollmentRepository;

    @Mock
    private FinanceService financeService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private SePayWebhookProcessorImpl processor;
    private SePayWebhookEvent webhookEvent;
    private CourseOrder order;

    @BeforeEach
    void setUp() {
        SePayProperties properties = new SePayProperties();
        properties.setAccountNumber("0123456789");
        properties.setBankCode("MB");
        processor = new SePayWebhookProcessorImpl(
            eventRepository,
            orderRepository,
            userRepository,
            linkRepository,
            paymentRepository,
            enrollmentRepository,
            financeService,
            properties,
            eventPublisher
        );
        webhookEvent = new SePayWebhookEvent();

        User parent = user(1L, AuthoritiesConstants.PARENT);
        User student = user(2L, AuthoritiesConstants.STUDENT);
        Course course = new Course();
        course.setId(5L);
        order = new CourseOrder();
        order.setId(42L);
        order.setBuyer(parent);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(OrderStatus.PENDING);
        order.setFinalPrice(new BigDecimal("110000"));
        order.setCreatedAt(TRANSACTION_AT.minusSeconds(300));
        order.setExpiresAt(TRANSACTION_AT.plusSeconds(600));
        order.setAccessDurationValue(1);
        order.setAccessDurationUnit("MONTH");
    }

    @Test
    void publishesReceiptEventWhenOrderBecomesPaid() {
        stubPayableOrder();

        processor.process(request(new BigDecimal("110000")), TRANSACTION_AT, RECEIVED_AT);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(webhookEvent.getProcessingStatus()).isEqualTo(SePayWebhookStatus.PROCESSED);
        verify(eventPublisher).publishEvent(new CoursePaymentCompletedEvent(42L));
    }

    @Test
    void doesNotPublishWhenPaymentNeedsReview() {
        stubPayableOrder();

        processor.process(request(new BigDecimal("1000")), TRANSACTION_AT, RECEIVED_AT);

        assertThat(webhookEvent.getProcessingStatus()).isEqualTo(SePayWebhookStatus.REVIEW_REQUIRED);
        assertThat(webhookEvent.getProcessingReason()).isEqualTo("AMOUNT_MISMATCH");
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void doesNotPublishForDuplicateWebhook() {
        when(eventRepository.reserveEvent(anyString(), any(), any(), any(), any(), any(), any())).thenReturn(0);

        processor.process(request(new BigDecimal("110000")), TRANSACTION_AT, RECEIVED_AT);

        verifyNoInteractions(eventPublisher);
    }

    private void stubPayableOrder() {
        when(eventRepository.reserveEvent(anyString(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        when(eventRepository.findByProviderEventId("99")).thenReturn(Optional.of(webhookEvent));
        CourseOrderRepository.PaymentParticipants participants = new CourseOrderRepository.PaymentParticipants() {
            @Override
            public Long getBuyerId() {
                return 1L;
            }

            @Override
            public Long getStudentId() {
                return 2L;
            }
        };
        when(orderRepository.findPaymentParticipants(42L)).thenReturn(Optional.of(participants));
        when(userRepository.findForPurchaseAccess(anyLong())).thenReturn(Optional.of(new User()));
        ParentStudentLink link = new ParentStudentLink();
        link.setStatus("LINKED");
        when(linkRepository.findForPurchaseAccess(1L, 2L)).thenReturn(List.of(link));
        when(orderRepository.findForPaymentUpdate(42L)).thenReturn(Optional.of(order));
        lenient().when(enrollmentRepository.existsByStudentIdAndCourseId(2L, 5L)).thenReturn(false);
        lenient()
            .when(orderRepository.findByStudentIdAndCourseIdAndOrderTypeAndStatus(2L, 5L, "COURSE", OrderStatus.PAID))
            .thenReturn(List.of());
        lenient().when(paymentRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(enrollmentRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static SePayWebhookRequestDTO request(BigDecimal amount) {
        return SePayWebhookRequestDTO.builder()
            .id(99L)
            .gateway("MBBank")
            .accountNumber("0123456789")
            .transactionDate("2026-12-01 08:00:00")
            .content("LUMI42 thanh toan")
            .transferType("in")
            .transferAmount(amount)
            .referenceCode("FT123")
            .build();
    }

    private static User user(Long id, String role) {
        Authority authority = new Authority();
        authority.setName(role);
        User user = new User();
        user.setId(id);
        user.setActivated(true);
        user.setAuthorities(Set.of(authority));
        return user;
    }
}
