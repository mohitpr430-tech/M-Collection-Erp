package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "salesperson_assignments")
public class SalespersonAssignment extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "salesperson_id", nullable = false)
    private UUID salespersonId;

    @Column(name = "assigned_from", nullable = false)
    private OffsetDateTime assignedFrom = OffsetDateTime.now();

    @Column(name = "assigned_to")
    private OffsetDateTime assignedTo;

    @Column(name = "assigned_by", nullable = false)
    private UUID assignedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID v) { this.customerId = v; }
    public UUID getSalespersonId() { return salespersonId; }
    public void setSalespersonId(UUID v) { this.salespersonId = v; }
    public OffsetDateTime getAssignedFrom() { return assignedFrom; }
    public void setAssignedFrom(OffsetDateTime v) { this.assignedFrom = v; }
    public OffsetDateTime getAssignedTo() { return assignedTo; }
    public void setAssignedTo(OffsetDateTime v) { this.assignedTo = v; }
    public UUID getAssignedBy() { return assignedBy; }
    public void setAssignedBy(UUID v) { this.assignedBy = v; }
}
