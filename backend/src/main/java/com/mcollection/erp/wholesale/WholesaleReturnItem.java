package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "wholesale_return_items")
public class WholesaleReturnItem extends BaseEntity {

    @Column(name = "return_id", nullable = false)
    private UUID returnId;

    @Column(name = "invoice_item_id", nullable = false)
    private UUID invoiceItemId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "condition", nullable = false, length = 20)
    private String condition;

    @Column(name = "unit_rate", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitRate = BigDecimal.ZERO;

    @Column(name = "reason_code", length = 30)
    private String reasonCode;

    public UUID getReturnId() { return returnId; }
    public void setReturnId(UUID v) { this.returnId = v; }
    public UUID getInvoiceItemId() { return invoiceItemId; }
    public void setInvoiceItemId(UUID v) { this.invoiceItemId = v; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }
    public String getCondition() { return condition; }
    public void setCondition(String v) { this.condition = v; }
    public BigDecimal getUnitRate() { return unitRate; }
    public void setUnitRate(BigDecimal v) { this.unitRate = v; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String v) { this.reasonCode = v; }
}
