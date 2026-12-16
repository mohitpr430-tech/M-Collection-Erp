package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface Gst2bRecordRepository extends JpaRepository<Gst2bRecord, UUID> {
    List<Gst2bRecord> findByImportIdOrderBySupplierGstinAsc(UUID importId);
}
