package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Effective-dated GST rate rule. Only APPROVED/ACTIVE rules resolve at posting. */
@Entity
@Table(name = "gst_rate_master")
public class GstRateMaster extends VersionedEntity {

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_PENDING = "PENDING_APPROVAL";
    public static final String ST_APPROVED = "APPROVED";
    public static final String ST_ACTIVE = "ACTIVE";
    public static final String ST_EXPIRED = "EXPIRED";
    public static final String ST_DISABLED = "DISABLED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "tax_category", nullable = false, length = 40)
    private String taxCategory;

    @Column(name = "cgst_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal cgstPct = BigDecimal.ZERO;

    @Column(name = "sgst_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal sgstPct = BigDecimal.ZERO;

    @Column(name = "igst_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal igstPct = BigDecimal.ZERO;

    @Column(name = "utgst_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal utgstPct = BigDecimal.ZERO;

    @Column(name = "cess_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal cessPct = BigDecimal.ZERO;

    @Column(name = "supply_type", nullable = false, length = 10)
    private String supplyType = "ANY";

    @Column(name = "tax_treatment", nullable = false, length = 30)
    private String taxTreatment = "STANDARD";

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_until")
    private LocalDate effectiveUntil;

    @Column(name = "source_reference", length = 300)
    private String sourceReference;

    @Column(name = "verification_status", nullable = false, length = 30)
    private String verificationStatus = "NOT_VERIFIED";

    @Column(nullable = false, length = 20)
    private String status = ST_DRAFT;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getTaxCategory() { return taxCategory; }
    public void setTaxCategory(String v) { this.taxCategory = v; }
    public BigDecimal getCgstPct() { return cgstPct; }
    public void setCgstPct(BigDecimal v) { this.cgstPct = v; }
    public BigDecimal getSgstPct() { return sgstPct; }
    public void setSgstPct(BigDecimal v) { this.sgstPct = v; }
    public BigDecimal getIgstPct() { return igstPct; }
    public void setIgstPct(BigDecimal v) { this.igstPct = v; }
    public BigDecimal getUtgstPct() { return utgstPct; }
    public void setUtgstPct(BigDecimal v) { this.utgstPct = v; }
    public BigDecimal getCessPct() { return cessPct; }
    public void setCessPct(BigDecimal v) { this.cessPct = v; }
    public String getSupplyType() { return supplyType; }
    public void setSupplyType(String v) { this.supplyType = v; }
    public String getTaxTreatment() { return taxTreatment; }
    public void setTaxTreatment(String v) { this.taxTreatment = v; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate v) { this.effectiveFrom = v; }
    public LocalDate getEffectiveUntil() { return effectiveUntil; }
    public void setEffectiveUntil(LocalDate v) { this.effectiveUntil = v; }
    public String getSourceReference() { return sourceReference; }
    public void setSourceReference(String v) { this.sourceReference = v; }
    public String getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(String v) { this.verificationStatus = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
    public UUID getApprovedBy() { return approvedBy; }
    public void setApprovedBy(UUID v) { this.approvedBy = v; }
    public OffsetDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(OffsetDateTime v) { this.approvedAt = v; }
}
