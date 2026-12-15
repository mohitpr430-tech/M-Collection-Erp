package com.mcollection.erp.landedcost;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Preserved allocation detail: one row per (charge × GRN line). */
@Entity
@Table(name = "landed_cost_allocations")
public class LandedCostAllocation extends BaseEntity {

    @Column(name = "charge_id", nullable = false)
    private UUID chargeId;

    @Column(name = "grn_line_id", nullable = false)
    private UUID grnLineId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "allocated_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal allocatedAmount;

    @Column(name = "method", nullable = false, length = 20)
    private String method;

    @Column(name = "is_manual", nullable = false)
    private boolean manual;

    @Column(name = "override_reason", length = 400)
    private String overrideReason;

    public UUID getChargeId() { return chargeId; }
    public void setChargeId(UUID chargeId) { this.chargeId = chargeId; }
    public UUID getGrnLineId() { return grnLineId; }
    public void setGrnLineId(UUID grnLineId) { this.grnLineId = grnLineId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public BigDecimal getAllocatedAmount() { return allocatedAmount; }
    public void setAllocatedAmount(BigDecimal allocatedAmount) { this.allocatedAmount = allocatedAmount; }
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }
    public boolean isManual() { return manual; }
    public void setManual(boolean manual) { this.manual = manual; }
    public String getOverrideReason() { return overrideReason; }
    public void setOverrideReason(String overrideReason) { this.overrideReason = overrideReason; }
}
