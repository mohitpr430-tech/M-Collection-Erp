package com.mcollection.erp.warehouse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WarehouseLocationRepository extends JpaRepository<WarehouseLocation, UUID> {

    @Query("SELECT l FROM WarehouseLocation l WHERE l.warehouse.id = :warehouseId AND lower(l.code) = lower(:code)")
    Optional<WarehouseLocation> findByWarehouseAndCode(UUID warehouseId, String code);

    @Query("SELECT count(l) > 0 FROM WarehouseLocation l WHERE l.warehouse.id = :warehouseId AND lower(l.code) = lower(:code)")
    boolean existsByWarehouseAndCode(UUID warehouseId, String code);

    List<WarehouseLocation> findByWarehouseIdOrderBySortOrderAscCodeAsc(UUID warehouseId);

    List<WarehouseLocation> findByParentIdOrderBySortOrderAscCodeAsc(UUID parentId);

    @Query("SELECT l FROM WarehouseLocation l WHERE l.parent.id = :parentId AND l.locationType = :type")
    List<WarehouseLocation> findChildrenByType(UUID parentId, String type);

    @Query("SELECT l FROM WarehouseLocation l WHERE l.warehouse.id = :warehouseId AND l.locationType = :type ORDER BY l.sortOrder ASC, l.code ASC")
    List<WarehouseLocation> findByWarehouseAndType(UUID warehouseId, String type);

    @Query("SELECT l FROM WarehouseLocation l JOIN FETCH l.warehouse WHERE l.id = :id")
    Optional<WarehouseLocation> findWithWarehouse(UUID id);
}
