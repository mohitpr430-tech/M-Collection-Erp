package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** One uploaded bank statement file (company+hash unique → duplicate detection). */
@Entity
@Table(name = "bank_statement_imports")
public class BankStatementImport extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "bank_account_id", nullable = false)
    private UUID bankAccountId;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "file_hash", nullable = false, length = 64)
    private String fileHash;

    @Column(name = "line_count", nullable = false)
    private Integer lineCount = 0;

    @Column(name = "imported_by")
    private UUID importedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(UUID v) { this.bankAccountId = v; }
    public String getFileName() { return fileName; }
    public void setFileName(String v) { this.fileName = v; }
    public String getFileHash() { return fileHash; }
    public void setFileHash(String v) { this.fileHash = v; }
    public Integer getLineCount() { return lineCount; }
    public void setLineCount(Integer v) { this.lineCount = v; }
    public UUID getImportedBy() { return importedBy; }
    public void setImportedBy(UUID v) { this.importedBy = v; }
}
