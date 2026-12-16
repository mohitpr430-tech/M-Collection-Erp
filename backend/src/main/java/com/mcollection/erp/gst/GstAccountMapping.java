package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** GST-facing account mapping (seeded from Phase 7 COA; remappable). */
@Entity
@Table(name = "gst_account_mappings")
public class GstAccountMapping extends VersionedEntity {

    public static final String OUTPUT_CGST = "OUTPUT_CGST";
    public static final String OUTPUT_SGST = "OUTPUT_SGST";
    public static final String OUTPUT_IGST = "OUTPUT_IGST";
    public static final String OUTPUT_CESS = "OUTPUT_CESS";
    public static final String INPUT_CGST = "INPUT_CGST";
    public static final String INPUT_SGST = "INPUT_SGST";
    public static final String INPUT_IGST = "INPUT_IGST";
    public static final String INPUT_CESS = "INPUT_CESS";
    public static final String GST_PAYABLE = "GST_PAYABLE";
    public static final String GST_RECEIVABLE = "GST_RECEIVABLE";
    public static final String RCM_PAYABLE = "RCM_PAYABLE";
    public static final String ITC_REVERSAL = "ITC_REVERSAL";
    public static final String GST_ROUNDING = "GST_ROUNDING";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "mapping_key", nullable = false, length = 40)
    private String mappingKey;

    @Column(name = "account_code", nullable = false, length = 20)
    private String accountCode;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getMappingKey() { return mappingKey; }
    public void setMappingKey(String v) { this.mappingKey = v; }
    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String v) { this.accountCode = v; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID v) { this.updatedBy = v; }
}
