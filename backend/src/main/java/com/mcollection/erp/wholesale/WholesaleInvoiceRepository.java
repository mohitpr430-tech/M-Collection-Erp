package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WholesaleInvoiceRepository extends JpaRepository<WholesaleInvoice, UUID> {

    @Query("""
            SELECT i FROM WholesaleInvoice i
            WHERE i.companyId = :companyId
              AND (:status IS NULL OR i.status = :status)
              AND (:customerId IS NULL OR i.customerId = :customerId)
              AND (:orderId IS NULL OR i.orderId = :orderId)
              AND (:q IS NULL OR lower(i.invoiceNo) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(i.customerName) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY i.invoiceDate DESC, i.createdAt DESC
            """)
    Page<WholesaleInvoice> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                  @Param("customerId") UUID customerId, @Param("orderId") UUID orderId,
                                  @Param("q") String q, Pageable pageable);

    Optional<WholesaleInvoice> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM WholesaleInvoice i WHERE i.id = :id")
    Optional<WholesaleInvoice> lockById(@Param("id") UUID id);
}