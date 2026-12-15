package com.mcollection.erp.costing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface InventoryCostLayerRepository extends JpaRepository<InventoryCostLayer, UUID> {

    List<InventoryCostLayer> findByVariantIdOrderByReceivedAtDesc(UUID variantId);

    List<InventoryCostLayer> findByGrnLineId(UUID grnLineId);

    @Query("""
            SELECT l FROM InventoryCostLayer l
            WHERE l.companyId = :companyId
              AND (:variantId IS NULL OR l.variantId = :variantId)
              AND (:grnId IS NULL OR l.grnId = :grnId)
            ORDER BY l.receivedAt DESC
            """)
    Page<InventoryCostLayer> search(@Param("companyId") UUID companyId,
                                    @Param("variantId") UUID variantId,
                                    @Param("grnId") UUID grnId, Pageable pageable);
}
