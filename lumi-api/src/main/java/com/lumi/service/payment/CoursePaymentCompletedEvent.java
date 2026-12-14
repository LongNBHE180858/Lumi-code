package com.lumi.service.payment;

/** Phát sau khi webhook xác nhận thanh toán và đơn khóa học chuyển sang PAID. */
public record CoursePaymentCompletedEvent(Long orderId) {}
