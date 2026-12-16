package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstPurchaseRecordRepository extends JpaRepository<GstPurchaseRecord, UUID> {
    Optional<GstPurchaseRecord> findByIdAndCompanyId(UUID id, UUID companyId);
    List<GstPurchaseRecord> findByCompanyIdAndReturnPeriodOrderBySupplierInvoiceDateAsc(UUID companyId, String period);
}
