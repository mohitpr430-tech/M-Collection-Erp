package com.mcollection.erp.inventory;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Duplicate-submission guard on the Phase 1 idempotency_keys table:
 * claim(scope, key) fails the whole transaction on a repeated key.
 * Callers pass a scope like "OPENING_STOCK"/"MOVEMENT"/"RESERVATION".
 */
@Service
public class IdempotencyService {

    private final JdbcTemplate jdbc;

    public IdempotencyService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param idemKey client-supplied Idempotency-Key (optional); no-op when absent
     * @return true when the key is new (first submission)
     * @throws com.mcollection.erp.shared.api.ApiExceptions.ConflictException on duplicate
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claim(String scope, String idemKey) {
        if (idemKey == null || idemKey.isBlank()) return true;
        if (idemKey.length() > 150) idemKey = idemKey.substring(0, 150);
        try {
            jdbc.update("INSERT INTO idempotency_keys (scope, idem_key) VALUES (?, ?)", scope, idemKey);
            return true;
        } catch (DuplicateKeyException e) {
            throw new com.mcollection.erp.shared.api.ApiExceptions.ConflictException(
                    "Duplicate submission: this Idempotency-Key was already used (scope " + scope + ")");
        }
    }

    /** Housekeeping for expired claims (safe to call periodically). */
    @Transactional
    public int purgeExpired() {
        return jdbc.update("DELETE FROM idempotency_keys WHERE expires_at < now()");
    }
}
