package com.mcollection.erp.costing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VariantCostHistoryRepository extends JpaRepository<VariantCostHistory, UUID> {
    Page<VariantCostHistory> findByVariantIdOrderByOccurredAtDesc(UUID variantId, Pageable pageable);
}
