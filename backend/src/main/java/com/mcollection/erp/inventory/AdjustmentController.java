package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@Tag(name = "Stock Adjustments")
@RequestMapping("/api/v1/inventory/adjustments")
public class AdjustmentController {

    private final AdjustmentService service;
    private final InventoryAdjustmentRepository adjustments;
    private final InventoryAdjustmentLineRepository lines;
    private final com.mcollection.erp.company.CompanyRepository companies;

    public AdjustmentController(AdjustmentService service, InventoryAdjustmentRepository adjustments,
                                InventoryAdjustmentLineRepository lines,
                                com.mcollection.erp.company.CompanyRepository companies) {
        this.service = service;
        this.adjustments = adjustments;
        this.lines = lines;
        this.companies = companies;
    }

    public record AdjustmentView(String id, String adjustmentNo, String warehouseId, String status,
                                 String reasonCode, String reasonNote, boolean requiresApproval,
                                 String createdBy, String submittedAt, String approvedAt,
                                 String rejectionReason, List<Map<String, Object>> lines, Long version) {}

    private UUID companyId() {
        var p = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        return p.companyId() != null ? p.companyId() : companies.requirePrimary().getId();
    }

    @Operation(summary = "Create a stock adjustment (draft, before/after quantities captured)")
    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_ADJUSTMENT_CREATE + "')")
    public ResponseEntity<AdjustmentView> create(@RequestBody AdjustmentService.AdjustmentRequest req) {
        return ResponseEntity.status(201).body(toView(service.create(req), lines));
    }

    @Operation(summary = "List adjustments")
    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Page<AdjustmentView> list(@RequestParam(required = false) String status,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        Page<InventoryAdjustment> p = (status == null || status.isBlank())
                ? adjustments.findByCompanyIdOrderByCreatedAtDescIdDesc(companyId(), PageRequest.of(page, size))
                : adjustments.findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(companyId(), status, PageRequest.of(page, size));
        return p.map(a -> toView(a, lines));
    }

    @Operation(summary = "Adjustment details")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public AdjustmentView get(@PathVariable UUID id) {
        return toView(adjustments.findById(id)
                .orElseThrow(() -> new com.mcollection.erp.shared.api.ApiExceptions.NotFoundException("Adjustment not found")), lines);
    }

    @Operation(summary = "Submit for approval")
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_ADJUSTMENT_CREATE + "')")
    public AdjustmentView submit(@PathVariable UUID id) {
        return toView(service.submit(id), lines);
    }

    @Operation(summary = "Approve (self-approval blocked by policy)")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_ADJUSTMENT_APPROVE + "')")
    public AdjustmentView approve(@PathVariable UUID id) {
        return toView(service.approve(id), lines);
    }

    @Operation(summary = "Reject with a mandatory reason")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_ADJUSTMENT_APPROVE + "')")
    public AdjustmentView reject(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return toView(service.reject(id, body.get("reason")), lines);
    }

    @Operation(summary = "Post an approved adjustment to stock (ledger-backed)")
    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_ADJUSTMENT_APPROVE + "')")
    public AdjustmentView post(@PathVariable UUID id) {
        return toView(service.post(id), lines);
    }

    static AdjustmentView toView(InventoryAdjustment a, InventoryAdjustmentLineRepository lineRepo) {
        return new AdjustmentView(a.getId().toString(), a.getAdjustmentNo(), a.getWarehouseId().toString(),
                a.getStatus(), a.getReasonCode(), a.getReasonNote(), a.isRequiresApproval(),
                a.getCreatedBy().toString(),
                a.getSubmittedAt() != null ? a.getSubmittedAt().toString() : null,
                a.getApprovedAt() != null ? a.getApprovedAt().toString() : null,
                a.getRejectionReason(),
                lineRepo.findByAdjustmentIdOrderByIdAsc(a.getId()).stream()
                        .<Map<String, Object>>map(l -> Map.of(
                                "variantId", l.getVariantId().toString(),
                                "locationId", l.getLocationId().toString(),
                                "stockStatus", l.getStockStatus(),
                                "currentQty", l.getCurrentQty(),
                                "newQty", l.getNewQty(),
                                "deltaQty", l.getDeltaQty()))
                        .collect(Collectors.toList()),
                a.getVersion());
    }
}
