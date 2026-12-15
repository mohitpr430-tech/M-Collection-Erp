package com.mcollection.erp.product.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface VariantCostStateRepository extends JpaRepository<VariantCostState, UUID> {

    Optional<VariantCostState> findByVariantId(UUID variantId);
}
