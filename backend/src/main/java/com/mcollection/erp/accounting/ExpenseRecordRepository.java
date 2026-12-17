package com.mcollection.erp.accounting;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ExpenseRecordRepository extends JpaRepository<ExpenseRecord, UUID> {

    Optional<ExpenseRecord> findByIdAndCompanyId(UUID id, UUID companyId);

    @Query("""
        SELECT e FROM ExpenseRecord e WHERE e.companyId = :c
          AND (:status IS NULL OR e.status = :status)
          AND (:q IS NULL OR LOWER(e.expenseNo) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(e.payee,'')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(e.category,'')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')))
        """)
    Page<ExpenseRecord> search(@Param("c") UUID c, @Param("status") String status,
                               @Param("q") String q, Pageable pageable);
}
