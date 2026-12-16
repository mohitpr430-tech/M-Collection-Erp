package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** Chart of accounts entry. Balances are never stored here — always derived from the GL. */
@Entity
@Table(name = "chart_of_accounts")
public class ChartOfAccount extends VersionedEntity {

    public static final String T_ASSET = "ASSET";
    public static final String T_LIABILITY = "LIABILITY";
    public static final String T_EQUITY = "EQUITY";
    public static final String T_INCOME = "INCOME";
    public static final String T_EXPENSE = "EXPENSE";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "account_type", nullable = false, length = 10)
    private String accountType;

    @Column(name = "parent_id")
    private UUID parentId;

    @Column(name = "is_group", nullable = false)
    private boolean group;

    @Column(name = "is_system", nullable = false)
    private boolean system;

    @Column(nullable = false)
    private boolean active = true;

    @Column(length = 300)
    private String description;

    @Column(name = "created_by")
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String v) { this.accountType = v; }
    public UUID getParentId() { return parentId; }
    public void setParentId(UUID v) { this.parentId = v; }
    public boolean isGroup() { return group; }
    public void setGroup(boolean v) { this.group = v; }
    public boolean isSystem() { return system; }
    public void setSystem(boolean v) { this.system = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
