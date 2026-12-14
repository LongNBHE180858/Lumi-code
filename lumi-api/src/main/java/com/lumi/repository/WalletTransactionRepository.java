package com.lumi.repository;

import com.lumi.domain.WalletTransaction;
import com.lumi.domain.enumeration.TransactionType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the WalletTransaction entity.
 */
@SuppressWarnings("unused")
@Repository
public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long>, JpaSpecificationExecutor<WalletTransaction> {
    Optional<WalletTransaction> findByIdempotencyKey(String idempotencyKey);
    Optional<WalletTransaction> findByOrderIdAndType(Long orderId, TransactionType type);
    List<WalletTransaction> findAllByOrderIdAndType(Long orderId, TransactionType type);
    List<WalletTransaction> findByWalletInstructorIdOrderByOccurredAtDesc(Long instructorId);

    @Query(
        "select t from WalletTransaction t left join fetch t.order where t.wallet.instructor.id = :instructorId and t.id < :beforeId and t.type in :types and (:bucket = '' or t.balanceBucket = :bucket) and (:searchId = -1 or t.id = :searchId or t.order.id = :searchId) order by t.id desc"
    )
    List<WalletTransaction> findInstructorPage(
        @Param("instructorId") Long instructorId,
        @Param("beforeId") Long beforeId,
        @Param("types") Collection<TransactionType> types,
        @Param("bucket") String bucket,
        @Param("searchId") Long searchId,
        Pageable pageable
    );

    @Query(
        "select t from WalletTransaction t join fetch t.order where t.wallet.instructor.id = :instructorId and t.type = com.lumi.domain.enumeration.TransactionType.SALE and t.order.pricingSnapshot is not null and t.id < :beforeId and (:orderId = -1 or t.order.id = :orderId) order by t.id desc"
    )
    List<WalletTransaction> findInstructorTaxPage(
        @Param("instructorId") Long instructorId,
        @Param("beforeId") Long beforeId,
        @Param("orderId") Long orderId,
        Pageable pageable
    );

    List<WalletTransaction> findByTypeAndStatusAndOccurredAtBefore(TransactionType type, String status, Instant cutoff);
}
