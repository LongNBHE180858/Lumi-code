package com.lumi.repository;

import com.lumi.domain.CourseOrder;
import com.lumi.domain.enumeration.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PremiumOrderRepository extends JpaRepository<CourseOrder, Long> {
    Optional<CourseOrder> findByIdempotencyKey(String idempotencyKey);

    List<CourseOrder> findByBuyerIdAndOrderTypeAndStatus(Long buyerId, String orderType, OrderStatus status);

    List<CourseOrder> findByBuyerIdAndOrderTypeOrderByCreatedAtDescIdDesc(Long buyerId, String orderType);

    Page<CourseOrder> findByOrderTypeOrderByCreatedAtDescIdDesc(String orderType, Pageable pageable);

    boolean existsByIdAndOrderType(Long id, String orderType);

    interface PremiumPaymentBuyer {
        Long getBuyerId();
    }

    @Query("select o.buyer.id as buyerId from CourseOrder o where o.id = :id and o.orderType = 'PREMIUM' and o.buyer is not null")
    Optional<PremiumPaymentBuyer> findPremiumPaymentBuyer(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CourseOrder o where o.id = :id and o.orderType = 'PREMIUM'")
    Optional<CourseOrder> findPremiumForPaymentUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = { "buyer", "plan" })
    Optional<CourseOrder> findByIdAndBuyerIdAndOrderType(Long id, Long buyerId, String orderType);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update CourseOrder o set o.status = com.lumi.domain.enumeration.OrderStatus.EXPIRED, o.updatedAt = :now
        where o.id = :id and o.buyer.id = :buyerId and o.orderType = 'PREMIUM'
        and o.status = com.lumi.domain.enumeration.OrderStatus.PENDING and o.expiresAt <= :now
        """
    )
    int expirePendingPremiumOrder(@Param("id") Long id, @Param("buyerId") Long buyerId, @Param("now") Instant now);
}
