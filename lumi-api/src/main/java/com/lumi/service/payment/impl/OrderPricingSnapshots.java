package com.lumi.service.payment.impl;

import com.lumi.domain.CourseOrder;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Đọc các giá trị đã chốt trong pricing_snapshot của đơn, dùng chung cho chi tiết đơn và biên nhận. */
final class OrderPricingSnapshots {

    private OrderPricingSnapshots() {}

    static BigDecimal taxAmount(ObjectMapper objectMapper, CourseOrder order) {
        if (order.getPricingSnapshot() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn hàng chưa có thông tin chốt giá hợp lệ.");
        }
        var tax = objectMapper.readTree(order.getPricingSnapshot()).get("taxAmount");
        if (tax == null || !tax.isNumber()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn hàng chưa có thông tin thuế hợp lệ.");
        }
        return tax.decimalValue();
    }
}
