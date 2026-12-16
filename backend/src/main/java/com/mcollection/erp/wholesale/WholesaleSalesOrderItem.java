package com.mcollection.erp.wholesale;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Order line snapshot with reservation/fulfillment/invoicing progress per line. */
@Entity
@Table(name = "wholesale_sales_order_items")
public class WholesaleSalesOrderItem extends BaseEntity {

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "sku", nullable = false, length = 64)
    private String sku;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(name = "size_value", length = 40)
    private String sizeValue;

    @Column(name = "color_name", length = 60)
    private String colorName;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "min_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal minQty = BigDecimal.ONE;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "price_source", length = 40)
    private String priceSource;

    @Column(name = "price_overridden", nullable = false)
    private boolean priceOverridden;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Column(name = "taxable_value", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxableValue = BigDecimal.ZERO;

    @Column(name = "cgst", nullable = false, precision = 19, scale = 4)
    private BigDecimal cgst = BigDecimal.ZERO;

    @Column(name = "sgst", nullable = false, precision = 19, scale = 4)
    private BigDecimal sgst = BigDecimal.ZERO;

    @Column(name = "igst", nullable = false, precision = 19, scale = 4)
    private BigDecimal igst = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "reserved_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal reservedQty = BigDecimal.ZERO;

    @Column(name = "fulfilled_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal fulfilledQty = BigDecimal.ZERO;

    @Column(name = "invoiced_qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal invoicedQty = BigDecimal.ZERO;

    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }
    public int getLineNo() { return lineNo; }
    public void setLineNo(int v) { this.lineNo = v; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID v) { this.variantId = v; }
    public String getSku() { return sku; }
    public void setSku(String v) { this.sku = v; }
    public String getProductName() { return productName; }
    public void setProductName(String v) { this.productName = v; }
    public String getSizeValue() { return sizeValue; }
    public void setSizeValue(String v) { this.sizeValue = v; }
    public String getColorName() { return colorName; }
    public void setColorName(String v) { this.colorName = v; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal v) { this.qty = v; }
    public BigDecimal getMinQty() { return minQty; }
    public void setMinQty(BigDecimal v) { this.minQty = v; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal v) { this.unitPrice = v; }
    public String getPriceSource() { return priceSource; }
    public void setPriceSource(String v) { this.priceSource = v; }
    public boolean isPriceOverridden() { return priceOverridden; }
    public void setPriceOverridden(boolean v) { this.priceOverridden = v; }
    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal v) { this.discountPercent = v; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal v) { this.taxRatePercent = v; }
    public BigDecimal getTaxableValue() { return taxableValue; }
    public void setTaxableValue(BigDecimal v) { this.taxableValue = v; }
    public BigDecimal getCgst() { return cgst; }
    public void setCgst(BigDecimal v) { this.cgst = v; }
    public BigDecimal getSgst() { return sgst; }
    public void setSgst(BigDecimal v) { this.sgst = v; }
    public BigDecimal getIgst() { return igst; }
    public void setIgst(BigDecimal v) { this.igst = v; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public void setLineTotal(BigDecimal v) { this.lineTotal = v; }
    public BigDecimal getReservedQty() { return reservedQty; }
    public void setReservedQty(BigDecimal v) { this.reservedQty = v; }
    public BigDecimal getFulfilledQty() { return fulfilledQty; }
    public void setFulfilledQty(BigDecimal v) { this.fulfilledQty = v; }
    public BigDecimal getInvoicedQty() { return invoicedQty; }
    public void setInvoicedQty(BigDecimal v) { this.invoicedQty = v; }
}
