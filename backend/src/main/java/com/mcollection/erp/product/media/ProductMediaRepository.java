package com.mcollection.erp.product.media;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductMediaRepository extends JpaRepository<ProductMedia, UUID> {

    List<ProductMedia> findByProductIdOrderBySortOrderAscCreatedAtAsc(UUID productId);

    Optional<ProductMedia> findByIdAndProductId(UUID id, UUID productId);

    Optional<ProductMedia> findByProductIdAndMain(UUID productId, boolean isMain);
}
