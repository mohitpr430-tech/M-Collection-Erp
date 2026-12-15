package com.mcollection.erp.grn;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GoodsReceiptLineRepository extends JpaRepository<GoodsReceiptLine, UUID> {
    List<GoodsReceiptLine> findByGrnIdOrderByCreatedAtAsc(UUID grnId);
    List<GoodsReceiptLine> findByIdIn(List<UUID> ids);
}
