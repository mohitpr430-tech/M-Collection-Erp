package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** Administrator-remappable account override for one posting slot. */
@Entity
@Table(name = "accounting_source_mappings")
public class AccountingSourceMapping extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source_type", nullable = false, length = 40)
    private String sourceType;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(nullable = false, length = 40)
    private String slot;

    @Column(name = "account_code", length = 20)
    private String accountCode;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public String getEventType() { return eventType; }
    public void setEventType(String v) { this.eventType = v; }
    public String getSlot() { return slot; }
    public void setSlot(String v) { this.slot = v; }
    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String v) { this.accountCode = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID v) { this.updatedBy = v; }
}
