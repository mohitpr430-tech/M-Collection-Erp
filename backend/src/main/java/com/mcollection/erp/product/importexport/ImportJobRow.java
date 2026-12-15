package com.mcollection.erp.product.importexport;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** One CSV row of an import job with its validation outcome. */
@Entity
@Table(name = "import_job_rows")
public class ImportJobRow extends BaseEntity {

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "raw_data", nullable = false, columnDefinition = "jsonb default '{}'")
    private String rawData = "{}";

    @Column(nullable = false, length = 10)
    private String status = "PENDING"; // PENDING | VALID | ERROR

    @Column(name = "error_messages", columnDefinition = "text")
    private String errorMessages;

    public UUID getJobId() { return jobId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }
    public int getRowNumber() { return rowNumber; }
    public void setRowNumber(int rowNumber) { this.rowNumber = rowNumber; }
    public String getRawData() { return rawData; }
    public void setRawData(String rawData) { this.rawData = rawData; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getErrorMessages() { return errorMessages; }
    public void setErrorMessages(String errorMessages) { this.errorMessages = errorMessages; }
}
