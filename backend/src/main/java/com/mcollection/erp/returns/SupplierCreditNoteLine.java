package com.mcollection.erp.returns;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "supplier_credit_note_lines")
public class SupplierCreditNoteLine extends BaseEntity {

    @Column(name = "credit_note_id", nullable = false)
    private UUID creditNoteId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "unit_rate", nullable = false, precision = 19, scale = 6)
    private BigDecimal unitRate = BigDecimal.ZERO;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount = BigDecimal.ZERO;

    public UUID getCreditNoteId() { return creditNoteId; }
    public void setCreditNoteId(UUID creditNoteId) { this.creditNoteId = creditNoteId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getUnitRate() { return unitRate; }
    public void setUnitRate(BigDecimal unitRate) { this.unitRate = unitRate; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
}
