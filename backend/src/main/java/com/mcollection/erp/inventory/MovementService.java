package com.mcollection.erp.inventory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * Movement use-cases that must claim the idempotency key INSIDE the same
 * transaction as the posting, so a failed post never burns the client's key.
 */
@Service
public class MovementService {

    private final StockPostingService posting;
    private final IdempotencyService idempotency;

    public MovementService(StockPostingService posting, IdempotencyService idempotency) {
        this.posting = posting;
        this.idempotency = idempotency;
    }

    @Transactional
    public InventoryMovement transfer(UUID warehouseId, UUID fromLocationId, UUID toLocationId,
                                      UUID variantId, String stockStatus, BigDecimal quantity,
                                      String referenceNo, String reason, String capacityOverrideReason,
                                      String idemKey) {
        idempotency.claim("MOVEMENT", idemKey);
        return posting.postTransfer(warehouseId, fromLocationId, toLocationId, variantId, stockStatus,
                quantity, referenceNo, reason, capacityOverrideReason);
    }

    @Transactional
    public Map<String, Object> asTransferResult(InventoryMovement m) {
        return Map.of("movementId", m.getId().toString(), "movementNo", m.getMovementNo(),
                "status", m.getStatus(), "quantity", m.getQuantity());
    }
}
