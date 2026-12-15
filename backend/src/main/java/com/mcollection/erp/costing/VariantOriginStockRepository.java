package com.mcollection.erp.costing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VariantOriginStockRepository extends JpaRepository<VariantOriginStock, UUID> {

    Optional<VariantOriginStock> findByVariantIdAndOrigin(UUID variantId, String origin);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM VariantOriginStock o WHERE o.variantId = :variantId AND o.origin = :origin")
    Optional<VariantOriginStock> lockByVariantAndOrigin(@Param("variantId") UUID variantId,
                                                        @Param("origin") String origin);
}
