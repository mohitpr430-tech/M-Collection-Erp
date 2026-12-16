package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstRateMasterRepository extends JpaRepository<GstRateMaster, UUID> {
    List<GstRateMaster> findByCompanyIdOrderByEffectiveFromDesc(UUID companyId);
    Optional<GstRateMaster> findByIdAndCompanyId(UUID id, UUID companyId);
}
