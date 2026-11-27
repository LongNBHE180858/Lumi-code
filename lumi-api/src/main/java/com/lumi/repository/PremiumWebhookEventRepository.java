package com.lumi.repository;

import com.lumi.domain.SePayWebhookEvent;
import com.lumi.domain.enumeration.SePayWebhookStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PremiumWebhookEventRepository extends JpaRepository<SePayWebhookEvent, Long> {
    Optional<SePayWebhookEvent> findFirstByOrderIdAndProcessingStatusOrderByReceivedAtDesc(Long orderId, SePayWebhookStatus status);
}
