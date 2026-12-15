package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, UUID> {

    Page<InventoryMovement> findByVariantIdOrderByPostedAtDescIdDesc(UUID variantId, Pageable pageable);

    Page<InventoryMovement> findByWarehouseIdOrderByPostedAtDescIdDesc(UUID warehouseId, Pageable pageable);
}
