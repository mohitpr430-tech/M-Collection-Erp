package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChartOfAccountRepository extends JpaRepository<ChartOfAccount, UUID> {

    Optional<ChartOfAccount> findByCompanyIdAndCode(UUID companyId, String code);

    Optional<ChartOfAccount> findByIdAndCompanyId(UUID id, UUID companyId);

    List<ChartOfAccount> findByCompanyIdOrderByCode(UUID companyId);

    List<ChartOfAccount> findByCompanyIdAndActiveTrueOrderByCode(UUID companyId);
}
