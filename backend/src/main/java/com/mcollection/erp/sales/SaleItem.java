package com.mcollection.erp.sales;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Invoice line snapshot — historically accurate even if master prices change. */
@Entity
@Table(name = "sale_items")
public class SaleItem extends BaseEntity {

    @Column(name = "sale_id", nullable = false)
    private UUID saleId;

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

    @Column(name = "hsn", length = 20)
    private String hsn;

    @Column(name = "qty", nullable = false, precision = 14, scale = 2)
    private BigDecimal qty;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "price_overridden", nullable = false)
    private boolean priceOverridden;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "discount_approved_by")
    private UUID discountApprovedBy;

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

    @Column(name = "origin", length = 20)
    private String origin;

    @Column(name = "cost_price_snapshot", precision = 19, scale = 4)
    private BigDecimal costPriceSnapshot;

    @Column(name = "cogs_total", precision = 19, scale = 4)
    private BigDecimal cogsTotal;

    @Column(name = "profit_amount", precision = 19, scale = 4)
    private BigDecimal profitAmount;

    public UUID getSaleId() { return saleId; }
    public void setSaleId(UUID saleId) { this.saleId = saleId; }
    public int getLineNo() { return lineNo; }
    public void setLineNo(int lineNo) { this.lineNo = lineNo; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getProductName() { return productName; }
    public void setProductName(String v) { this.productName = v; }
    public String getSizeValue() { return sizeValue; }
    public void setSizeValue(String v) { this.sizeValue = v; }
    public String getColorName() { return colorName; }
    public void setColorName(String v) { this.colorName = v; }
    public String getHsn() { return hsn; }
    public void setHsn(String hsn) { this.hsn = hsn; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
    public boolean isPriceOverridden() { return priceOverridden; }
    public void setPriceOverridden(boolean priceOverridden) { this.priceOverridden = priceOverridden; }
    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal v) { this.discountPercent = v; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal v) { this.discountAmount = v; }
    public UUID getDiscountApprovedBy() { return discountApprovedBy; }
    public void setDiscountApprovedBy(UUID v) { this.discountApprovedBy = v; }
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
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public BigDecimal getCostPriceSnapshot() { return costPriceSnapshot; }
    public void setCostPriceSnapshot(BigDecimal costPriceSnapshot) { this.costPriceSnapshot = costPriceSnapshot; }
    public BigDecimal getCogsTotal() { return cogsTotal; }
    public void setCogsTotal(BigDecimal cogsTotal) { this.cogsTotal = cogsTotal; }
    public BigDecimal getProfitAmount() { return profitAmount; }
    public void setProfitAmount(BigDecimal profitAmount) { this.profitAmount = profitAmount; }
}
