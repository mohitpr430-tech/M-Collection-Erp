package com.mcollection.erp.payable;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface SupplierInvoiceReferenceRepository extends JpaRepository<SupplierInvoiceReference, UUID> {

    @Query("""
            SELECT i FROM SupplierInvoiceReference i
            WHERE i.companyId = :companyId
              AND (:supplierId IS NULL OR i.supplierId = :supplierId)
              AND (:status IS NULL OR i.status = :status)
              AND (:poId IS NULL OR i.poId = :poId)
            ORDER BY i.invoiceDate DESC
            """)
    Page<SupplierInvoiceReference> search(@Param("companyId") UUID companyId,
                                          @Param("supplierId") UUID supplierId,
                                          @Param("status") String status,
                                          @Param("poId") UUID poId, Pageable pageable);
}
