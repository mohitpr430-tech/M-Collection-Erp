package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WholesaleQuotationRepository extends JpaRepository<WholesaleQuotation, UUID> {

    @Query("""
            SELECT q FROM WholesaleQuotation q
            WHERE q.companyId = :companyId
              AND (:status IS NULL OR q.status = :status)
              AND (:customerId IS NULL OR q.customerId = :customerId)
              AND (:salespersonId IS NULL OR q.salespersonId = :salespersonId)
            ORDER BY q.createdAt DESC
            """)
    Page<WholesaleQuotation> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                    @Param("customerId") UUID customerId,
                                    @Param("salespersonId") UUID salespersonId, Pageable pageable);

    Optional<WholesaleQuotation> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM WholesaleQuotation q WHERE q.id = :id")
    Optional<WholesaleQuotation> lockById(@Param("id") UUID id);
}