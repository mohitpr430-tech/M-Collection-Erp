package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstInvoiceSnapshotRepository extends JpaRepository<GstInvoiceSnapshot, UUID> {
    Optional<GstInvoiceSnapshot> findBySourceTypeAndSourceId(String sourceType, UUID sourceId);
    Optional<GstInvoiceSnapshot> findByIdAndCompanyId(UUID id, UUID companyId);
}
