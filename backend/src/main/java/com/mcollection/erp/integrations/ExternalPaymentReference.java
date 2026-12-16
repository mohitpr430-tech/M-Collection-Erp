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
@Table(name = "external_payment_references")
public class ExternalPaymentReference extends BaseEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "provider", nullable = false, length = 60)
    private String provider;

    @Column(name = "external_txn_id", length = 120)
    private String externalTxnId;

    @Column(name = "amount", precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "payment_date", nullable = false)
    private OffsetDateTime paymentDate;

    @Column(name = "external_status", length = 40)
    private String externalStatus;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "refund_reference", nullable = false, length = 120)
    private String refundReference;

    @Column(name = "settlement_reference", nullable = false, length = 120)
    private String settlementReference;

    @Column(name = "recorded_at")
    private OffsetDateTime recordedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }

    public String getProvider() { return provider; }
    public void setProvider(String v) { this.provider = v; }

    public String getExternalTxnId() { return externalTxnId; }
    public void setExternalTxnId(String v) { this.externalTxnId = v; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }

    public OffsetDateTime getPaymentDate() { return paymentDate; }
    public void setPaymentDate(OffsetDateTime v) { this.paymentDate = v; }

    public String getExternalStatus() { return externalStatus; }
    public void setExternalStatus(String v) { this.externalStatus = v; }

    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }

    public String getRefundReference() { return refundReference; }
    public void setRefundReference(String v) { this.refundReference = v; }

    public String getSettlementReference() { return settlementReference; }
    public void setSettlementReference(String v) { this.settlementReference = v; }

    public OffsetDateTime getRecordedAt() { return recordedAt; }
    public void setRecordedAt(OffsetDateTime v) { this.recordedAt = v; }
}
