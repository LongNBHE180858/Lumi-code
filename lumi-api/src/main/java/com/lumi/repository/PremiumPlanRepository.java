package com.lumi.repository;

import com.lumi.domain.SystemPlan;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PremiumPlanRepository extends JpaRepository<SystemPlan, Long> {
    List<SystemPlan> findByStatusOrderByPriceAscIdAsc(String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select plan from SystemPlan plan where plan.id = :id")
    Optional<SystemPlan> findByIdForUpdate(@Param("id") Long id);
}
