package com.mcollection.erp.wholesale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CustomerReceiptRepository extends JpaRepository<CustomerReceipt, UUID> {

    @Query("""
            SELECT r FROM CustomerReceipt r
            WHERE r.companyId = :companyId
              AND (:status IS NULL OR r.status = :status)
              AND (:customerId IS NULL OR r.customerId = :customerId)
            ORDER BY r.createdAt DESC
            """)
    Page<CustomerReceipt> search(@Param("companyId") UUID companyId, @Param("status") String status,
                                 @Param("customerId") UUID customerId, Pageable pageable);

    Optional<CustomerReceipt> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CustomerReceipt r WHERE r.id = :id")
    Optional<CustomerReceipt> lockById(@Param("id") UUID id);
}