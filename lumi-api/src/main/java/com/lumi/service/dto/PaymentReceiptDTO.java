package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Biên nhận thanh toán đơn khóa học (không phải hóa đơn GTGT). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class PaymentReceiptDTO implements Serializable {

    private Long orderId;
    private String orderCode;
    private String courseTitle;
    private String studentName;
    private String parentName;
    private BigDecimal originalPrice;
    private BigDecimal taxAmount;
    private BigDecimal finalPrice;
    // Tổng tiền bằng chữ, dùng chung cho email và trang biên nhận.
    private String finalPriceInWords;
    private Instant paidAt;
    private String gateway;
    private String paymentReference;
    private String transactionNo;
    private Instant accessStartsAt;
    private Instant accessExpiresAt;
}
