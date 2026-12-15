package com.mcollection.erp.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductAttributeValueRepository extends JpaRepository<ProductAttributeValue, UUID> {

    List<ProductAttributeValue> findByProductId(UUID productId);

    Optional<ProductAttributeValue> findByProductIdAndAttributeId(UUID productId, UUID attributeId);

    void deleteByProductId(UUID productId);

    @Query("SELECT COUNT(pav) FROM ProductAttributeValue pav WHERE pav.optionId = :optionId")
    long countByOptionId(UUID optionId);
}
