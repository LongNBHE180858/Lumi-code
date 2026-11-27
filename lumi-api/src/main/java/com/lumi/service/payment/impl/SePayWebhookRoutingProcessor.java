package com.lumi.service.payment.impl;

import com.lumi.repository.PremiumOrderRepository;
import com.lumi.service.dto.SePayWebhookRequestDTO;
import com.lumi.service.payment.SePayWebhookProcessor;
import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@Primary
public class SePayWebhookRoutingProcessor implements SePayWebhookProcessor {

    private static final Pattern ORDER_CODE = Pattern.compile("(?<![A-Z0-9])LUMI([1-9][0-9]*)(?![A-Z0-9])", Pattern.CASE_INSENSITIVE);

    private final SePayWebhookProcessorImpl courseProcessor;
    private final PremiumSePayWebhookProcessor premiumProcessor;
    private final PremiumOrderRepository premiumOrders;

    public SePayWebhookRoutingProcessor(
        SePayWebhookProcessorImpl courseProcessor,
        PremiumSePayWebhookProcessor premiumProcessor,
        PremiumOrderRepository premiumOrders
    ) {
        this.courseProcessor = courseProcessor;
        this.premiumProcessor = premiumProcessor;
        this.premiumOrders = premiumOrders;
    }

    @Override
    public void process(SePayWebhookRequestDTO request, Instant transactionAt, Instant receivedAt) {
        Long orderId = findOrderId(request);
        if (orderId != null && premiumOrders.existsByIdAndOrderType(orderId, "PREMIUM")) {
            premiumProcessor.process(request, transactionAt, receivedAt, orderId);
            return;
        }
        courseProcessor.process(request, transactionAt, receivedAt);
    }

    private Long findOrderId(SePayWebhookRequestDTO request) {
        if (!StringUtils.hasText(request.getContent())) return null;
        var matcher = ORDER_CODE.matcher(request.getContent());
        Long orderId = null;
        try {
            while (matcher.find()) {
                long candidate = Long.parseLong(matcher.group(1));
                if (orderId != null && orderId != candidate) return null;
                orderId = candidate;
            }
        } catch (NumberFormatException exception) {
            return null;
        }
        if (orderId == null) return null;
        if (StringUtils.hasText(request.getCode()) && !("LUMI" + orderId).equalsIgnoreCase(request.getCode().trim())) return null;
        return orderId;
    }
}
