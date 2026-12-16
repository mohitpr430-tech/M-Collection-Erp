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
@Table(name = "channel_product_listings")
public class ChannelProductListing extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "external_product_id", nullable = false, length = 80)
    private String externalProductId;

    @Column(name = "external_listing_id", nullable = false, length = 80)
    private String externalListingId;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "published_payload", nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String publishedPayload;

    @Column(name = "last_sync_at", nullable = false)
    private OffsetDateTime lastSyncAt;

    @Column(name = "last_error", nullable = false, length = 500)
    private String lastError;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public String getExternalProductId() { return externalProductId; }
    public void setExternalProductId(String v) { this.externalProductId = v; }

    public String getExternalListingId() { return externalListingId; }
    public void setExternalListingId(String v) { this.externalListingId = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public String getPublishedPayload() { return publishedPayload; }
    public void setPublishedPayload(String v) { this.publishedPayload = v; }

    public OffsetDateTime getLastSyncAt() { return lastSyncAt; }
    public void setLastSyncAt(OffsetDateTime v) { this.lastSyncAt = v; }

    public String getLastError() { return lastError; }
    public void setLastError(String v) { this.lastError = v; }
}
