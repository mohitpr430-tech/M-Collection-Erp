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
@Table(name = "channel_sync_jobs")
public class ChannelSyncJob extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "job_type", length = 30)
    private String jobType;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "attempts")
    private Integer attempts;

    @Column(name = "max_attempts")
    private Integer maxAttempts;

    @Column(name = "next_run_at")
    private OffsetDateTime nextRunAt;

    @Column(name = "last_run_at", nullable = false)
    private OffsetDateTime lastRunAt;

    @Column(name = "last_error", nullable = false, length = 500)
    private String lastError;

    @Column(name = "payload", columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    @Column(name = "run_by", nullable = false)
    private UUID runBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getJobType() { return jobType; }
    public void setJobType(String v) { this.jobType = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public Integer getAttempts() { return attempts; }
    public void setAttempts(Integer v) { this.attempts = v; }

    public Integer getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(Integer v) { this.maxAttempts = v; }

    public OffsetDateTime getNextRunAt() { return nextRunAt; }
    public void setNextRunAt(OffsetDateTime v) { this.nextRunAt = v; }

    public OffsetDateTime getLastRunAt() { return lastRunAt; }
    public void setLastRunAt(OffsetDateTime v) { this.lastRunAt = v; }

    public String getLastError() { return lastError; }
    public void setLastError(String v) { this.lastError = v; }

    public String getPayload() { return payload; }
    public void setPayload(String v) { this.payload = v; }

    public UUID getRunBy() { return runBy; }
    public void setRunBy(UUID v) { this.runBy = v; }
}
