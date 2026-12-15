package com.mcollection.erp.warehouse;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Warehouse Locations")
public class LocationController {

    private final LocationService service;
    private final WarehouseService warehouses;

    public LocationController(LocationService service, WarehouseService warehouses) {
        this.service = service;
        this.warehouses = warehouses;
    }

    public record LocationView(String id, String warehouseId, String parentId, String code, String name,
                               String locationType, String status, String capacityQty, String capacityUnit,
                               int sortOrder, String notes, Long version) {}

    static LocationView toView(WarehouseLocation l) {
        return new LocationView(l.getId().toString(), l.getWarehouse().getId().toString(),
                l.getParent() != null ? l.getParent().getId().toString() : null,
                l.getCode(), l.getName(), l.getLocationType(), l.getStatus(),
                l.getCapacityQty() != null ? l.getCapacityQty().toPlainString() : null,
                l.getCapacityUnit(), l.getSortOrder(), l.getNotes(), l.getVersion());
    }

    @Operation(summary = "Location tree (flat, ordered) for a warehouse")
    @GetMapping("/api/v1/warehouses/{id}/locations")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public List<LocationView> locations(@PathVariable UUID id) {
        return service.listByWarehouse(id).stream().map(LocationController::toView).toList();
    }

    @Operation(summary = "Create a location (zone/rack/shelf/bin)")
    @PostMapping("/api/v1/locations")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_CREATE + "')")
    public ResponseEntity<LocationView> create(@Valid @RequestBody LocationService.LocationRequest req) {
        WarehouseLocation l = service.create(UUID.fromString(req.warehouseId()), req);
        return ResponseEntity.status(201).body(toView(l));
    }

    @Operation(summary = "Location details")
    @GetMapping("/api/v1/locations/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public LocationView get(@PathVariable UUID id) {
        return toView(service.get(id));
    }

    @Operation(summary = "Update a location (name/status/notes)")
    @PutMapping("/api/v1/locations/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_EDIT + "')")
    public LocationView update(@PathVariable UUID id, @Valid @RequestBody LocationService.LocationRequest req,
                               @RequestHeader(value = "If-Match", required = false) Long version) {
        return toView(service.update(id, req, version));
    }

    @Operation(summary = "Create a rack with N default shelves (default 4, configurable)")
    @PostMapping("/api/v1/racks")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_CREATE + "')")
    public ResponseEntity<List<LocationView>> createRack(@Valid @RequestBody LocationService.RackRequest req) {
        return ResponseEntity.status(201).body(service.createRack(req).stream().map(LocationController::toView).toList());
    }

    @Operation(summary = "Rack details")
    @GetMapping("/api/v1/racks/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public LocationView rack(@PathVariable UUID id) {
        return toView(service.get(id));
    }

    @Operation(summary = "Update a rack (name/status/notes)")
    @PutMapping("/api/v1/racks/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_EDIT + "')")
    public LocationView updateRack(@PathVariable UUID id, @Valid @RequestBody LocationService.LocationRequest req,
                                   @RequestHeader(value = "If-Match", required = false) Long version) {
        return toView(service.update(id, req, version));
    }

    @Operation(summary = "Shelves of a rack")
    @GetMapping("/api/v1/racks/{id}/shelves")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public List<LocationView> shelves(@PathVariable UUID id) {
        return service.shelvesOfRack(id).stream().map(LocationController::toView).toList();
    }

    @Operation(summary = "Add a shelf to an existing rack")
    @PostMapping("/api/v1/racks/{id}/shelves")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_CREATE + "')")
    public ResponseEntity<LocationView> addShelf(@PathVariable UUID id, @Valid @RequestBody LocationService.LocationRequest req) {
        LocationService.LocationRequest withParent = new LocationService.LocationRequest(
                req.warehouseId(), id.toString(), req.code(), req.name(), "SHELF", req.status(),
                req.sortOrder(), req.capacityUnit(), req.notes());
        WarehouseLocation l = service.create(UUID.fromString(req.warehouseId()), withParent);
        return ResponseEntity.status(201).body(toView(l));
    }

    @Operation(summary = "Shelf details")
    @GetMapping("/api/v1/shelves/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public LocationView shelf(@PathVariable UUID id) {
        return toView(service.get(id));
    }

    @Operation(summary = "Update shelf capacity/status — capacity reduction below occupancy needs LOCATION_CAPACITY_OVERRIDE + reason")
    @PutMapping("/api/v1/shelves/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_EDIT + "')")
    public LocationView shelf(@PathVariable UUID id, @Valid @RequestBody LocationService.ShelfCapacityRequest req,
                              @RequestHeader(value = "If-Match", required = false) Long version) {
        return toView(service.updateShelfCapacity(id, req, version));
    }

    @Operation(summary = "Capacity of a location (pair-equivalents: capacity, occupied, available)")
    @GetMapping("/api/v1/locations/{id}/capacity")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public LocationService.CapacityView capacity(@PathVariable UUID id) {
        return service.capacity(id);
    }

    @Operation(summary = "Warehouse overview: location counts by type")
    @GetMapping("/api/v1/warehouses/{id}/racks")
    @PreAuthorize("hasAuthority('" + Permissions.LOCATION_VIEW + "')")
    public List<LocationView> racks(@PathVariable UUID id) {
        return service.racksOfWarehouse(id).stream().map(LocationController::toView).toList();
    }
}
