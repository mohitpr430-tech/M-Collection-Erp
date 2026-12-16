package com.mcollection.erp.inventory;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.AppUserPrincipal;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reservation foundation. Reserving raises reserved_qty (availability drops,
 * on-hand untouched); release lowers it again. Idempotent for order-sourced
 * reservations via the (company, source, reference_order_id) active-unique
 * index. Expiry metadata is recorded; actual consumption happens in later
 * sales phases.
 */
@Service
public class ReservationService {

    public record ReserveRequest(String variantId, String warehouseId, String locationId,
                                 String quantity, String source, String referenceOrderId,
                                 Integer expiryDays) {}

    private final InventoryReservationRepository reservations;
    private final StockPostingService posting;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public ReservationService(InventoryReservationRepository reservations, StockPostingService posting,
                              CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.reservations = reservations;
        this.posting = posting;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public InventoryReservation reserve(ReserveRequest req, String idemKey) {
        if (req.referenceOrderId() != null && !req.referenceOrderId().isBlank()) {
            // idempotent reserve: same (source, order) with an active reservation returns it
            var existing = reservations
                    .findFirstByCompanyIdAndSourceAndReferenceOrderIdAndStatusOrderByCreatedAtAsc(
                            companies.requirePrimary().getId(), sourceOf(req), req.referenceOrderId(), "ACTIVE");
            if (existing.isPresent()) return existing.get();
        }
        UUID variantId = InventoryQueryService.parseUuid(req.variantId(), "variantId");
        UUID warehouseId = InventoryQueryService.parseUuid(req.warehouseId(), "warehouseId");
        BigDecimal qty = parseQty(req.quantity());
        UUID locationId = posting.locationForReservation(warehouseId, variantId,
                req.locationId() != null && !req.locationId().isBlank()
                        ? InventoryQueryService.parseUuid(req.locationId(), "locationId") : null,
                qty);

        InventoryReservation r = new InventoryReservation();
        r.setCompanyId(companies.requirePrimary().getId());
        r.setVariantId(variantId);
        r.setWarehouseId(warehouseId);
        r.setLocationId(locationId);
        r.setQuantity(qty);
        r.setSource(sourceOf(req));
        r.setReferenceOrderId(req.referenceOrderId());
        int expiryDays = req.expiryDays() != null ? req.expiryDays() : 14;
        if (expiryDays < 0 || expiryDays > 365) {
            throw new ApiExceptions.ValidationException("expiryDays must be 0-365");
        }
        if (expiryDays > 0) r.setExpiresAt(OffsetDateTime.now().plusDays(expiryDays));
        // created_by is nullable BY DESIGN (V6): system-initiated reservations
        // (signed webhook imports) have no user principal — the channel HMAC
        // signature is their authentication. HTTP endpoints are RBAC-guarded
        // at the controller layer; audit rows keep their (nullable) actor.
        AppUserPrincipal actor = SecurityUtils.currentUser();
        r.setCreatedBy(actor == null ? null : actor.userId());
        reservations.save(r);
        posting.adjustReserved(r.getCompanyId(), warehouseId, locationId, variantId, qty,
                "RESERVATION_CREATED", r.getId());
        audit.record("RESERVATION_CREATED", "INVENTORY_RESERVATION", r.getId(),
                Map.of("variantId", variantId.toString(), "qty", qty,
                        "source", r.getSource(), "locationId", locationId.toString()));
        return r;
    }

    @Transactional
    public InventoryReservation release(UUID id, String reason) {
        InventoryReservation r = reservations.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Reservation not found"));
        if (!"ACTIVE".equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException("Reservation is " + r.getStatus() + "; only ACTIVE can be released");
        }
        r.setStatus("RELEASED");
        r.setReleasedAt(OffsetDateTime.now());
        r.setReleaseReason(reason == null || reason.isBlank() ? "Manual release" : reason);
        r.setUpdatedAt(OffsetDateTime.now());
        reservations.save(r);
        posting.adjustReserved(r.getCompanyId(), r.getWarehouseId(), r.getLocationId(), r.getVariantId(),
                r.getQuantity().negate(), "RESERVATION_RELEASED", r.getId());
        audit.record("RESERVATION_RELEASED", "INVENTORY_RESERVATION", r.getId(),
                Map.of("variantId", r.getVariantId().toString(), "qty", r.getQuantity(),
                        "reason", r.getReleaseReason()));
        return r;
    }

    /** Mark expired reservations and free their reserved quantity. */
    @Transactional
    public int releaseExpired() {
        List<InventoryReservation> expired = reservations.findExpiredActive();
        int count = 0;
        for (InventoryReservation r : expired) {
            r.setStatus("EXPIRED");
            r.setReleasedAt(OffsetDateTime.now());
            r.setReleaseReason("Expired");
            r.setUpdatedAt(OffsetDateTime.now());
            reservations.save(r);
            posting.adjustReserved(r.getCompanyId(), r.getWarehouseId(), r.getLocationId(), r.getVariantId(),
                    r.getQuantity().negate(), "RESERVATION_EXPIRED", r.getId());
            count++;
        }
        if (count > 0) {
            audit.record("RESERVATIONS_EXPIRED", "INVENTORY_RESERVATION", "batch", Map.of("count", count));
        }
        return count;
    }

    private String sourceOf(ReserveRequest req) {
        String s = req.source() == null || req.source().isBlank() ? "MANUAL" : req.source();
        if (!List.of("MANUAL", "POS", "WHOLESALE", "WEBSITE").contains(s)) {
            throw new ApiExceptions.ValidationException("source must be MANUAL, POS, WHOLESALE or WEBSITE");
        }
        return s;
    }

    private static BigDecimal parseQty(String value) {
        if (value == null || value.isBlank()) throw new ApiExceptions.ValidationException("quantity required");
        try {
            BigDecimal q = new BigDecimal(value.trim());
            if (q.signum() <= 0) throw new ApiExceptions.ValidationException("quantity must be positive");
            return q;
        } catch (NumberFormatException e) {
            throw new ApiExceptions.ValidationException("quantity is not a number: " + value);
        }
    }
}
