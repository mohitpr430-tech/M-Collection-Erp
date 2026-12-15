package com.mcollection.erp.purchase;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "purchase_requisition_lines")
public class PurchaseRequisitionLine extends BaseEntity {

    @Column(name = "requisition_id", nullable = false)
    private UUID requisitionId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "requested_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal requestedQty;

    @Column(name = "preferred_supplier_id")
    private UUID preferredSupplierId;

    @Column(name = "expected_unit_price", precision = 19, scale = 4)
    private BigDecimal expectedUnitPrice;

    @Column(name = "line_notes", length = 300)
    private String lineNotes;

    public UUID getRequisitionId() { return requisitionId; }
    public void setRequisitionId(UUID requisitionId) { this.requisitionId = requisitionId; }
    public UUID getProductId() { return productId; }
    public void setProductId(UUID productId) { this.productId = productId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public BigDecimal getRequestedQty() { return requestedQty; }
    public void setRequestedQty(BigDecimal requestedQty) { this.requestedQty = requestedQty; }
    public UUID getPreferredSupplierId() { return preferredSupplierId; }
    public void setPreferredSupplierId(UUID preferredSupplierId) { this.preferredSupplierId = preferredSupplierId; }
    public BigDecimal getExpectedUnitPrice() { return expectedUnitPrice; }
    public void setExpectedUnitPrice(BigDecimal expectedUnitPrice) { this.expectedUnitPrice = expectedUnitPrice; }
    public String getLineNotes() { return lineNotes; }
    public void setLineNotes(String lineNotes) { this.lineNotes = lineNotes; }
}
