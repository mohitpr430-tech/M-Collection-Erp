package com.mcollection.erp.grn;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One GRN line per (PO line × destination shelf). accepted→SELLABLE,
 * damaged→DAMAGED at the receipt shelf, rejected→QUARANTINED.
 */
@Entity
@Table(name = "goods_receipt_lines")
public class GoodsReceiptLine extends BaseEntity {

    @Column(name = "grn_id", nullable = false)
    private UUID grnId;

    @Column(name = "po_line_id", nullable = false)
    private UUID poLineId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "sku", nullable = false, length = 64)
    private String sku;

    @Column(name = "shelf_location_id", nullable = false)
    private UUID shelfLocationId;

    @Column(name = "ordered_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal orderedQty = BigDecimal.ZERO;

    @Column(name = "received_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal receivedQty;

    @Column(name = "accepted_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal acceptedQty = BigDecimal.ZERO;

    @Column(name = "damaged_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal damagedQty = BigDecimal.ZERO;

    @Column(name = "rejected_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal rejectedQty = BigDecimal.ZERO;

    @Column(name = "quarantine_location_id")
    private UUID quarantineLocationId;

    @Column(name = "notes", length = 300)
    private String notes;

    public UUID getGrnId() { return grnId; }
    public void setGrnId(UUID grnId) { this.grnId = grnId; }
    public UUID getPoLineId() { return poLineId; }
    public void setPoLineId(UUID poLineId) { this.poLineId = poLineId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public UUID getShelfLocationId() { return shelfLocationId; }
    public void setShelfLocationId(UUID shelfLocationId) { this.shelfLocationId = shelfLocationId; }
    public BigDecimal getOrderedQty() { return orderedQty; }
    public void setOrderedQty(BigDecimal orderedQty) { this.orderedQty = orderedQty; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public void setReceivedQty(BigDecimal receivedQty) { this.receivedQty = receivedQty; }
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
