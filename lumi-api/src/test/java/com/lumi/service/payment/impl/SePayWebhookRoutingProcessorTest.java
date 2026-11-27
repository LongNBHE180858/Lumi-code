package com.lumi.service.payment.impl;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.repository.PremiumOrderRepository;
import com.lumi.service.dto.SePayWebhookRequestDTO;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SePayWebhookRoutingProcessorTest {

    @Mock
    SePayWebhookProcessorImpl course;

    @Mock
    PremiumSePayWebhookProcessor premium;

    @Mock
    PremiumOrderRepository orders;

    @Test
    void keepsCoursePaymentOnExistingProcessor() {
        var request = SePayWebhookRequestDTO.builder().content("LUMI31").build();
        Instant now = Instant.parse("2026-11-25T00:00:00Z");
        SePayWebhookRoutingProcessor router = new SePayWebhookRoutingProcessor(course, premium, orders);

        router.process(request, now, now);

        verify(course).process(request, now, now);
        verify(premium, never()).process(request, now, now, 31L);
    }

    @Test
    void sendsPremiumPaymentToDedicatedProcessor() {
        var request = SePayWebhookRequestDTO.builder().content("LUMI32").code("LUMI32").build();
        Instant now = Instant.parse("2026-11-25T00:00:00Z");
        when(orders.existsByIdAndOrderType(32L, "PREMIUM")).thenReturn(true);
        SePayWebhookRoutingProcessor router = new SePayWebhookRoutingProcessor(course, premium, orders);

        router.process(request, now, now);

        verify(premium).process(request, now, now, 32L);
        verify(course, never()).process(request, now, now);
    }

    @Test
    void sendsAmbiguousOrderCodeToExistingReviewFlow() {
        var request = SePayWebhookRequestDTO.builder().content("LUMI31 LUMI32").build();
        Instant now = Instant.parse("2026-11-25T00:00:00Z");
        SePayWebhookRoutingProcessor router = new SePayWebhookRoutingProcessor(course, premium, orders);

        router.process(request, now, now);

        verify(course).process(request, now, now);
        verify(premium, never()).process(request, now, now, 31L);
    }
}
