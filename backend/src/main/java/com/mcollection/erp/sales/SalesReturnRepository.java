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

public interface SalesReturnRepository extends JpaRepository<SalesReturn, UUID> {

    @Query("""
            SELECT r FROM SalesReturn r
            WHERE r.companyId = :companyId
              AND (:status IS NULL OR r.status = :status)
              AND (:saleId IS NULL OR r.saleId = :saleId)
            ORDER BY r.createdAt DESC
            """)
    Page<SalesReturn> search(@Param("companyId") UUID companyId, @Param("status") String status,
                             @Param("saleId") UUID saleId, Pageable pageable);

    List<SalesReturn> findBySaleIdOrderByCreatedAtDesc(UUID saleId);

    Optional<SalesReturn> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM SalesReturn r WHERE r.id = :id")
    Optional<SalesReturn> lockById(@Param("id") UUID id);
}
