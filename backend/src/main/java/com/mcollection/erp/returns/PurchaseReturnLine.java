package com.mcollection.erp.returns;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "purchase_return_lines")
public class PurchaseReturnLine extends BaseEntity {

    @Column(name = "return_id", nullable = false)
    private UUID returnId;

    @Column(name = "grn_line_id", nullable = false)
    private UUID grnLineId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "shelf_location_id", nullable = false)
    private UUID shelfLocationId;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 6)
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Column(name = "reason_code", length = 30)
    private String reasonCode;

    public UUID getReturnId() { return returnId; }
    public void setReturnId(UUID returnId) { this.returnId = returnId; }
    public UUID getGrnLineId() { return grnLineId; }
    public void setGrnLineId(UUID grnLineId) { this.grnLineId = grnLineId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public UUID getShelfLocationId() { return shelfLocationId; }
    public void setShelfLocationId(UUID shelfLocationId) { this.shelfLocationId = shelfLocationId; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
}
