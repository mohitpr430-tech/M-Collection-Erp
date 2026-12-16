package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** HSN master entry. Codes are entered by administrators with a source reference. */
@Entity
@Table(name = "gst_hsn_master")
public class GstHsnMaster extends VersionedEntity {

    public static final String V_NOT_VERIFIED = "NOT_VERIFIED";
    public static final String V_FORMAT_VALIDATED = "FORMAT_VALIDATED";
    public static final String V_VERIFIED = "VERIFIED";
    public static final String V_INVALID = "INVALID";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 8)
    private String code;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(length = 80)
    private String category;

    @Column(name = "source_reference", length = 200)
    private String sourceReference;

    @Column(name = "verification_status", nullable = false, length = 30)
    private String verificationStatus = V_NOT_VERIFIED;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getCategory() { return category; }
    public void setCategory(String v) { this.category = v; }
    public String getSourceReference() { return sourceReference; }
    public void setSourceReference(String v) { this.sourceReference = v; }
    public String getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(String v) { this.verificationStatus = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
