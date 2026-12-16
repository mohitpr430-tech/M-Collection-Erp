package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_reconciliation_logs")
public class ChannelReconciliationLog extends BaseEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "kind", length = 20)
    private String kind;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "external_ref", nullable = false, length = 120)
    private String externalRef;

    @Column(name = "expected_value", nullable = false, precision = 19, scale = 4)
    private BigDecimal expectedValue;

    @Column(name = "external_value", nullable = false, precision = 19, scale = 4)
    private BigDecimal externalValue;

    @Column(name = "discrepancy", nullable = false, precision = 19, scale = 4)
    private BigDecimal discrepancy;

    @Column(name = "notes", nullable = false, length = 500)
    private String notes;

    @Column(name = "reconciled_at")
    private OffsetDateTime reconciledAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getKind() { return kind; }
    public void setKind(String v) { this.kind = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public String getExternalRef() { return externalRef; }
    public void setExternalRef(String v) { this.externalRef = v; }

    public BigDecimal getExpectedValue() { return expectedValue; }
    public void setExpectedValue(BigDecimal v) { this.expectedValue = v; }

    public BigDecimal getExternalValue() { return externalValue; }
    public void setExternalValue(BigDecimal v) { this.externalValue = v; }

    public BigDecimal getDiscrepancy() { return discrepancy; }
    public void setDiscrepancy(BigDecimal v) { this.discrepancy = v; }

    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }

    public OffsetDateTime getReconciledAt() { return reconciledAt; }
    public void setReconciledAt(OffsetDateTime v) { this.reconciledAt = v; }
}
