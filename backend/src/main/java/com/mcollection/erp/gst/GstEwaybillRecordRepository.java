package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstEwaybillRecordRepository extends JpaRepository<GstEwaybillRecord, UUID> {
    Optional<GstEwaybillRecord> findByIdAndCompanyId(UUID id, UUID companyId);
    List<GstEwaybillRecord> findTop50ByCompanyIdOrderByCreatedAtDesc(UUID companyId);
}
