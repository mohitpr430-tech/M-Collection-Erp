package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstAccountMappingRepository extends JpaRepository<GstAccountMapping, UUID> {
    List<GstAccountMapping> findByCompanyId(UUID companyId);
    Optional<GstAccountMapping> findByCompanyIdAndMappingKey(UUID companyId, String mappingKey);
}
