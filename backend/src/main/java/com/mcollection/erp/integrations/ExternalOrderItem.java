package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "external_order_items")
public class ExternalOrderItem extends BaseEntity {

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "line_no")
    private Integer lineNo;

    @Column(name = "external_sku", length = 80)
    private String externalSku;

    @Column(name = "mapping_status", length = 20)
    private String mappingStatus;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(name = "size_value", nullable = false, length = 40)
    private String sizeValue;

    @Column(name = "color_name", nullable = false, length = 60)
    private String colorName;

    @Column(name = "qty", precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "unit_price", precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "tax_amount", precision = 19, scale = 4)
    private BigDecimal taxAmount;

    @Column(name = "line_total", precision = 19, scale = 4)
    private BigDecimal lineTotal;

    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }

    public Integer getLineNo() { return lineNo; }
    public void setLineNo(Integer v) { this.lineNo = v; }

    public String getExternalSku() { return externalSku; }
    public void setExternalSku(String v) { this.externalSku = v; }

    public String getMappingStatus() { return mappingStatus; }
    public void setMappingStatus(String v) { this.mappingStatus = v; }

    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }

    public String getProductName() { return productName; }
    public void setProductName(String v) { this.productName = v; }

    public String getSizeValue() { return sizeValue; }
    public void setSizeValue(String v) { this.sizeValue = v; }

    public String getColorName() { return colorName; }
    public void setColorName(String v) { this.colorName = v; }

    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }

    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal v) { this.unitPrice = v; }

    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal v) { this.taxAmount = v; }

    public BigDecimal getLineTotal() { return lineTotal; }
    public void setLineTotal(BigDecimal v) { this.lineTotal = v; }
}
