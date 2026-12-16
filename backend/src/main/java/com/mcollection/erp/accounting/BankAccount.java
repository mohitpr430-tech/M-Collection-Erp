package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** Cash or bank account bound to a GL account. Only masked numbers are stored. */
@Entity
@Table(name = "bank_accounts")
public class BankAccount extends VersionedEntity {

    public static final String K_CASH = "CASH";
    public static final String K_BANK = "BANK";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, length = 10)
    private String kind;

    @Column(name = "gl_account_id", nullable = false)
    private UUID glAccountId;

    @Column(name = "bank_name", length = 80)
    private String bankName;

    @Column(name = "account_no_masked", length = 30)
    private String accountNoMasked;

    @Column(name = "ifsc_masked", length = 15)
    private String ifscMasked;

    @Column(name = "upi_id", length = 60)
    private String upiId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(length = 300)
    private String notes;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { this.kind = v; }
    public UUID getGlAccountId() { return glAccountId; }
    public void setGlAccountId(UUID v) { this.glAccountId = v; }
    public String getBankName() { return bankName; }
    public void setBankName(String v) { this.bankName = v; }
    public String getAccountNoMasked() { return accountNoMasked; }
    public void setAccountNoMasked(String v) { this.accountNoMasked = v; }
    public String getIfscMasked() { return ifscMasked; }
    public void setIfscMasked(String v) { this.ifscMasked = v; }
    public String getUpiId() { return upiId; }
    public void setUpiId(String v) { this.upiId = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
