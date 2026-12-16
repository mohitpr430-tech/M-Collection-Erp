package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstTaxLineItemRepository extends JpaRepository<GstTaxLineItem, UUID> {
    List<GstTaxLineItem> findBySnapshotIdOrderByLineNoAsc(UUID snapshotId);
}
