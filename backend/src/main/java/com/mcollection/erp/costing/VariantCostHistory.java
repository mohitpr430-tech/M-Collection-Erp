package com.mcollection.erp.costing;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Immutable WAC event trail (append-only; DB trigger V8). */
@Entity
@Table(name = "variant_cost_history")
public class VariantCostHistory extends BaseEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "event_type", nullable = false, length = 20)
    private String eventType;

    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "event_no", length = 40)
    private String eventNo;

    @Column(name = "qty_before", nullable = false, precision = 14, scale = 2)
    private BigDecimal qtyBefore = BigDecimal.ZERO;

    @Column(name = "qty_after", nullable = false, precision = 14, scale = 2)
    private BigDecimal qtyAfter = BigDecimal.ZERO;

    @Column(name = "cost_before", nullable = false, precision = 19, scale = 6)
    private BigDecimal costBefore = BigDecimal.ZERO;

    @Column(name = "cost_after", nullable = false, precision = 19, scale = 6)
    private BigDecimal costAfter = BigDecimal.ZERO;

    @Column(name = "value_before", nullable = false, precision = 19, scale = 4)
    private BigDecimal valueBefore = BigDecimal.ZERO;

    @Column(name = "value_after", nullable = false, precision = 19, scale = 4)
    private BigDecimal valueAfter = BigDecimal.ZERO;

    @Column(name = "value_delta", nullable = false, precision = 19, scale = 4)
    private BigDecimal valueDelta = BigDecimal.ZERO;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt = OffsetDateTime.now();

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public String getEventNo() { return eventNo; }
    public void setEventNo(String eventNo) { this.eventNo = eventNo; }
    public BigDecimal getQtyBefore() { return qtyBefore; }
    public void setQtyBefore(BigDecimal qtyBefore) { this.qtyBefore = qtyBefore; }
    public BigDecimal getQtyAfter() { return qtyAfter; }
    public void setQtyAfter(BigDecimal qtyAfter) { this.qtyAfter = qtyAfter; }
    public BigDecimal getCostBefore() { return costBefore; }
    public void setCostBefore(BigDecimal costBefore) { this.costBefore = costBefore; }
    public BigDecimal getCostAfter() { return costAfter; }
    public void setCostAfter(BigDecimal costAfter) { this.costAfter = costAfter; }
    public BigDecimal getValueBefore() { return valueBefore; }
    public void setValueBefore(BigDecimal valueBefore) { this.valueBefore = valueBefore; }
    public BigDecimal getValueAfter() { return valueAfter; }
    public void setValueAfter(BigDecimal valueAfter) { this.valueAfter = valueAfter; }
    public BigDecimal getValueDelta() { return valueDelta; }
    public void setValueDelta(BigDecimal valueDelta) { this.valueDelta = valueDelta; }
    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }
}
