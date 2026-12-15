package com.mcollection.erp.cashreg;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CashShiftRepository extends JpaRepository<CashShift, UUID> {

    @Query("""
            SELECT s FROM CashShift s
            WHERE s.companyId = :companyId
              AND (:status IS NULL OR s.status = :status)
              AND (:terminalId IS NULL OR s.terminalId = :terminalId)
              AND (:cashierId IS NULL OR s.cashierId = :cashierId)
            ORDER BY s.openedAt DESC
            """)
    Page<CashShift> search(@Param("companyId") UUID companyId, @Param("status") String status,
                           @Param("terminalId") UUID terminalId, @Param("cashierId") UUID cashierId,
                           Pageable pageable);

    Optional<CashShift> findByIdAndCompanyId(UUID id, UUID companyId);

    List<CashShift> findByCompanyIdAndStatus(UUID companyId, String status);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM CashShift s WHERE s.id = :id")
    Optional<CashShift> lockById(@Param("id") UUID id);
}
