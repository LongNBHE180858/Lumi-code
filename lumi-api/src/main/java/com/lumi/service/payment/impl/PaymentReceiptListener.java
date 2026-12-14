package com.lumi.service.payment.impl;

import com.lumi.service.payment.CoursePaymentCompletedEvent;
import com.lumi.service.payment.PaymentReceiptService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class PaymentReceiptListener {

    static final Logger LOG = LoggerFactory.getLogger(PaymentReceiptListener.class);

    PaymentReceiptService paymentReceiptService;

    // Chỉ chạy sau khi giao dịch thanh toán đã commit: rollback thì không gửi biên nhận sai.
    // Chạy nền để webhook trả ACK cho SePay nhanh, không phải chờ gửi mail.
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCoursePaymentCompleted(CoursePaymentCompletedEvent event) {
        try {
            paymentReceiptService.sendReceipt(event.orderId());
        } catch (RuntimeException exception) {
            // Thanh toán đã xong, lỗi gửi biên nhận chỉ ghi log, không ảnh hưởng đơn.
            LOG.warn("Could not send payment receipt for order {}", event.orderId(), exception);
        }
    }
}
