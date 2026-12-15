package com.mcollection.erp.returns;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface SupplierCreditNoteRepository extends JpaRepository<SupplierCreditNote, UUID> {

    @Query("""
            SELECT c FROM SupplierCreditNote c
            WHERE c.companyId = :companyId
              AND (:supplierId IS NULL OR c.supplierId = :supplierId)
              AND (:status IS NULL OR c.status = :status)
            ORDER BY c.createdAt DESC
            """)
    Page<SupplierCreditNote> search(@Param("companyId") UUID companyId,
                                    @Param("supplierId") UUID supplierId,
                                    @Param("status") String status, Pageable pageable);
}
