package com.mcollection.erp.product.barcode;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;
import java.util.Map;

/**
 * Public lookup tokens: 128-bit URL-safe random values, SHA-256-hashed at
 * rest, revocable. QR payloads embed {publicLookupBaseUrl}/{rawToken}; the
 * same QR keeps working after stock moves because the token resolves the
 * variant live.
 */
@Service
public class BarcodeTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final BarcodeLookupTokenRepository tokens;
    private final AuditService audit;

    public BarcodeTokenService(BarcodeLookupTokenRepository tokens, AuditService audit) {
        this.tokens = tokens;
        this.audit = audit;
    }

    /** Create a fresh token for a barcode, revoking any previous active token. */
    @Transactional
    public String issueForBarcode(UUID barcodeId, UUID variantId) {
        tokens.findActiveByBarcode(barcodeId).forEach(t -> {
            t.setStatus("REVOKED");
            t.setRevokedAt(java.time.OffsetDateTime.now());
            tokens.save(t);
        });
        String raw = rawToken();
        BarcodeLookupToken t = new BarcodeLookupToken();
        t.setBarcodeId(barcodeId);
        t.setVariantId(variantId);
        t.setTokenHash(sha256Hex(raw));
        t.setTokenRaw(raw);
        t.setTokenHint(raw.substring(0, 8));
        t.setCreatedBy(SecurityUtils.currentUser() != null ? SecurityUtils.requireUser().userId() : null);
        tokens.save(t);
        audit.record("LOOKUP_TOKEN_ISSUED", "BARCODE", barcodeId, Map.of("tokenHint", t.getTokenHint()));
        return raw;
    }

    /** Raw value of the active token for QR label re-rendering (admin surfaces only). */
    @Transactional(readOnly = true)
    public String findActiveRawForBarcode(UUID barcodeId) {
        return tokens.findActiveByBarcode(barcodeId).stream()
                .map(BarcodeLookupToken::getTokenRaw)
                .findFirst()
                .orElseThrow(() -> new ApiExceptions.NotFoundException(
                        "No active lookup token for this barcode — regenerate the QR"));
    }

    @Transactional
    public void revokeForBarcode(UUID barcodeId) {
        tokens.findActiveByBarcode(barcodeId).forEach(t -> {
            t.setStatus("REVOKED");
            t.setRevokedAt(java.time.OffsetDateTime.now());
            tokens.save(t);
        });
        audit.record("LOOKUP_TOKEN_REVOKED", "BARCODE", barcodeId, Map.of());
    }

    /** @return the ACTIVE token row for a raw token value, or null (unknown/revoked/malformed). */
    @Transactional(readOnly = true)
    public BarcodeLookupToken resolve(String rawToken) {
        if (rawToken == null || rawToken.length() < 16 || rawToken.length() > 200
                || !rawToken.matches("[A-Za-z0-9_-]+")) {
            return null;
        }
        return tokens.findByTokenHashAndStatus(sha256Hex(rawToken), "ACTIVE").orElse(null);
    }

    public static String rawToken() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
