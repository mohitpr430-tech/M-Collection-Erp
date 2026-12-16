package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountingPeriodRepository extends JpaRepository<AccountingPeriod, UUID> {

    Optional<AccountingPeriod> findByCompanyIdAndStartDate(UUID companyId, LocalDate startDate);

    List<AccountingPeriod> findByCompanyIdOrderByStartDateAsc(UUID companyId);

    @Query("SELECT p FROM AccountingPeriod p WHERE p.companyId = :c AND p.startDate <= :d AND p.endDate >= :d")
    Optional<AccountingPeriod> findCovering(@Param("c") UUID companyId, @Param("d") LocalDate date);

    boolean existsByCompanyIdAndStatus(UUID companyId, String status);
}
