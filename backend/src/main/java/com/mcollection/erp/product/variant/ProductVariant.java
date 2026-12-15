package com.mcollection.erp.product.variant;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Independently sellable stock identity: own SKU, barcode registry entries,
 * size/packaging/origin and price. Warehouse/rack location is Phase 2 data
 * and must never influence the SKU.
 */
@Entity
@Table(name = "product_variants")
public class ProductVariant extends VersionedEntity {

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(length = 40)
    private String sku;

    @Column(name = "size_system", length = 20)
    private String sizeSystem;

    @Column(name = "size_value", length = 40)
    private String sizeValue;

    @Column(name = "color_name", length = 60)
    private String colorName;

    @Column(length = 20)
    private String packaging; // BOX | WITHOUT_BOX

    @Column(length = 20)
    private String origin; // CHINA | INDIA (overrides product origin when distinct stock identity)

    @Column(name = "selling_price", columnDefinition = "numeric(19,4)")
    private BigDecimal sellingPrice;

    @Column(nullable = false, columnDefinition = "char(3)")
    private String currency = "INR";

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE"; // ACTIVE | INACTIVE

    public UUID getProductId() { return productId; }
    public void setProductId(UUID productId) { this.productId = productId; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getSizeSystem() { return sizeSystem; }
    public void setSizeSystem(String sizeSystem) { this.sizeSystem = sizeSystem; }
    public String getSizeValue() { return sizeValue; }
    public void setSizeValue(String sizeValue) { this.sizeValue = sizeValue; }
    public String getColorName() { return colorName; }
    public void setColorName(String colorName) { this.colorName = colorName; }
    public String getPackaging() { return packaging; }
    public void setPackaging(String packaging) { this.packaging = packaging; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(BigDecimal sellingPrice) { this.sellingPrice = sellingPrice; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
