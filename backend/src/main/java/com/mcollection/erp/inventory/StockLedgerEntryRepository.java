package com.mcollection.erp.inventory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

public interface StockLedgerEntryRepository extends JpaRepository<StockLedgerEntry, UUID> {

    Page<StockLedgerEntry> findByVariantIdOrderByCreatedAtDescIdDesc(UUID variantId, Pageable pageable);

    Page<StockLedgerEntry> findByWarehouseIdOrderByCreatedAtDescIdDesc(UUID warehouseId, Pageable pageable);

    @Query("""
            SELECT e FROM StockLedgerEntry e
            WHERE (:variantId IS NULL OR e.variantId = :variantId)
              AND (:warehouseId IS NULL OR e.warehouseId = :warehouseId)
              AND (:movementType IS NULL OR e.movementType = :movementType)
            """)
    Page<StockLedgerEntry> search(UUID variantId, UUID warehouseId, String movementType, Pageable pageable);
}
