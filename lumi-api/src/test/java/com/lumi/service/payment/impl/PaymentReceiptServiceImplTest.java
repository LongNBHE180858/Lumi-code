package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lumi.domain.Course;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.Payment;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.NotificationCategory;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.PaymentRepository;
import com.lumi.service.MailService;
import com.lumi.service.NotificationService;
import com.lumi.service.dto.PaymentReceiptDTO;
import com.lumi.service.payment.ParentPurchaseAccessService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class PaymentReceiptServiceImplTest {

    private static final Instant PAID_AT = Instant.parse("2026-12-01T01:00:00Z");

    @Mock
    private CourseOrderRepository orderRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private ParentPurchaseAccessService purchaseAccessService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private MailService mailService;

    private PaymentReceiptServiceImpl service;
    private User parent;
    private CourseOrder order;

    @BeforeEach
    void setUp() {
        service = new PaymentReceiptServiceImpl(
            orderRepository,
            paymentRepository,
            purchaseAccessService,
            notificationService,
            mailService,
            JsonMapper.builder().build()
        );
        parent = user(10L, "parent", "Nguyễn Thị", "Lan", "parent@example.com");
        order = paidOrder(42L, parent, user(20L, "child", "Nguyễn Văn", "An", null));
    }

    @Test
    void returnsReceiptOfPaidOrderOwnedByParent() {
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);
        when(orderRepository.findByIdAndBuyerIdAndOrderType(42L, 10L, "COURSE")).thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByPaidAtDesc(42L, "SUCCESS")).thenReturn(Optional.of(payment()));

        PaymentReceiptDTO receipt = service.getMyReceipt(42L);

        assertThat(receipt.getOrderCode()).isEqualTo("LUMI42");
        assertThat(receipt.getCourseTitle()).isEqualTo("Toán 6");
        assertThat(receipt.getStudentName()).isEqualTo("Nguyễn Văn An");
        assertThat(receipt.getParentName()).isEqualTo("Nguyễn Thị Lan");
        assertThat(receipt.getTaxAmount()).isEqualByComparingTo("10000");
        assertThat(receipt.getFinalPrice()).isEqualByComparingTo("110000");
        assertThat(receipt.getFinalPriceInWords()).isEqualTo("Một trăm mười nghìn đồng chẵn.");
        assertThat(receipt.getPaymentReference()).isEqualTo("FT123");
        assertThat(receipt.getTransactionNo()).isEqualTo("SEPAY:99");
        assertThat(receipt.getPaidAt()).isEqualTo(PAID_AT);
    }

    @Test
    void hidesOrderOfAnotherParent() {
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);
        when(orderRepository.findByIdAndBuyerIdAndOrderType(42L, 10L, "COURSE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getMyReceipt(42L))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void rejectsUnpaidOrder() {
        order.setStatus(OrderStatus.PENDING);
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);
        when(orderRepository.findByIdAndBuyerIdAndOrderType(42L, 10L, "COURSE")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.getMyReceipt(42L))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void rejectsInvalidOrderId() {
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);

        assertThatThrownBy(() -> service.getMyReceipt(0L))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(orderRepository);
    }

    @Test
    void sendsNotificationAndEmailThenMarksReceiptSent() {
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByPaidAtDesc(42L, "SUCCESS")).thenReturn(Optional.of(payment()));
        when(mailService.sendPaymentReceiptMail(eq("parent@example.com"), any())).thenReturn(true);

        service.sendReceipt(42L);

        verify(notificationService).createAndSendNotification(
            eq(parent),
            eq("Thanh toán thành công"),
            anyString(),
            eq(NotificationCategory.FINANCE),
            eq("PAYMENT_RECEIPT"),
            eq("/course-orders/42/receipt"),
            eq("COURSE_ORDER"),
            eq(42L)
        );
        ArgumentCaptor<PaymentReceiptDTO> receipt = ArgumentCaptor.forClass(PaymentReceiptDTO.class);
        verify(mailService).sendPaymentReceiptMail(eq("parent@example.com"), receipt.capture());
        assertThat(receipt.getValue().getOrderCode()).isEqualTo("LUMI42");
        verify(orderRepository).markReceiptSent(eq(42L), any(Instant.class));
    }

    @Test
    void doesNotSendTwice() {
        order.setReceiptSentAt(PAID_AT);
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));

        service.sendReceipt(42L);

        verifyNoInteractions(notificationService, mailService);
        verify(orderRepository, never()).markReceiptSent(anyLong(), any());
    }

    @Test
    void skipsUnpaidOrder() {
        order.setStatus(OrderStatus.REFUNDED);
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));

        service.sendReceipt(42L);

        verifyNoInteractions(notificationService, mailService);
    }

    @Test
    void notifiesInAppOnlyWhenParentHasNoEmail() {
        parent.setEmail(null);
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));

        service.sendReceipt(42L);

        verify(notificationService).createAndSendNotification(
            eq(parent), anyString(), anyString(), any(), anyString(), anyString(), anyString(), anyLong()
        );
        verifyNoInteractions(mailService);
        verify(orderRepository, never()).markReceiptSent(anyLong(), any());
    }

    @Test
    void keepsReceiptUnsentWhenEmailFails() {
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));
        when(mailService.sendPaymentReceiptMail(anyString(), any())).thenReturn(false);

        service.sendReceipt(42L);

        verify(orderRepository, never()).markReceiptSent(anyLong(), any());
    }

    @Test
    void stillEmailsWhenNotificationFails() {
        when(orderRepository.findWithParticipantsByIdAndOrderType(42L, "COURSE")).thenReturn(Optional.of(order));
        when(notificationService.createAndSendNotification(any(), any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(new IllegalStateException("websocket down"));
        when(mailService.sendPaymentReceiptMail(anyString(), any())).thenReturn(true);

        service.sendReceipt(42L);

        verify(orderRepository).markReceiptSent(eq(42L), any(Instant.class));
    }

    private static User user(Long id, String login, String firstName, String lastName, String email) {
        User user = new User();
        user.setId(id);
        user.setLogin(login);
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setEmail(email);
        return user;
    }

    private static CourseOrder paidOrder(Long id, User buyer, User student) {
        Course course = new Course();
        course.setId(5L);
        course.setTitle("Toán 6");
        CourseOrder order = new CourseOrder();
        order.setId(id);
        order.setBuyer(buyer);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(OrderStatus.PAID);
        order.setOriginalPrice(new BigDecimal("100000"));
        order.setFinalPrice(new BigDecimal("110000"));
        order.setPricingSnapshot("{\"taxAmount\":10000}");
        order.setPaidAt(PAID_AT);
        order.setEntitlementStartsAt(PAID_AT);
        order.setEntitlementExpiresAt(PAID_AT.plusSeconds(86_400L * 30));
        return order;
    }

    private static Payment payment() {
        Payment payment = new Payment();
        payment.setGateway("SEPAY");
        payment.setTransactionNo("SEPAY:99");
        payment.setPaymentReference("FT123");
        return payment;
    }
}
