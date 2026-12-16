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
@Table(name = "external_return_references")
public class ExternalReturnReference extends BaseEntity {

    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "channel_id")
    private UUID channelId;

    @Column(name = "external_return_id", length = 120)
    private String externalReturnId;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "erp_return_id", nullable = false)
    private UUID erpReturnId;

    @Column(name = "status", length = 30)
    private String status;

    @Column(name = "refund_amount", precision = 19, scale = 4)
    private BigDecimal refundAmount;

    @Column(name = "refund_reference", nullable = false, length = 120)
    private String refundReference;

    @Column(name = "external_status", nullable = false, length = 60)
    private String externalStatus;

    @Column(name = "recorded_at")
    private OffsetDateTime recordedAt;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }

    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID v) { this.channelId = v; }

    public String getExternalReturnId() { return externalReturnId; }
    public void setExternalReturnId(String v) { this.externalReturnId = v; }

    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }

    public UUID getErpReturnId() { return erpReturnId; }
    public void setErpReturnId(UUID v) { this.erpReturnId = v; }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }

    public BigDecimal getRefundAmount() { return refundAmount; }
    public void setRefundAmount(BigDecimal v) { this.refundAmount = v; }

    public String getRefundReference() { return refundReference; }
    public void setRefundReference(String v) { this.refundReference = v; }

    public String getExternalStatus() { return externalStatus; }
    public void setExternalStatus(String v) { this.externalStatus = v; }

    public OffsetDateTime getRecordedAt() { return recordedAt; }
    public void setRecordedAt(OffsetDateTime v) { this.recordedAt = v; }
}
