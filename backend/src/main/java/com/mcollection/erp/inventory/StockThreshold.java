package com.mcollection.erp.inventory;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Per-variant low-stock/reorder thresholds (alerts only; POs are Phase 3). */
@Entity
@Table(name = "stock_thresholds")
public class StockThreshold extends BaseEntity {

    @Column(name = "variant_id", nullable = false, unique = true)
    private UUID variantId;

    @Column(name = "min_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal minQty = BigDecimal.ZERO;

    @Column(name = "reorder_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal reorderQty = BigDecimal.ZERO;

    @Column(name = "preferred_location_id")
    private UUID preferredLocationId;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @Version
    @Column(nullable = false)
    private long version;

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public BigDecimal getMinQty() { return minQty; }
    public void setMinQty(BigDecimal minQty) { this.minQty = minQty; }
    public BigDecimal getReorderQty() { return reorderQty; }
    public void setReorderQty(BigDecimal reorderQty) { this.reorderQty = reorderQty; }
    public UUID getPreferredLocationId() { return preferredLocationId; }
    public void setPreferredLocationId(UUID preferredLocationId) { this.preferredLocationId = preferredLocationId; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID updatedBy) { this.updatedBy = updatedBy; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
}
