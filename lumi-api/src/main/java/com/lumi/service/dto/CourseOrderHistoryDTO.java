package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lumi.domain.enumeration.OrderStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

// Một trang lịch sử mua hàng của phụ huynh (GB-32: 20 đơn/trang), chỉ gồm đơn đã có tiền đi qua.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.ALWAYS)
public class CourseOrderHistoryDTO {

    private List<OrderItem> content;

    private int page;

    private int size;

    private long totalElements;

    private int totalPages;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class OrderItem {

        private Long orderId;

        private String orderCode;

        private Long courseId;

        private String courseTitle;

        private String studentName;

        private BigDecimal finalPrice;

        private OrderStatus status;

        private Instant paidAt;

        // Còn được yêu cầu hoàn tiền (trong 7 ngày, chưa có yêu cầu nào).
        private boolean refundable;
    }
}
