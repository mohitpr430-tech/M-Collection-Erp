package com.mcollection.erp.product.variant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {

    List<ProductVariant> findByProductIdOrderBySizeValueAscColorNameAsc(UUID productId);

    Optional<ProductVariant> findBySku(String sku);

    Optional<ProductVariant> findByProductIdAndSizeValueAndColorNameAndPackaging(
            UUID productId, String sizeValue, String colorName, String packaging);

    boolean existsBySku(String sku);

    long countByProductId(UUID productId);

    @Query("""
            SELECT CASE WHEN COUNT(v) > 0 THEN true ELSE false END
            FROM ProductVariant v
            WHERE v.productId = :productId AND v.status = 'ACTIVE' AND v.sku IS NOT NULL
            """)
    boolean existsActiveVariantWithSku(UUID productId);
}
