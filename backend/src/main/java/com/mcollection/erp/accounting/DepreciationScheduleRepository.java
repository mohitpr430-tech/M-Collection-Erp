package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepreciationScheduleRepository extends JpaRepository<DepreciationSchedule, UUID> {

    Optional<DepreciationSchedule> findByAssetIdAndPeriodStart(UUID assetId, LocalDate periodStart);

    List<DepreciationSchedule> findByCompanyIdAndStatusOrderByPeriodStartAsc(UUID companyId, String status);
}
