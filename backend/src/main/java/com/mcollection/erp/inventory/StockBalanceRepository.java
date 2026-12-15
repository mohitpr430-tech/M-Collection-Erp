package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockBalanceRepository extends JpaRepository<StockBalance, UUID> {

    Optional<StockBalance> findByVariantIdAndLocationIdAndStockStatus(UUID variantId, UUID locationId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM StockBalance b WHERE b.id = :id")
    Optional<StockBalance> findByIdForUpdate(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM StockBalance b WHERE b.variantId = :variantId AND b.locationId IN :locationIds ORDER BY b.locationId ASC")
    List<StockBalance> lockByVariantAndLocations(UUID variantId, List<UUID> locationIds);

    List<StockBalance> findByVariantIdOrderByLocationIdAscStockStatusAsc(UUID variantId);

    List<StockBalance> findByLocationIdAndStockStatus(UUID locationId, String status);

    @Query("SELECT COALESCE(SUM(b.onHandQty - b.reservedQty), 0) FROM StockBalance b " +
           "WHERE b.variantId = :variantId AND b.stockStatus = 'SELLABLE'")
    java.math.BigDecimal totalAvailable(UUID variantId);

    @Query("SELECT COALESCE(SUM(b.onHandQty), 0) FROM StockBalance b " +
           "WHERE b.variantId = :variantId AND b.stockStatus = 'SELLABLE'")
    java.math.BigDecimal totalSellableOnHand(UUID variantId);

    @Query("SELECT COALESCE(SUM(b.reservedQty), 0) FROM StockBalance b " +
           "WHERE b.variantId = :variantId AND b.stockStatus = 'SELLABLE'")
    java.math.BigDecimal totalReserved(UUID variantId);
}
