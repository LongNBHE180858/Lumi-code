package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.lumi.service.payment.CoursePaymentCompletedEvent;
import com.lumi.service.payment.PaymentReceiptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

@ExtendWith(MockitoExtension.class)
class PaymentReceiptListenerTest {

    @Mock
    private PaymentReceiptService paymentReceiptService;

    @AfterEach
    void clearTransactionState() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void sendsReceiptOnlyAfterPaymentCommits() {
        try (AnnotationConfigApplicationContext context = newContext()) {
            context.publishEvent(new CoursePaymentCompletedEvent(42L));
            verifyNoInteractions(paymentReceiptService);

            TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            verify(paymentReceiptService).sendReceipt(42L);
        }
    }

    @Test
    void skipsReceiptWhenPaymentRollsBack() {
        try (AnnotationConfigApplicationContext context = newContext()) {
            context.publishEvent(new CoursePaymentCompletedEvent(42L));

            TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            verifyNoInteractions(paymentReceiptService);
        }
    }

    @Test
    void swallowsReceiptFailure() {
        doThrow(new IllegalStateException("smtp down")).when(paymentReceiptService).sendReceipt(42L);
        PaymentReceiptListener listener = new PaymentReceiptListener(paymentReceiptService);

        assertThatCode(() -> listener.onCoursePaymentCompleted(new CoursePaymentCompletedEvent(42L))).doesNotThrowAnyException();
    }

    private AnnotationConfigApplicationContext newContext() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        PaymentReceiptListener listener = new PaymentReceiptListener(paymentReceiptService);
        context.registerBean(PaymentReceiptListener.class, () -> listener);
        context.registerBean(TransactionalEventListenerFactory.class);
        context.refresh();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        return context;
    }
}
