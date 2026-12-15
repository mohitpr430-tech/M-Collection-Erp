package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface InventoryAdjustmentRepository extends JpaRepository<InventoryAdjustment, UUID> {

    Page<InventoryAdjustment> findByCompanyIdOrderByCreatedAtDescIdDesc(UUID companyId, Pageable pageable);

    Page<InventoryAdjustment> findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(UUID companyId, String status, Pageable pageable);
}
