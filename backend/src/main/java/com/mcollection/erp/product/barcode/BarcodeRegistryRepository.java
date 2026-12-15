package com.mcollection.erp.product.barcode;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BarcodeRegistryRepository extends JpaRepository<BarcodeRegistry, UUID> {

    List<BarcodeRegistry> findByVariantIdOrderByGeneratedAtDesc(UUID variantId);

    Optional<BarcodeRegistry> findByCode(String code);

    Optional<BarcodeRegistry> findByVariantIdAndPrimaryAndActive(UUID variantId, boolean isPrimary, boolean isActive);
}
