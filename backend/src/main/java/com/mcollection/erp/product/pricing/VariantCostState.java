package com.mcollection.erp.product.pricing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Moving weighted-average cost state per variant (postings in Phase 3). PK = variant_id. */
@Entity
@Table(name = "variant_cost_state")
public class VariantCostState {

    @Id
    @Column(name = "variant_id")
    private UUID variantId;

    @Column(nullable = false, columnDefinition = "char(3)")
    private String currency = "INR";

    @Column(name = "avg_cost", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal avgCost = BigDecimal.ZERO;

    @Column(name = "last_cost", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal lastCost = BigDecimal.ZERO;

    @Column(name = "total_received_qty", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal totalReceivedQty = BigDecimal.ZERO;

    @Column(name = "total_received_value", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal totalReceivedValue = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getAvgCost() { return avgCost; }
    public void setAvgCost(BigDecimal avgCost) { this.avgCost = avgCost; }
    public BigDecimal getLastCost() { return lastCost; }
    public void setLastCost(BigDecimal lastCost) { this.lastCost = lastCost; }
    public BigDecimal getTotalReceivedQty() { return totalReceivedQty; }
    public void setTotalReceivedQty(BigDecimal totalReceivedQty) { this.totalReceivedQty = totalReceivedQty; }
    public BigDecimal getTotalReceivedValue() { return totalReceivedValue; }
    public void setTotalReceivedValue(BigDecimal totalReceivedValue) { this.totalReceivedValue = totalReceivedValue; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
