package com.mcollection.erp.product.barcode;

import com.mcollection.erp.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Opaque, revocable public-lookup token for a barcode. Only the SHA-256 hash
 * is stored; the raw token exists solely inside the QR URL (Google Lens
 * target). Tokens are non-sequential and 128-bit random.
 */
@Entity
@Table(name = "barcode_lookup_tokens")
public class BarcodeLookupToken extends BaseEntity {

    @Column(name = "barcode_id", nullable = false)
    private UUID barcodeId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    /** The value embedded in the QR label (needed to re-render labels). */
    @Column(name = "token_raw", nullable = false, length = 64)
    private String tokenRaw;

    @Column(name = "token_hint", nullable = false, length = 12)
    private String tokenHint;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE"; // ACTIVE | REVOKED

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    public UUID getBarcodeId() { return barcodeId; }
    public void setBarcodeId(UUID barcodeId) { this.barcodeId = barcodeId; }
    public UUID getVariantId() { return variantId; }
    public void setVariantId(UUID variantId) { this.variantId = variantId; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public String getTokenRaw() { return tokenRaw; }
    public void setTokenRaw(String tokenRaw) { this.tokenRaw = tokenRaw; }
    public String getTokenHint() { return tokenHint; }
    public void setTokenHint(String tokenHint) { this.tokenHint = tokenHint; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }
}
