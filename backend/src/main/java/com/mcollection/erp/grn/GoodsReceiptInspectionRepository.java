package com.mcollection.erp.grn;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GoodsReceiptInspectionRepository extends JpaRepository<GoodsReceiptInspection, UUID> {
    List<GoodsReceiptInspection> findByGrnLineIdOrderByInspectedAtAsc(UUID grnLineId);
}
