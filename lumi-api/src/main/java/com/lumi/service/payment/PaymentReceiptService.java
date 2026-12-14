package com.lumi.service.payment;

import com.lumi.service.dto.PaymentReceiptDTO;

public interface PaymentReceiptService {
    /** Biên nhận của đơn đã thanh toán, chỉ phụ huynh sở hữu đơn được xem. */
    PaymentReceiptDTO getMyReceipt(Long orderId);

    /**
     * Gửi thông báo trong app và email biên nhận cho phụ huynh mua đơn.
     * Chỉ gọi nội bộ sau khi thanh toán đã commit; không mở qua API.
     */
    void sendReceipt(Long orderId);
}
