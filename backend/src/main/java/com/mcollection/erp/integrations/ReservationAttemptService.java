package com.mcollection.erp.integrations;

import com.mcollection.erp.inventory.InventoryReservation;
import com.mcollection.erp.inventory.ReservationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reservation attempts run in their own transaction: when stock is gone the
 * inner failure rolls back ONLY the attempt, so the importing order's
 * transaction stays clean and can record PENDING_CONFIRMATION honestly.
 */
@Service
public class ReservationAttemptService {

    private final ReservationService reservations;

    public ReservationAttemptService(ReservationService reservations) {
        this.reservations = reservations;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public InventoryReservation attempt(ReservationService.ReserveRequest req, String idemKey) {
        return reservations.reserve(req, idemKey);
    }
}
