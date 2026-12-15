package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockCountLineRepository extends JpaRepository<StockCountLine, UUID> {

    List<StockCountLine> findBySessionIdOrderByIdAsc(UUID sessionId);

    Optional<StockCountLine> findBySessionIdAndVariantIdAndLocationIdAndStockStatus(
            UUID sessionId, UUID variantId, UUID locationId, String stockStatus);
}
