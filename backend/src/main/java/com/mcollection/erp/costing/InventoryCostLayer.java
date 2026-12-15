package com.mcollection.erp.costing;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Preserved purchase batch cost — never rewritten (valuation uses the WAC balance). */
@Entity
@Table(name = "inventory_cost_layers")
public class InventoryCostLayer extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "grn_id", nullable = false)
    private UUID grnId;

    @Column(name = "grn_line_id", nullable = false)
    private UUID grnLineId;

    @Column(name = "origin", length = 20)
    private String origin;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 6)
    private BigDecimal unitCost;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "qty_remaining", nullable = false, precision = 14, scale = 2)
    private BigDecimal qtyRemaining;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "received_at", nullable = false)
    private OffsetDateTime receivedAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public UUID getGrnId() { return grnId; }
    public void setGrnId(UUID grnId) { this.grnId = grnId; }
    public UUID getGrnLineId() { return grnLineId; }
    public void setGrnLineId(UUID grnLineId) { this.grnLineId = grnLineId; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getQtyRemaining() { return qtyRemaining; }
    public void setQtyRemaining(BigDecimal qtyRemaining) { this.qtyRemaining = qtyRemaining; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(OffsetDateTime receivedAt) { this.receivedAt = receivedAt; }
}
