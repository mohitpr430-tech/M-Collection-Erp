package com.mcollection.erp.accounting;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface JournalVoucherRepository extends JpaRepository<JournalVoucher, UUID> {

    Optional<JournalVoucher> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<JournalVoucher> findByCompanyIdAndVoucherNo(UUID companyId, String voucherNo);

    boolean existsByReversalOfId(UUID voucherId);

    @Query("""
        SELECT v FROM JournalVoucher v WHERE v.companyId = :c
          AND (:status IS NULL OR v.status = :status)
          AND (:type IS NULL OR v.voucherType = :type)
          AND (CAST(:from AS date) IS NULL OR v.voucherDate >= :from)
          AND (CAST(:to AS date) IS NULL OR v.voucherDate <= :to)
          AND (:q IS NULL OR LOWER(v.voucherNo) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(v.referenceNo,'')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%'))
               OR LOWER(COALESCE(v.narration,'')) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')))
        """)
    Page<JournalVoucher> search(@Param("c") UUID c, @Param("status") String status,
                                @Param("type") String type, @Param("from") LocalDate from,
                                @Param("to") LocalDate to, @Param("q") String q, Pageable pageable);
}
