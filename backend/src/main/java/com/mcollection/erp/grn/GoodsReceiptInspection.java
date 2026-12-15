package com.mcollection.erp.grn;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Quality inspection record for one GRN line. */
@Entity
@Table(name = "goods_receipt_inspections")
public class GoodsReceiptInspection extends BaseEntity {

    @Column(name = "grn_line_id", nullable = false)
    private UUID grnLineId;

    @Column(name = "inspected_by", nullable = false)
    private UUID inspectedBy;

    @Column(name = "inspected_at", nullable = false)
    private OffsetDateTime inspectedAt = OffsetDateTime.now();

    @Column(name = "accepted_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal acceptedQty = BigDecimal.ZERO;

    @Column(name = "damaged_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal damagedQty = BigDecimal.ZERO;

    @Column(name = "rejected_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal rejectedQty = BigDecimal.ZERO;

    @Column(name = "quarantine_location_id")
    private UUID quarantineLocationId;

    @Column(name = "notes", length = 500)
    private String notes;

    public UUID getGrnLineId() { return grnLineId; }
    public void setGrnLineId(UUID grnLineId) { this.grnLineId = grnLineId; }
    public UUID getInspectedBy() { return inspectedBy; }
    public void setInspectedBy(UUID inspectedBy) { this.inspectedBy = inspectedBy; }
    public OffsetDateTime getInspectedAt() { return inspectedAt; }
    public void setInspectedAt(OffsetDateTime inspectedAt) { this.inspectedAt = inspectedAt; }
    public BigDecimal getAcceptedQty() { return acceptedQty; }
    public void setAcceptedQty(BigDecimal acceptedQty) { this.acceptedQty = acceptedQty; }
    public BigDecimal getDamagedQty() { return damagedQty; }
    public void setDamagedQty(BigDecimal damagedQty) { this.damagedQty = damagedQty; }
    public BigDecimal getRejectedQty() { return rejectedQty; }
    public void setRejectedQty(BigDecimal rejectedQty) { this.rejectedQty = rejectedQty; }
    public UUID getQuarantineLocationId() { return quarantineLocationId; }
    public void setQuarantineLocationId(UUID quarantineLocationId) { this.quarantineLocationId = quarantineLocationId; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
