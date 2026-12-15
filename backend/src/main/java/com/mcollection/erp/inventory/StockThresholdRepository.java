package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StockThresholdRepository extends JpaRepository<StockThreshold, UUID> {

    Optional<StockThreshold> findByVariantId(UUID variantId);
}
