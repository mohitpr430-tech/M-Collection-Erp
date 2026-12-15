package com.mcollection.erp.purchase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, UUID> {

    @Query("""
            SELECT p FROM PurchaseOrder p
            WHERE p.companyId = :companyId
              AND (:status IS NULL OR p.status = :status)
              AND (:supplierId IS NULL OR p.supplierId = :supplierId)
              AND (:q IS NULL OR lower(p.poNumber) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(coalesce(p.supplierRefNo, '')) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY p.createdAt DESC
            """)
    Page<PurchaseOrder> search(@Param("companyId") UUID companyId,
                               @Param("status") String status,
                               @Param("supplierId") UUID supplierId,
                               @Param("q") String q, Pageable pageable);
}
