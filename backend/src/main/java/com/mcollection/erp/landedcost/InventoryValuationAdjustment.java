package com.mcollection.erp.landedcost;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Posted value-only WAC adjustment traceable to its charge. */
@Entity
@Table(name = "inventory_valuation_adjustments")
public class InventoryValuationAdjustment extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "charge_id")
    private UUID chargeId;

    @Column(name = "delta_value", nullable = false, precision = 19, scale = 4)
    private BigDecimal deltaValue;

    @Column(name = "reason", nullable = false, length = 300)
    private String reason;

    @Column(name = "reference_no", length = 60)
    private String referenceNo;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "posted_at", nullable = false)
    private OffsetDateTime postedAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public UUID getChargeId() { return chargeId; }
    public void setChargeId(UUID chargeId) { this.chargeId = chargeId; }
    public BigDecimal getDeltaValue() { return deltaValue; }
    public void setDeltaValue(BigDecimal deltaValue) { this.deltaValue = deltaValue; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getReferenceNo() { return referenceNo; }
    public void setReferenceNo(String referenceNo) { this.referenceNo = referenceNo; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public OffsetDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(OffsetDateTime postedAt) { this.postedAt = postedAt; }
}
