package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "wholesale_fulfillments")
public class WholesaleFulfillment extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "fulfillment_no", nullable = false, length = 40)
    private String fulfillmentNo;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "COMPLETED";

    @Column(name = "notes", length = 400)
    private String notes;

    @Column(name = "fulfilled_by", nullable = false)
    private UUID fulfilledBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public String getFulfillmentNo() { return fulfillmentNo; }
    public void setFulfillmentNo(String v) { this.fulfillmentNo = v; }
    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }
    public UUID getWarehouseId() { return warehouseId; }
    public void setWarehouseId(UUID v) { this.warehouseId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public UUID getFulfilledBy() { return fulfilledBy; }
    public void setFulfilledBy(UUID v) { this.fulfilledBy = v; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
