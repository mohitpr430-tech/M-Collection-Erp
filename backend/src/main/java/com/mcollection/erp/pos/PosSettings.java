package com.mcollection.erp.pos;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Typed POS configuration per company (V10). Security-relevant limits live here. */
@Entity
@Table(name = "pos_settings")
public class PosSettings extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "gst_enabled", nullable = false)
    private boolean gstEnabled;

    @Column(name = "prices_tax_inclusive", nullable = false)
    private boolean pricesTaxInclusive;

    @Column(name = "default_gst_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal defaultGstRatePercent = BigDecimal.ZERO;

    @Column(name = "seller_state", length = 80)
    private String sellerState;

    @Column(name = "cashier_discount_percent_limit", nullable = false, precision = 5, scale = 2)
    private BigDecimal cashierDiscountPercentLimit = BigDecimal.ZERO;

    @Column(name = "shift_variance_approval_limit", nullable = false, precision = 19, scale = 4)
    private BigDecimal shiftVarianceApprovalLimit = BigDecimal.ZERO;

    @Column(name = "return_policy_text", length = 500)
    private String returnPolicyText;

    @Column(name = "invoice_footer", length = 500)
    private String invoiceFooter;

    @Column(name = "updated_by")
    private UUID updatedBy;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public boolean isGstEnabled() { return gstEnabled; }
    public void setGstEnabled(boolean gstEnabled) { this.gstEnabled = gstEnabled; }
    public boolean isPricesTaxInclusive() { return pricesTaxInclusive; }
    public void setPricesTaxInclusive(boolean pricesTaxInclusive) { this.pricesTaxInclusive = pricesTaxInclusive; }
    public BigDecimal getDefaultGstRatePercent() { return defaultGstRatePercent; }
    public void setDefaultGstRatePercent(BigDecimal v) { this.defaultGstRatePercent = v; }
    public String getSellerState() { return sellerState; }
    public void setSellerState(String sellerState) { this.sellerState = sellerState; }
    public BigDecimal getCashierDiscountPercentLimit() { return cashierDiscountPercentLimit; }
    public void setCashierDiscountPercentLimit(BigDecimal v) { this.cashierDiscountPercentLimit = v; }
    public BigDecimal getShiftVarianceApprovalLimit() { return shiftVarianceApprovalLimit; }
    public void setShiftVarianceApprovalLimit(BigDecimal v) { this.shiftVarianceApprovalLimit = v; }
    public String getReturnPolicyText() { return returnPolicyText; }
    public void setReturnPolicyText(String v) { this.returnPolicyText = v; }
    public String getInvoiceFooter() { return invoiceFooter; }
    public void setInvoiceFooter(String v) { this.invoiceFooter = v; }
    public UUID getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(UUID updatedBy) { this.updatedBy = updatedBy; }
}
