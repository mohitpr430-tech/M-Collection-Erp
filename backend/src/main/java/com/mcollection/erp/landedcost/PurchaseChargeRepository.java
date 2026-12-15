package com.mcollection.erp.landedcost;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PurchaseChargeRepository extends JpaRepository<PurchaseCharge, UUID> {

    @Query("""
            SELECT c FROM PurchaseCharge c
            WHERE c.companyId = :companyId
              AND (:status IS NULL OR c.status = :status)
              AND (:poId IS NULL OR c.appliesToPoId = :poId)
            ORDER BY c.createdAt DESC
            """)
    Page<PurchaseCharge> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                @Param("poId") UUID poId, Pageable pageable);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PurchaseCharge c WHERE c.id = :id")
    java.util.Optional<PurchaseCharge> lockById(@Param("id") UUID id);
}
