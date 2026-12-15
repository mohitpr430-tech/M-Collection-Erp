package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Stock Reservations")
@RequestMapping("/api/v1/inventory/reservations")
public class ReservationController {

    private final ReservationService service;
    private final InventoryReservationRepository reservations;
    private final JdbcTemplate jdbc;

    public ReservationController(ReservationService service, InventoryReservationRepository reservations,
                                 JdbcTemplate jdbc) {
        this.service = service;
        this.reservations = reservations;
        this.jdbc = jdbc;
    }

    @Operation(summary = "Reserve stock (idempotent per source+order; never reduces on-hand)")
    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_RESERVATION_MANAGE + "')")
    public ResponseEntity<Map<String, Object>> reserve(@RequestBody ReservationService.ReserveRequest req,
                                                       @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        InventoryReservation r = service.reserve(req, idemKey);
        return ResponseEntity.status(201).body(toView(r));
    }

    @Operation(summary = "List reservations")
    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_RESERVATION_MANAGE + "')")
    public Page<Map<String, Object>> list(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200));
        Page<InventoryReservation> p = (status != null && !status.isBlank())
                ? reservations.findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(companyId(), status, pageable)
                : reservations.findByCompanyIdOrderByCreatedAtDescIdDesc(companyId(), pageable);
        return p.map(this::toView);
    }

    @Operation(summary = "Release a reservation (frees availability)")
    @PostMapping("/{id}/release")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_RESERVATION_MANAGE + "')")
    public ResponseEntity<Map<String, Object>> release(@PathVariable UUID id,
                                                       @RequestBody(required = false) java.util.Map<String, String> body) {
        return ResponseEntity.ok(toView(service.release(id, body == null ? null : body.get("reason"))));
    }

    private UUID companyId() {
        var p = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        return p.companyId() != null ? p.companyId()
                : jdbc.queryForObject("SELECT id FROM companies LIMIT 1", UUID.class);
    }

    private Map<String, Object> toView(InventoryReservation r) {
        return Map.of(
                "id", r.getId().toString(),
                "variantId", r.getVariantId().toString(),
                "warehouseId", r.getWarehouseId().toString(),
                "locationId", r.getLocationId() != null ? r.getLocationId().toString() : "",
                "quantity", r.getQuantity(),
                "source", r.getSource(),
                "referenceOrderId", r.getReferenceOrderId() == null ? "" : r.getReferenceOrderId(),
                "status", r.getStatus(),
                "expiresAt", r.getExpiresAt() != null ? r.getExpiresAt().toString() : "");
    }
}
