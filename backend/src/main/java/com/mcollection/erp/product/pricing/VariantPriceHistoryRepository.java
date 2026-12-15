package com.mcollection.erp.product.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VariantPriceHistoryRepository extends JpaRepository<VariantPriceHistory, UUID> {

    List<VariantPriceHistory> findByVariantIdOrderByChangedAtDesc(UUID variantId);
}
