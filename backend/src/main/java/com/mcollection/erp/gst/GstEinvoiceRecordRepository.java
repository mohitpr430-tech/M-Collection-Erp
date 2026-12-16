package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstEinvoiceRecordRepository extends JpaRepository<GstEinvoiceRecord, UUID> {
    Optional<GstEinvoiceRecord> findBySnapshotId(UUID snapshotId);
}
