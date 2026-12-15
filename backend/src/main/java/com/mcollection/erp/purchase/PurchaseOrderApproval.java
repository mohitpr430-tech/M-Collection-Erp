package com.mcollection.erp.purchase;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Human-auditable workflow trail for one purchase order. */
@Entity
@Table(name = "purchase_order_approvals")
public class PurchaseOrderApproval extends BaseEntity {

    @Column(name = "po_id", nullable = false)
    private UUID poId;

    @Column(name = "action", nullable = false, length = 20)
    private String action;

    @Column(name = "comment", length = 400)
    private String comment;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "actor_name", length = 120)
    private String actorName;

    @Column(name = "acted_at", nullable = false)
    private OffsetDateTime actedAt = OffsetDateTime.now();

    public UUID getPoId() { return poId; }
    public void setPoId(UUID poId) { this.poId = poId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }
    public String getActorName() { return actorName; }
    public void setActorName(String actorName) { this.actorName = actorName; }
    public OffsetDateTime getActedAt() { return actedAt; }
    public void setActedAt(OffsetDateTime actedAt) { this.actedAt = actedAt; }
}
