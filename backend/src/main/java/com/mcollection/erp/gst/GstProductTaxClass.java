package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Effective-dated product tax classification; append-only history (never rewritten). */
@Entity
@Table(name = "gst_product_tax_class")
public class GstProductTaxClass extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "hsn_code", nullable = false, length = 8)
    private String hsnCode;

    @Column(nullable = false, length = 20)
    private String classification = "STANDARD";

    @Column(name = "rate_id")
    private UUID rateId;

    @Column(name = "cess_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal cessPct = BigDecimal.ZERO;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_until")
    private LocalDate effectiveUntil;

    @Column(length = 300)
    private String notes;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getProductId() { return productId; }
    public void setProductId(UUID v) { this.productId = v; }
    public String getHsnCode() { return hsnCode; }
    public void setHsnCode(String v) { this.hsnCode = v; }
    public String getClassification() { return classification; }
    public void setClassification(String v) { this.classification = v; }
    public UUID getRateId() { return rateId; }
    public void setRateId(UUID v) { this.rateId = v; }
    public BigDecimal getCessPct() { return cessPct; }
    public void setCessPct(BigDecimal v) { this.cessPct = v; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate v) { this.effectiveFrom = v; }
    public LocalDate getEffectiveUntil() { return effectiveUntil; }
    public void setEffectiveUntil(LocalDate v) { this.effectiveUntil = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
