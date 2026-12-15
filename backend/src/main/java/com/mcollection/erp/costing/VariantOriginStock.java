package com.mcollection.erp.costing;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Origin-wise (China/India/Other) cumulative received/returned quantities per variant. */
@Entity
@Table(name = "variant_origin_stock")
public class VariantOriginStock extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "origin", nullable = false, length = 20)
    private String origin;

    @Column(name = "qty_received", nullable = false, precision = 14, scale = 2)
    private BigDecimal qtyReceived = BigDecimal.ZERO;

    @Column(name = "qty_returned", nullable = false, precision = 14, scale = 2)
    private BigDecimal qtyReturned = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public BigDecimal getQtyReceived() { return qtyReceived; }
    public void setQtyReceived(BigDecimal qtyReceived) { this.qtyReceived = qtyReceived; }
    public BigDecimal getQtyReturned() { return qtyReturned; }
    public void setQtyReturned(BigDecimal qtyReturned) { this.qtyReturned = qtyReturned; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
