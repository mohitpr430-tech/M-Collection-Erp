package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A GST registration of the company. verification_status is operator-controlled:
 * local validation can only set NOT_VERIFIED or FORMAT_VALIDATED — never VERIFIED.
 */
@Entity
@Table(name = "gst_registrations")
public class GstRegistration extends VersionedEntity {

    public static final String V_NOT_VERIFIED = "NOT_VERIFIED";
    public static final String V_FORMAT_VALIDATED = "FORMAT_VALIDATED";
    public static final String V_VERIFICATION_PENDING = "VERIFICATION_PENDING";
    public static final String V_VERIFIED = "VERIFIED";
    public static final String V_INVALID = "INVALID";
    public static final String V_INACTIVE = "INACTIVE";

    public static final String T_REGULAR = "REGULAR";
    public static final String T_COMPOSITION = "COMPOSITION";
    public static final String T_UNREGISTERED = "UNREGISTERED";
    public static final String T_CONSUMER = "CONSUMER";
    public static final String T_OTHER = "OTHER";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 15)
    private String gstin;

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "trade_name", length = 200)
    private String tradeName;

    @Column(name = "registration_type", nullable = false, length = 30)
    private String registrationType = T_REGULAR;

    @Column(length = 80)
    private String state;

    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(length = 400)
    private String address;

    @Column(name = "registration_date")
    private LocalDate registrationDate;

    @Column(name = "verification_status", nullable = false, length = 30)
    private String verificationStatus = V_NOT_VERIFIED;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getGstin() { return gstin; }
    public void setGstin(String v) { this.gstin = v; }
    public String getLegalName() { return legalName; }
    public void setLegalName(String v) { this.legalName = v; }
    public String getTradeName() { return tradeName; }
    public void setTradeName(String v) { this.tradeName = v; }
    public String getRegistrationType() { return registrationType; }
    public void setRegistrationType(String v) { this.registrationType = v; }
    public String getState() { return state; }
    public void setState(String v) { this.state = v; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String v) { this.stateCode = v; }
    public String getAddress() { return address; }
    public void setAddress(String v) { this.address = v; }
    public LocalDate getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(LocalDate v) { this.registrationDate = v; }
    public String getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(String v) { this.verificationStatus = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean v) { this.isDefault = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
