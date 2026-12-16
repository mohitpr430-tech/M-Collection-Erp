package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstHsnMasterRepository extends JpaRepository<GstHsnMaster, UUID> {
    Optional<GstHsnMaster> findByCompanyIdAndCode(UUID companyId, String code);
    List<GstHsnMaster> findByCompanyIdOrderByCodeAsc(UUID companyId);
}
