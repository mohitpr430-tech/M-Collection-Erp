package com.mcollection.erp.integrations;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Phase 6 omnichannel integration entity. */
@Entity
@Table(name = "external_orders")
public class ExternalOrder extends VersionedEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "external_order_id", length = 120)
    private String externalOrderId;

    @Column(name = "external_order_no", nullable = false, length = 80)
    private String externalOrderNo;

    @Column(name = "status", length = 30)
    private String status;

    @Column(name = "external_status", nullable = false, length = 60)
    private String externalStatus;

    @Column(name = "customer_name", nullable = false, length = 160)
    private String customerName;

    @Column(name = "customer_mobile", nullable = false, length = 40)
    private String customerMobile;

    @Column(name = "shipping_address", nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String shippingAddress;

    @Column(name = "billing_address", nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String billingAddress;

    @Column(name = "order_date")
    private OffsetDateTime orderDate;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "subtotal", precision = 19, scale = 4)
    private BigDecimal subtotal;

    @Column(name = "discount_total", precision = 19, scale = 4)
    private BigDecimal discountTotal;

    @Column(name = "tax_total", precision = 19, scale = 4)
    private BigDecimal taxTotal;

    @Column(name = "shipping_charge", precision = 19, scale = 4)
    private BigDecimal shippingCharge;

    @Column(name = "total_amount", precision = 19, scale = 4)
    private BigDecimal totalAmount;

    @Column(name = "external_payment_status", nullable = false, length = 40)
    private String externalPaymentStatus;

    @Column(name = "payment_method", nullable = false, length = 40)
    private String paymentMethod;

    @Column(name = "fulfillment_status", length = 30)
    private String fulfillmentStatus;

    @Column(name = "review_status", length = 20)
    private String reviewStatus;

    @Column(name = "reservation_id", nullable = false)
    private UUID reservationId;

    @Column(name = "cancel_reason", nullable = false, length = 400)
    private String cancelReason;

    @Column(name = "sync_error", nullable = false, length = 500)
    private String syncError;

    @Column(name = "imported_by", nullable = false)
    private UUID importedBy;

    @Column(name = "imported_at")
    private OffsetDateTime importedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getExternalOrderId() { return externalOrderId; }
    public void setExternalOrderId(String v) { this.externalOrderId = v; }

    public String getExternalOrderNo() { return externalOrderNo; }
    public void setExternalOrderNo(String v) { this.externalOrderNo = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public String getExternalStatus() { return externalStatus; }
    public void setExternalStatus(String v) { this.externalStatus = v; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String v) { this.customerName = v; }

    public String getCustomerMobile() { return customerMobile; }
    public void setCustomerMobile(String v) { this.customerMobile = v; }

    public String getShippingAddress() { return shippingAddress; }
    public void setShippingAddress(String v) { this.shippingAddress = v; }

    public String getBillingAddress() { return billingAddress; }
    public void setBillingAddress(String v) { this.billingAddress = v; }

    public OffsetDateTime getOrderDate() { return orderDate; }
    public void setOrderDate(OffsetDateTime v) { this.orderDate = v; }

    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }

    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal v) { this.subtotal = v; }

    public BigDecimal getDiscountTotal() { return discountTotal; }
    public void setDiscountTotal(BigDecimal v) { this.discountTotal = v; }

    public BigDecimal getTaxTotal() { return taxTotal; }
    public void setTaxTotal(BigDecimal v) { this.taxTotal = v; }

    public BigDecimal getShippingCharge() { return shippingCharge; }
    public void setShippingCharge(BigDecimal v) { this.shippingCharge = v; }

    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal v) { this.totalAmount = v; }

    public String getExternalPaymentStatus() { return externalPaymentStatus; }
    public void setExternalPaymentStatus(String v) { this.externalPaymentStatus = v; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String v) { this.paymentMethod = v; }

    public String getFulfillmentStatus() { return fulfillmentStatus; }
    public void setFulfillmentStatus(String v) { this.fulfillmentStatus = v; }

    public String getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(String v) { this.reviewStatus = v; }

    public UUID getReservationId() { return reservationId; }
    public void setReservationId(UUID v) { this.reservationId = v; }

    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String v) { this.cancelReason = v; }

    public String getSyncError() { return syncError; }
    public void setSyncError(String v) { this.syncError = v; }

    public UUID getImportedBy() { return importedBy; }
    public void setImportedBy(UUID v) { this.importedBy = v; }

    public OffsetDateTime getImportedAt() { return importedAt; }
    public void setImportedAt(OffsetDateTime v) { this.importedAt = v; }
}
