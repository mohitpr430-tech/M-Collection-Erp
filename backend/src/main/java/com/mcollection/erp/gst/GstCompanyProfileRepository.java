package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstCompanyProfileRepository extends JpaRepository<GstCompanyProfile, UUID> {
    Optional<GstCompanyProfile> findByCompanyId(UUID companyId);
}
