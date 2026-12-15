package com.mcollection.erp.sales;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaleRepository extends JpaRepository<Sale, UUID> {

    @Query("""
            SELECT s FROM Sale s
            WHERE s.companyId = :companyId
              AND (:status IS NULL OR s.status = :status)
              AND (:paymentStatus IS NULL OR s.paymentStatus = :paymentStatus)
              AND (:cashierId IS NULL OR s.cashierId = :cashierId)
              AND (:mobile IS NULL OR s.customerMobile = :mobile)
              AND (:q IS NULL OR lower(s.invoiceNo) LIKE lower(concat('%', cast(:q as string), '%'))
                   OR lower(coalesce(s.customerName, '')) LIKE lower(concat('%', cast(:q as string), '%')))
            ORDER BY s.createdAt DESC
            """)
    Page<Sale> search(@Param("companyId") UUID companyId, @Param("status") String status,
                      @Param("paymentStatus") String paymentStatus, @Param("cashierId") UUID cashierId,
                      @Param("mobile") String mobile, @Param("q") String q, Pageable pageable);

    Optional<Sale> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<Sale> findByCompanyIdAndInvoiceNo(UUID companyId, String invoiceNo);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sale s WHERE s.id = :id")
    Optional<Sale> lockById(@Param("id") UUID id);
}
