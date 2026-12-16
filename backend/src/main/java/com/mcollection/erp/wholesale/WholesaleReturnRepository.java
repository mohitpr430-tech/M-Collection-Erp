package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WholesaleReturnRepository extends JpaRepository<WholesaleReturn, UUID> {

    @Query("""
            SELECT r FROM WholesaleReturn r
            WHERE r.companyId = :companyId
              AND (:status IS NULL OR r.status = :status)
              AND (:invoiceId IS NULL OR r.invoiceId = :invoiceId)
            ORDER BY r.createdAt DESC
            """)
    Page<WholesaleReturn> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                 @Param("invoiceId") UUID invoiceId, Pageable pageable);

    Optional<WholesaleReturn> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM WholesaleReturn r WHERE r.id = :id")
    Optional<WholesaleReturn> lockById(@Param("id") UUID id);
}