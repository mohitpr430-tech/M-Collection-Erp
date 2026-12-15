package com.mcollection.erp.landedcost;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface InventoryValuationAdjustmentRepository extends JpaRepository<InventoryValuationAdjustment, UUID> {
}
