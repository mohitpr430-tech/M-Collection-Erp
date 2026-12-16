package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountingSourceMappingRepository extends JpaRepository<AccountingSourceMapping, UUID> {

    List<AccountingSourceMapping> findByCompanyIdAndActiveTrue(UUID companyId);

    Optional<AccountingSourceMapping> findByCompanyIdAndSourceTypeAndEventTypeAndSlot(
            UUID companyId, String sourceType, String eventType, String slot);

    List<AccountingSourceMapping> findByCompanyIdOrderBySourceTypeAsc(UUID companyId);
}
