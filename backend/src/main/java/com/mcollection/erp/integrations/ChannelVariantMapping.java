package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_variant_mappings")
public class ChannelVariantMapping extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "external_sku", length = 80)
    private String externalSku;

    @Column(name = "external_product_id", nullable = false, length = 80)
    private String externalProductId;

    @Column(name = "external_variant_id", nullable = false, length = 80)
    private String externalVariantId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "last_validated_at", nullable = false)
    private OffsetDateTime lastValidatedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getExternalSku() { return externalSku; }
    public void setExternalSku(String v) { this.externalSku = v; }

    public String getExternalProductId() { return externalProductId; }
    public void setExternalProductId(String v) { this.externalProductId = v; }

    public String getExternalVariantId() { return externalVariantId; }
    public void setExternalVariantId(String v) { this.externalVariantId = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public OffsetDateTime getLastValidatedAt() { return lastValidatedAt; }
    public void setLastValidatedAt(OffsetDateTime v) { this.lastValidatedAt = v; }

    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
}
