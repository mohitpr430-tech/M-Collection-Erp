package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** One uploaded GSTR-2B file (company+hash unique → duplicate detection). */
@Entity
@Table(name = "gst_2b_imports")
public class Gst2bImport extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 10)
    private String period;

    @Column(name = "file_name", length = 200)
    private String fileName;

    @Column(name = "file_hash", nullable = false, length = 64)
    private String fileHash;

    @Column(name = "record_count", nullable = false)
    private Integer recordCount = 0;

    @Column(name = "imported_by")
    private UUID importedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getPeriod() { return period; }
    public void setPeriod(String v) { this.period = v; }
    public String getFileName() { return fileName; }
    public void setFileName(String v) { this.fileName = v; }
    public String getFileHash() { return fileHash; }
    public void setFileHash(String v) { this.fileHash = v; }
    public Integer getRecordCount() { return recordCount; }
    public void setRecordCount(Integer v) { this.recordCount = v; }
    public UUID getImportedBy() { return importedBy; }
    public void setImportedBy(UUID v) { this.importedBy = v; }
}
