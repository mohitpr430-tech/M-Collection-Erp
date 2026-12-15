package com.mcollection.erp.returns;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface PurchaseReturnRepository extends JpaRepository<PurchaseReturn, UUID> {

    @Query("""
            SELECT r FROM PurchaseReturn r
            WHERE r.companyId = :companyId
              AND (:status IS NULL OR r.status = :status)
              AND (:supplierId IS NULL OR r.supplierId = :supplierId)
            ORDER BY r.createdAt DESC
            """)
    Page<PurchaseReturn> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                @Param("supplierId") UUID supplierId, Pageable pageable);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM PurchaseReturn r WHERE r.id = :id")
    Optional<PurchaseReturn> lockById(@Param("id") UUID id);
}
