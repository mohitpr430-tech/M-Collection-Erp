package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Company GST profile (1:1). No GSTIN here — registrations hold GSTINs. */
@Entity
@Table(name = "gst_company_profiles")
public class GstCompanyProfile extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "trade_name", length = 200)
    private String tradeName;

    @Column(length = 10)
    private String pan;

    @Column(length = 80)
    private String state;

    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(name = "registered_address", length = 400)
    private String registeredAddress;

    @Column(name = "principal_place", length = 400)
    private String principalPlace;

    @Column(name = "return_frequency", nullable = false, length = 20)
    private String returnFrequency = "MONTHLY";

    @Column(name = "composition_scheme", nullable = false)
    private boolean compositionScheme;

    @Column(name = "einvoice_applicable", nullable = false)
    private boolean einvoiceApplicable;

    @Column(name = "einvoice_threshold", nullable = false, precision = 18, scale = 4)
    private BigDecimal einvoiceThreshold = new BigDecimal("500000000");

    @Column(name = "ewaybill_applicable", nullable = false)
    private boolean ewaybillApplicable;

    @Column(name = "ewaybill_threshold", nullable = false, precision = 18, scale = 4)
    private BigDecimal ewaybillThreshold = new BigDecimal("50000");

    @Column(name = "b2c_large_threshold", nullable = false, precision = 18, scale = 4)
    private BigDecimal b2cLargeThreshold = new BigDecimal("100000");

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getLegalName() { return legalName; }
    public void setLegalName(String v) { this.legalName = v; }
    public String getTradeName() { return tradeName; }
    public void setTradeName(String v) { this.tradeName = v; }
    public String getPan() { return pan; }
    public void setPan(String v) { this.pan = v; }
    public String getState() { return state; }
    public void setState(String v) { this.state = v; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String v) { this.stateCode = v; }
    public String getRegisteredAddress() { return registeredAddress; }
    public void setRegisteredAddress(String v) { this.registeredAddress = v; }
    public String getPrincipalPlace() { return principalPlace; }
    public void setPrincipalPlace(String v) { this.principalPlace = v; }
    public String getReturnFrequency() { return returnFrequency; }
    public void setReturnFrequency(String v) { this.returnFrequency = v; }
    public boolean isCompositionScheme() { return compositionScheme; }
    public void setCompositionScheme(boolean v) { this.compositionScheme = v; }
    public boolean isEinvoiceApplicable() { return einvoiceApplicable; }
    public void setEinvoiceApplicable(boolean v) { this.einvoiceApplicable = v; }
    public BigDecimal getEinvoiceThreshold() { return einvoiceThreshold; }
    public void setEinvoiceThreshold(BigDecimal v) { this.einvoiceThreshold = v; }
    public boolean isEwaybillApplicable() { return ewaybillApplicable; }
    public void setEwaybillApplicable(boolean v) { this.ewaybillApplicable = v; }
    public BigDecimal getEwaybillThreshold() { return ewaybillThreshold; }
    public void setEwaybillThreshold(BigDecimal v) { this.ewaybillThreshold = v; }
    public BigDecimal getB2cLargeThreshold() { return b2cLargeThreshold; }
    public void setB2cLargeThreshold(BigDecimal v) { this.b2cLargeThreshold = v; }
}
