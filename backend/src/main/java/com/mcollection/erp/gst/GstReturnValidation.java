package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** One validation finding of a prepared return. */
@Entity
@Table(name = "gst_return_validations")
public class GstReturnValidation extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "period_id", nullable = false)
    private UUID periodId;

    @Column(nullable = false, length = 10)
    private String severity;

    @Column(nullable = false, length = 60)
    private String code;

    @Column(nullable = false, length = 400)
    private String message;

    @Column(nullable = false)
    private boolean resolved;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getPeriodId() { return periodId; }
    public void setPeriodId(UUID v) { this.periodId = v; }
    public String getSeverity() { return severity; }
    public void setSeverity(String v) { this.severity = v; }
    public String getCode() { return code; }
    public void setCode(String v) { this.code = v; }
    public String getMessage() { return message; }
    public void setMessage(String v) { this.message = v; }
    public boolean isResolved() { return resolved; }
    public void setResolved(boolean v) { this.resolved = v; }
}
