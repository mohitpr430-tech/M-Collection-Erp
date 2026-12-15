package com.mcollection.erp.warehouse;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Warehouses")
public class WarehouseController {

    private final WarehouseService service;

    public WarehouseController(WarehouseService service) {
        this.service = service;
    }

    public record WarehouseView(String id, String code, String name, String addressLine1, String addressLine2,
                                String city, String state, String postalCode, String status,
                                String createdAt, String updatedAt, Long version) {}

    static WarehouseView toView(Warehouse w) {
        return new WarehouseView(w.getId().toString(), w.getCode(), w.getName(), w.getAddressLine1(),
                w.getAddressLine2(), w.getCity(), w.getState(), w.getPostalCode(), w.getStatus(),
                w.getCreatedAt().toString(), w.getUpdatedAt().toString(), w.getVersion());
    }

    @Operation(summary = "List warehouses")
    @GetMapping("/api/v1/warehouses")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_VIEW + "')")
    public List<WarehouseView> list() {
        return service.list().stream().map(WarehouseController::toView).toList();
    }

    @Operation(summary = "Create a warehouse")
    @PostMapping("/api/v1/warehouses")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_CREATE + "')")
    public ResponseEntity<WarehouseView> create(@Valid @RequestBody WarehouseService.WarehouseRequest req) {
        return ResponseEntity.status(201).body(toView(service.create(req)));
    }

    @Operation(summary = "Warehouse details")
    @GetMapping("/api/v1/warehouses/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_VIEW + "')")
    public WarehouseView get(@PathVariable UUID id) {
        return toView(service.list().stream().filter(w -> w.getId().equals(id)).findFirst()
                .orElseThrow(() -> new com.mcollection.erp.shared.api.ApiExceptions.NotFoundException("Warehouse not found")));
    }

    @Operation(summary = "Update a warehouse")
    @PutMapping("/api/v1/warehouses/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_EDIT + "')")
    public WarehouseView update(@PathVariable UUID id, @Valid @RequestBody WarehouseService.WarehouseRequest req,
                                @RequestHeader(value = "If-Match", required = false) Long version) {
        return toView(service.update(id, req, version));
    }

    @Operation(summary = "Warehouse overview with location/rack counts")
    @GetMapping("/api/v1/warehouses/{id}/overview")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_VIEW + "')")
    public Map<String, Object> overview(@PathVariable UUID id) {
        return Map.of("warehouse", toView(service.list().stream()
                        .filter(w -> w.getId().equals(id)).findFirst()
                        .orElseThrow(() -> new com.mcollection.erp.shared.api.ApiExceptions.NotFoundException("Warehouse not found"))));
    }
}
