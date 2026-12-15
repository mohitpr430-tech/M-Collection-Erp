package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InventoryAdjustmentLineRepository extends JpaRepository<InventoryAdjustmentLine, UUID> {

    List<InventoryAdjustmentLine> findByAdjustmentIdOrderByIdAsc(UUID adjustmentId);
}
