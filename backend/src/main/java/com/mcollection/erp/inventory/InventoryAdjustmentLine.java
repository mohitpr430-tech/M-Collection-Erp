package com.mcollection.erp.inventory;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** One adjustment line: before/after quantities for a variant at a location. */
@Entity
@Table(name = "inventory_adjustment_lines")
public class InventoryAdjustmentLine extends BaseEntity {

    @Column(name = "adjustment_id", nullable = false)
    private UUID adjustmentId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "location_id", nullable = false)
    private UUID locationId;

    @Column(name = "stock_status", nullable = false, length = 20)
    private String stockStatus = "SELLABLE";

    @Column(name = "current_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal currentQty;

    @Column(name = "new_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal newQty;

    @Column(name = "delta_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal deltaQty;

    public UUID getAdjustmentId() { return adjustmentId; }
    public void setAdjustmentId(UUID adjustmentId) { this.adjustmentId = adjustmentId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID locationId) { this.locationId = locationId; }
    public String getStockStatus() { return stockStatus; }
    public void setStockStatus(String stockStatus) { this.stockStatus = stockStatus; }
    public BigDecimal getCurrentQty() { return currentQty; }
    public void setCurrentQty(BigDecimal currentQty) { this.currentQty = currentQty; }
    public BigDecimal getNewQty() { return newQty; }
    public void setNewQty(BigDecimal newQty) { this.newQty = newQty; }
    public BigDecimal getDeltaQty() { return deltaQty; }
    public void setDeltaQty(BigDecimal deltaQty) { this.deltaQty = deltaQty; }
}
