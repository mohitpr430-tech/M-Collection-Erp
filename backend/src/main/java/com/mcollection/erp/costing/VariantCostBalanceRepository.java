package com.mcollection.erp.costing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VariantCostBalanceRepository extends JpaRepository<VariantCostBalance, UUID> {

    Optional<VariantCostBalance> findByVariantId(UUID variantId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM VariantCostBalance b WHERE b.variantId = :variantId")
    Optional<VariantCostBalance> lockByVariant(@Param("variantId") UUID variantId);
}
