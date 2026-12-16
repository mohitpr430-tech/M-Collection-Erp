package com.mcollection.erp.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IntegrationMasterKeyRepository extends JpaRepository<IntegrationMasterKey, UUID> {
    Optional<IntegrationMasterKey> findTopByKeyVersionOrderByKeyVersionDesc(Integer keyVersion);
    Optional<IntegrationMasterKey> findFirstByOrderByKeyVersionDesc();
}