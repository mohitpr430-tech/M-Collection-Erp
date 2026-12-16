package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstAdjustmentDocumentRepository extends JpaRepository<GstAdjustmentDocument, UUID> {
    List<GstAdjustmentDocument> findByCompanyIdAndReturnPeriodOrderByDocDateAsc(UUID companyId, String period);
}
