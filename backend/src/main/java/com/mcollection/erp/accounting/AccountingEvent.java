package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Outbox row: business services enqueue inside their own transaction; the
 * poller posts the voucher exactly once (UNIQUE idempotency_key).
 */
@Entity
@Table(name = "accounting_events")
public class AccountingEvent extends BaseEntity {

    public static final String ST_PENDING = "PENDING";
    public static final String ST_PROCESSING = "PROCESSING";
    public static final String ST_PROCESSED = "PROCESSED";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_DEAD = "DEAD_LETTER";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source_type", nullable = false, length = 40)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "idempotency_key", nullable = false, length = 150)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(nullable = false, length = 20)
    private String status = ST_PENDING;

    @Column(nullable = false)
    private Integer attempts = 0;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "claimed_at")
    private OffsetDateTime claimedAt;

    @Column(name = "processed_at")
    private OffsetDateTime processedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getEventType() { return eventType; }
    public void setEventType(String v) { this.eventType = v; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String v) { this.idempotencyKey = v; }
    public Map<String, Object> getPayload() { return payload; }
    public void setPayload(Map<String, Object> v) { this.payload = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public Integer getAttempts() { return attempts; }
    public void setAttempts(Integer v) { this.attempts = v; }
    public String getLastError() { return lastError; }
    public void setLastError(String v) { this.lastError = v; }
    public UUID getVoucherId() { return voucherId; }
    public void setVoucherId(UUID v) { this.voucherId = v; }
    public OffsetDateTime getClaimedAt() { return claimedAt; }
    public void setClaimedAt(OffsetDateTime v) { this.claimedAt = v; }
    public OffsetDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(OffsetDateTime v) { this.processedAt = v; }
}
