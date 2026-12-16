package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/** GST compliance issue with resolution workflow (values are never auto-changed). */
@Entity
@Table(name = "gst_compliance_issues")
public class GstComplianceIssue extends VersionedEntity {

    public static final String SEV_CRITICAL = "CRITICAL";
    public static final String SEV_HIGH = "HIGH";
    public static final String SEV_MEDIUM = "MEDIUM";
    public static final String SEV_LOW = "LOW";

    public static final String ST_OPEN = "OPEN";
    public static final String ST_IN_PROGRESS = "IN_PROGRESS";
    public static final String ST_RESOLVED = "RESOLVED";
    public static final String ST_WAIVED = "WAIVED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(nullable = false, length = 10)
    private String severity;

    @Column(name = "issue_type", nullable = false, length = 60)
    private String issueType;

    @Column(name = "source_type", length = 40)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "source_ref", length = 80)
    private String sourceRef;

    @Column(nullable = false, length = 400)
    private String description;

    @Column(name = "suggested_resolution", length = 400)
    private String suggestedResolution;

    @Column(nullable = false, length = 20)
    private String status = ST_OPEN;

    @Column(name = "assigned_to")
    private UUID assignedTo;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "resolution_note", length = 300)
    private String resolutionNote;

    @Column(length = 10)
    private String period;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getSeverity() { return severity; }
    public void setSeverity(String v) { this.severity = v; }
    public String getIssueType() { return issueType; }
    public void setIssueType(String v) { this.issueType = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public UUID getSourceId() { return sourceId; }
    public void setSourceId(UUID v) { this.sourceId = v; }
    public String getSourceRef() { return sourceRef; }
    public void setSourceRef(String v) { this.sourceRef = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getSuggestedResolution() { return suggestedResolution; }
    public void setSuggestedResolution(String v) { this.suggestedResolution = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getAssignedTo() { return assignedTo; }
    public void setAssignedTo(UUID v) { this.assignedTo = v; }
    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID v) { this.resolvedBy = v; }
    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime v) { this.resolvedAt = v; }
    public String getResolutionNote() { return resolutionNote; }
    public void setResolutionNote(String v) { this.resolutionNote = v; }
    public String getPeriod() { return period; }
    public void setPeriod(String v) { this.period = v; }
}
