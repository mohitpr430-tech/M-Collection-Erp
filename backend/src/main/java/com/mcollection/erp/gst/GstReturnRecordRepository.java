package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstReturnRecordRepository extends JpaRepository<GstReturnRecord, UUID> {
    Optional<GstReturnRecord> findByPeriodIdAndSection(UUID periodId, String section);
    List<GstReturnRecord> findByPeriodIdOrderBySectionAsc(UUID periodId);
}
