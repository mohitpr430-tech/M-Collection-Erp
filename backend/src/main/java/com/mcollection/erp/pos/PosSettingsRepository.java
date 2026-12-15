package com.mcollection.erp.pos;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PosSettingsRepository extends JpaRepository<PosSettings, UUID> {
    Optional<PosSettings> findByCompanyId(UUID companyId);
}
