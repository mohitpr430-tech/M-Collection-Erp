package com.mcollection.erp.product.pricing;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Immutable ledger of cost movements for the perpetual moving weighted
 * average engine. Postings begin in Phase 3 (purchase receipts); Phase 1
 * only prepares the architecture. Never rewritten after posting.
 */
@Entity
@Table(name = "cost_transactions")
public class CostTransaction extends BaseEntity {

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "tx_type", nullable = false, length = 30)
    private String txType; // PURCHASE_RECEIPT | SALE_CONSUMPTION | COST_ADJUSTMENT

    @Column(nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal qty;

    @Column(name = "unit_cost", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal unitCost;

    @Column(name = "total_cost", nullable = false, columnDefinition = "numeric(19,4)")
    private BigDecimal totalCost;

    @Column(nullable = false, columnDefinition = "char(3)")
    private String currency = "INR";

    @Column(name = "reference_type", length = 40)
    private String referenceType;

    @Column(name = "reference_id")
    private UUID referenceId;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "posted_at", nullable = false)
    private OffsetDateTime postedAt = OffsetDateTime.now();

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getTxType() { return txType; }
    public void setTxType(String txType) { this.txType = txType; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
    public BigDecimal getTotalCost() { return totalCost; }
    public void setTotalCost(BigDecimal totalCost) { this.totalCost = totalCost; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getReferenceType() { return referenceType; }
    public void setReferenceType(String referenceType) { this.referenceType = referenceType; }
    public UUID getReferenceId() { return referenceId; }
    public void setReferenceId(UUID referenceId) { this.referenceId = referenceId; }
    public UUID getPostedBy() { return postedBy; }
    public void setPostedBy(UUID postedBy) { this.postedBy = postedBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime postedAt) { this.postedAt = postedAt; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
}
