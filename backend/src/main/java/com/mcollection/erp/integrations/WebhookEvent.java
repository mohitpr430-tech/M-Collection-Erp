package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "webhook_events")
public class WebhookEvent extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "event_id", length = 120)
    private String eventId;

    @Column(name = "event_type", length = 60)
    private String eventType;

    @Column(name = "signature_valid")
    private boolean signatureValid;

    @Column(name = "payload", columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    @Column(name = "status", length = 24)
    private String status;

    @Column(name = "process_attempts")
    private Integer processAttempts;

    @Column(name = "last_error", nullable = false, length = 500)
    private String lastError;

    @Column(name = "source_ip", nullable = false, length = 60)
    private String sourceIp;

    @Column(name = "received_at")
    private OffsetDateTime receivedAt;

    @Column(name = "processed_at", nullable = false)
    private OffsetDateTime processedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getEventId() { return eventId; }
    public void setEventId(String v) { this.eventId = v; }

    public String getEventType() { return eventType; }
    public void setEventType(String v) { this.eventType = v; }

    public boolean getSignatureValid() { return signatureValid; }
    public void setSignatureValid(boolean v) { this.signatureValid = v; }

    public String getPayload() { return payload; }
    public void setPayload(String v) { this.payload = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public Integer getProcessAttempts() { return processAttempts; }
    public void setProcessAttempts(Integer v) { this.processAttempts = v; }

    public String getLastError() { return lastError; }
    public void setLastError(String v) { this.lastError = v; }

    public String getSourceIp() { return sourceIp; }
    public void setSourceIp(String v) { this.sourceIp = v; }

    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(OffsetDateTime v) { this.receivedAt = v; }

    public OffsetDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(OffsetDateTime v) { this.processedAt = v; }
}
