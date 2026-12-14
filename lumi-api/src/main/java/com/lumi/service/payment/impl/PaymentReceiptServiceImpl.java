package com.lumi.service.payment.impl;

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
import com.lumi.service.payment.PaymentReceiptService;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class PaymentReceiptServiceImpl implements PaymentReceiptService {

    static final Logger LOG = LoggerFactory.getLogger(PaymentReceiptServiceImpl.class);
    static final String ORDER_TYPE = "COURSE";

    CourseOrderRepository orderRepository;
    PaymentRepository paymentRepository;
    ParentPurchaseAccessService purchaseAccessService;
    NotificationService notificationService;
    MailService mailService;
    ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('PARENT')")
    public PaymentReceiptDTO getMyReceipt(Long orderId) {
        User parent = purchaseAccessService.getCurrentActiveParent();
        CourseOrder order = getOwnedPaidOrder(orderId, parent.getId());

        // Chủ đơn vẫn xem được biên nhận cũ khi liên kết với con đã thu hồi.
        return toReceipt(order);
    }

    // Không bọc cả hàm trong 1 transaction: tạo thông báo có transaction riêng, nếu nó lỗi sẽ kéo rollback
    // cả việc ghi "đã gửi"; đồng thời không giữ kết nối DB trong lúc chờ SMTP.
    @Override
    public void sendReceipt(Long orderId) {
        CourseOrder order = orderRepository.findWithParticipantsByIdAndOrderType(orderId, ORDER_TYPE).orElse(null);
        if (!canSendReceipt(order)) return;

        PaymentReceiptDTO receipt = toReceipt(order);
        User parent = order.getBuyer();
        notifyParent(parent, receipt);

        // Phụ huynh không có email thì chỉ nhận thông báo trong app.
        if (!StringUtils.hasText(parent.getEmail())) return;

        // Chỉ đánh dấu đã gửi khi SMTP nhận thư, để còn biết đơn nào cần gửi lại.
        if (mailService.sendPaymentReceiptMail(parent.getEmail(), receipt)) {
            orderRepository.markReceiptSent(orderId, Instant.now());
        }
    }

    private CourseOrder getOwnedPaidOrder(Long orderId, Long parentId) {
        if (orderId == null || orderId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã đơn hàng không hợp lệ.");
        }
        CourseOrder order = orderRepository
            .findByIdAndBuyerIdAndOrderType(orderId, parentId, ORDER_TYPE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        if (order.getStatus() != OrderStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn hàng chưa được thanh toán.");
        }
        return order;
    }

    // Đã gửi rồi thì bỏ qua: tránh gửi trùng khi event bị phát lại.
    private boolean canSendReceipt(CourseOrder order) {
        if (order == null || order.getStatus() != OrderStatus.PAID || order.getBuyer() == null) return false;
        return order.getReceiptSentAt() == null;
    }

    // Lỗi thông báo (vd. websocket) không được chặn việc gửi email.
    private void notifyParent(User parent, PaymentReceiptDTO receipt) {
        try {
            notificationService.createAndSendNotification(
                parent,
                "Thanh toán thành công",
                "Đơn " + receipt.getOrderCode() + " cho khóa học \"" + receipt.getCourseTitle() + "\" của " +
                receipt.getStudentName() + " đã được thanh toán. Bấm để xem biên nhận.",
                // FINANCE: dropdown FE sẽ điều hướng theo actionUrl (COURSE sẽ mở trang builder của giảng viên).
                NotificationCategory.FINANCE,
                "PAYMENT_RECEIPT",
                "/course-orders/" + receipt.getOrderId() + "/receipt",
                "COURSE_ORDER",
                receipt.getOrderId()
            );
        } catch (RuntimeException exception) {
            LOG.warn("Could not create payment receipt notification for order {}", receipt.getOrderId(), exception);
        }
    }

    private PaymentReceiptDTO toReceipt(CourseOrder order) {
        Payment payment = paymentRepository.findFirstByOrderIdAndStatusOrderByPaidAtDesc(order.getId(), "SUCCESS").orElse(null);
        return PaymentReceiptDTO.builder()
            .orderId(order.getId())
            .orderCode("LUMI" + order.getId())
            .courseTitle(order.getCourse().getTitle())
            .studentName(UserNames.fullName(order.getStudent()))
            .parentName(UserNames.fullName(order.getBuyer()))
            .originalPrice(order.getOriginalPrice())
            .taxAmount(OrderPricingSnapshots.taxAmount(objectMapper, order))
            .finalPrice(order.getFinalPrice())
            .finalPriceInWords(VietnameseMoneyWords.of(order.getFinalPrice()))
            .paidAt(order.getPaidAt())
            .gateway(payment != null ? payment.getGateway() : null)
            .paymentReference(payment != null ? payment.getPaymentReference() : null)
            .transactionNo(payment != null ? payment.getTransactionNo() : null)
            .accessStartsAt(order.getEntitlementStartsAt())
            .accessExpiresAt(order.getEntitlementExpiresAt())
            .build();
    }
}
