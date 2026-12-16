package com.mcollection.erp.gst;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;
import java.util.UUID;

/** Aggregated dataset for one section of a return (B2B, B2CS, HSN, 3B summary…). */
@Entity
@Table(name = "gst_return_records")
public class GstReturnRecord extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "period_id", nullable = false)
    private UUID periodId;

    @Column(nullable = false, length = 40)
    private String section;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "row_count", nullable = false)
    private Integer rowCount = 0;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getPeriodId() { return periodId; }
    public void setPeriodId(UUID v) { this.periodId = v; }
    public String getSection() { return section; }
    public void setSection(String v) { this.section = v; }
    public Map<String, Object> getPayload() { return payload; }
    public void setPayload(Map<String, Object> v) { this.payload = v; }
    public Integer getRowCount() { return rowCount; }
    public void setRowCount(Integer v) { this.rowCount = v; }
}
