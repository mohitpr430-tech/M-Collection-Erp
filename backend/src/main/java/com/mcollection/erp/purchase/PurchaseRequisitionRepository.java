package com.mcollection.erp.purchase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseRequisitionRepository extends JpaRepository<PurchaseRequisition, UUID> {

    @Query("""
            SELECT r FROM PurchaseRequisition r
            WHERE r.companyId = :companyId
              AND (:status IS NULL OR r.status = :status)
              AND (:q IS NULL OR lower(r.requisitionNo) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY r.createdAt DESC
            """)
    Page<PurchaseRequisition> search(@Param("companyId") UUID companyId,
                                     @Param("status") String status, @Param("q") String q,
                                     Pageable pageable);
}
