package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "wholesale_fulfillment_items")
public class WholesaleFulfillmentItem extends BaseEntity {

    @Column(name = "fulfillment_id", nullable = false)
    private UUID fulfillmentId;

    @Column(name = "order_item_id", nullable = false)
    private UUID orderItemId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "location_id", nullable = false)
    private UUID locationId;

    public UUID getFulfillmentId() { return fulfillmentId; }
    public void setFulfillmentId(UUID v) { this.fulfillmentId = v; }
    public UUID getOrderItemId() { return orderItemId; }
    public void setOrderItemId(UUID v) { this.orderItemId = v; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }
    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID v) { this.locationId = v; }
}
