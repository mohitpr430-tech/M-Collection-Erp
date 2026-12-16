package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "integration_error_logs")
public class IntegrationErrorLog extends BaseEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "category", length = 40)
    private String category;

    @Column(name = "severity", length = 10)
    private String severity;

    @Column(name = "message", length = 600)
    private String message;

    @Column(name = "reference_type", nullable = false, length = 40)
    private String referenceType;

    @Column(name = "reference_id", nullable = false, length = 80)
    private String referenceId;

    @Column(name = "retry_count")
    private Integer retryCount;

    @Column(name = "next_retry_at", nullable = false)
    private OffsetDateTime nextRetryAt;

    @Column(name = "resolution_status", length = 20)
    private String resolutionStatus;

    @Column(name = "operator_notes", nullable = false, length = 600)
    private String operatorNotes;

    @Column(name = "resolved_by", nullable = false)
    private UUID resolvedBy;

    @Column(name = "resolved_at", nullable = false)
    private OffsetDateTime resolvedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getCategory() { return category; }
    public void setCategory(String v) { this.category = v; }

    public String getSeverity() { return severity; }
    public void setSeverity(String v) { this.severity = v; }

    public String getMessage() { return message; }
    public void setMessage(String v) { this.message = v; }

    public String getReferenceType() { return referenceType; }
    public void setReferenceType(String v) { this.referenceType = v; }

    public String getReferenceId() { return referenceId; }
    public void setReferenceId(String v) { this.referenceId = v; }

    public Integer getRetryCount() { return retryCount; }
    public void setRetryCount(Integer v) { this.retryCount = v; }

    public OffsetDateTime getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(OffsetDateTime v) { this.nextRetryAt = v; }

    public String getResolutionStatus() { return resolutionStatus; }
    public void setResolutionStatus(String v) { this.resolutionStatus = v; }

    public String getOperatorNotes() { return operatorNotes; }
    public void setOperatorNotes(String v) { this.operatorNotes = v; }

    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID v) { this.resolvedBy = v; }

    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime v) { this.resolvedAt = v; }
}
