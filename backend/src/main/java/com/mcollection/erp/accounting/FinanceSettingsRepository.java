package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FinanceSettingsRepository extends JpaRepository<FinanceSettings, UUID> {

    Optional<FinanceSettings> findByCompanyId(UUID companyId);
}
