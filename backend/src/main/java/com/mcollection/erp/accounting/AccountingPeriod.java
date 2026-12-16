package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Monthly accounting period inside a financial year. Posting requires an OPEN period. */
@Entity
@Table(name = "accounting_periods")
public class AccountingPeriod extends BaseEntity {

    public static final String ST_OPEN = "OPEN";
    public static final String ST_CLOSED = "CLOSED";

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "fy_label", nullable = false, length = 20)
    private String fyLabel;

    @Column(name = "period_no", nullable = false)
    private Integer periodNo;

    @Column(name = "period_name", nullable = false, length = 20)
    private String periodName;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(nullable = false, length = 10)
    private String status = ST_OPEN;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "reopened_at")
    private OffsetDateTime reopenedAt;

    @Column(name = "reopened_by")
    private UUID reopenedBy;

    @Column(name = "reopen_reason", length = 300)
    private String reopenReason;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getFyLabel() { return fyLabel; }
    public void setFyLabel(String v) { this.fyLabel = v; }
    public Integer getPeriodNo() { return periodNo; }
    public void setPeriodNo(Integer v) { this.periodNo = v; }
    public String getPeriodName() { return periodName; }
    public void setPeriodName(String v) { this.periodName = v; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { this.startDate = v; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { this.endDate = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public OffsetDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(OffsetDateTime v) { this.closedAt = v; }
    public UUID getClosedBy() { return closedBy; }
    public void setClosedBy(UUID v) { this.closedBy = v; }
    public OffsetDateTime getReopenedAt() { return reopenedAt; }
    public void setReopenedAt(OffsetDateTime v) { this.reopenedAt = v; }
    public UUID getReopenedBy() { return reopenedBy; }
    public void setReopenedBy(UUID v) { this.reopenedBy = v; }
    public String getReopenReason() { return reopenReason; }
    public void setReopenReason(String v) { this.reopenReason = v; }
}
