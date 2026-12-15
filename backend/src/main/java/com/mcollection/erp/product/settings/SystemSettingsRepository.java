package com.mcollection.erp.product.settings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SystemSettingsRepository extends JpaRepository<SystemSettings, UUID> {

    Optional<SystemSettings> findBySettingKey(String settingKey);
}
