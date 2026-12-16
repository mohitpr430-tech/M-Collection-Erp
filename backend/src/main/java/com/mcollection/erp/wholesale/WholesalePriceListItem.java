package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Price row: fixed_price or discount_percent off master, with a min_qty tier. */
@Entity
@Table(name = "wholesale_price_list_items")
public class WholesalePriceListItem extends BaseEntity {

    @Column(name = "price_list_id", nullable = false)
    private UUID priceListId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "min_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal minQty = BigDecimal.ONE;

    @Column(name = "fixed_price", precision = 19, scale = 4)
    private BigDecimal fixedPrice;

    @Column(name = "discount_percent", precision = 5, scale = 2)
    private BigDecimal discountPercent;

    public UUID getPriceListId() { return priceListId; }
    public void setPriceListId(UUID v) { this.priceListId = v; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }
    public BigDecimal getMinQty() { return minQty; }
    public void setMinQty(BigDecimal v) { this.minQty = v; }
    public BigDecimal getFixedPrice() { return fixedPrice; }
    public void setFixedPrice(BigDecimal v) { this.fixedPrice = v; }
    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal v) { this.discountPercent = v; }
}
