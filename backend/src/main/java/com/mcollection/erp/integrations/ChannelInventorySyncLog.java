package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "channel_inventory_sync_logs")
public class ChannelInventorySyncLog extends BaseEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "computed_available")
    private Integer computedAvailable;

    @Column(name = "sent_qty", nullable = false)
    private Integer sentQty;

    @Column(name = "result", length = 30)
    private String result;

    @Column(name = "response_excerpt", nullable = false, length = 500)
    private String responseExcerpt;

    @Column(name = "error_message", nullable = false, length = 500)
    private String errorMessage;

    @Column(name = "synced_at")
    private OffsetDateTime syncedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public Integer getComputedAvailable() { return computedAvailable; }
    public void setComputedAvailable(Integer v) { this.computedAvailable = v; }

    public Integer getSentQty() { return sentQty; }
    public void setSentQty(Integer v) { this.sentQty = v; }

    public String getResult() { return result; }
    public void setResult(String v) { this.result = v; }

    public String getResponseExcerpt() { return responseExcerpt; }
    public void setResponseExcerpt(String v) { this.responseExcerpt = v; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String v) { this.errorMessage = v; }

    public OffsetDateTime getSyncedAt() { return syncedAt; }
    public void setSyncedAt(OffsetDateTime v) { this.syncedAt = v; }
}
