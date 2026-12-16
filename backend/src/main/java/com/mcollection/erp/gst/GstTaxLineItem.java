package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Per-line detail of an immutable tax snapshot. */
@Entity
@Table(name = "gst_tax_line_items")
public class GstTaxLineItem extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "hsn_code", length = 8)
    private String hsnCode;

    @Column(length = 200)
    private String description;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal qty = BigDecimal.ONE;

    @Column(nullable = false, length = 12)
    private String uom = "NOS";

    @Column(name = "unit_rate", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitRate = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal discount = BigDecimal.ZERO;

    @Column(name = "taxable_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal taxableValue;

    @Column(name = "rate_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal ratePct = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal sgst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal igst = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cess = BigDecimal.ZERO;

    @Column(name = "pos_state_code", length = 2)
    private String posStateCode;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getSnapshotId() { return snapshotId; }
    public void setSnapshotId(UUID v) { this.snapshotId = v; }
    public Integer getLineNo() { return lineNo; }
    public void setLineNo(Integer v) { this.lineNo = v; }
    public String getHsnCode() { return hsnCode; }
    public void setHsnCode(String v) { this.hsnCode = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }
    public String getUom() { return uom; }
    public void setUom(String v) { this.uom = v; }
    public BigDecimal getUnitRate() { return unitRate; }
    public void setUnitRate(BigDecimal v) { this.unitRate = v; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal v) { this.discount = v; }
    public BigDecimal getTaxableValue() { return taxableValue; }
    public void setTaxableValue(BigDecimal v) { this.taxableValue = v; }
    public BigDecimal getRatePct() { return ratePct; }
    public void setRatePct(BigDecimal v) { this.ratePct = v; }
    public BigDecimal getCgst() { return cgst; }
    public void setCgst(BigDecimal v) { this.cgst = v; }
    public BigDecimal getSgst() { return sgst; }
    public void setSgst(BigDecimal v) { this.sgst = v; }
    public BigDecimal getIgst() { return igst; }
    public void setIgst(BigDecimal v) { this.igst = v; }
    public BigDecimal getCess() { return cess; }
    public void setCess(BigDecimal v) { this.cess = v; }
    public String getPosStateCode() { return posStateCode; }
    public void setPosStateCode(String v) { this.posStateCode = v; }
}
