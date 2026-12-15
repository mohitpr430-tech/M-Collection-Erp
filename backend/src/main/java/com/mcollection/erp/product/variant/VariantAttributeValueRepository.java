package com.mcollection.erp.product.variant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VariantAttributeValueRepository extends JpaRepository<VariantAttributeValue, UUID> {

    List<VariantAttributeValue> findByVariantId(UUID variantId);

    void deleteByVariantId(UUID variantId);
}
