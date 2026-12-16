package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "sales_channels")
public class SalesChannel extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "code", length = 30)
    private String code;

    @Column(name = "name", length = 120)
    private String name;

    @Column(name = "channel_type", length = 30)
    private String channelType;

    @Column(name = "base_url", nullable = false, length = 300)
    private String baseUrl;

    @Column(name = "external_store_id", nullable = false, length = 120)
    private String externalStoreId;

    @Column(name = "auth_method", length = 30)
    private String authMethod;

    @Column(name = "credential_ref", nullable = false, length = 80)
    private String credentialRef;

    @Column(name = "connection_status", length = 30)
    private String connectionStatus;

    @Column(name = "sync_config", columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String syncConfig;

    @Column(name = "last_sync_ok_at", nullable = false)
    private OffsetDateTime lastSyncOkAt;

    @Column(name = "last_sync_fail_at", nullable = false)
    private OffsetDateTime lastSyncFailAt;

    @Column(name = "notes", nullable = false, length = 500)
    private String notes;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }

    public String getName() { return name; }
    public void setName(String v) { this.name = v; }

    public String getChannelType() { return channelType; }
    public void setChannelType(String v) { this.channelType = v; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String v) { this.baseUrl = v; }

    public String getExternalStoreId() { return externalStoreId; }
    public void setExternalStoreId(String v) { this.externalStoreId = v; }

    public String getAuthMethod() { return authMethod; }
    public void setAuthMethod(String v) { this.authMethod = v; }

    public String getCredentialRef() { return credentialRef; }
    public void setCredentialRef(String v) { this.credentialRef = v; }

    public String getConnectionStatus() { return connectionStatus; }
    public void setConnectionStatus(String v) { this.connectionStatus = v; }

    public String getSyncConfig() { return syncConfig; }
    public void setSyncConfig(String v) { this.syncConfig = v; }

    public OffsetDateTime getLastSyncOkAt() { return lastSyncOkAt; }
    public void setLastSyncOkAt(OffsetDateTime v) { this.lastSyncOkAt = v; }

    public OffsetDateTime getLastSyncFailAt() { return lastSyncFailAt; }
    public void setLastSyncFailAt(OffsetDateTime v) { this.lastSyncFailAt = v; }

    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }

    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID v) { this.updatedBy = v; }
}
