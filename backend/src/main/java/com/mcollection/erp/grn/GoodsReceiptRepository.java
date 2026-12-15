package com.mcollection.erp.grn;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, UUID> {

    @Query("""
            SELECT g FROM GoodsReceipt g
            WHERE g.companyId = :companyId
              AND (:status IS NULL OR g.status = :status)
              AND (:supplierId IS NULL OR g.supplierId = :supplierId)
              AND (:poId IS NULL OR g.poId = :poId)
              AND (:q IS NULL OR lower(g.grnNumber) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(coalesce(g.supplierChallanNo, '')) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY g.createdAt DESC
            """)
    Page<GoodsReceipt> search(@Param("companyId") UUID companyId, @Param("status") String status,
                              @Param("supplierId") UUID supplierId, @Param("poId") UUID poId,
                              @Param("q") String q, Pageable pageable);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GoodsReceipt g WHERE g.id = :id")
    Optional<GoodsReceipt> lockById(@Param("id") UUID id);
}
