package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.product.importexport.ImportJob;
import com.mcollection.erp.product.importexport.ImportJobRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Opening Stock")
@RequestMapping("/api/v1/inventory/opening-stock")
public class OpeningStockController {

    private final OpeningStockService service;
    private final ImportJobRepository jobs;

    public OpeningStockController(OpeningStockService service, ImportJobRepository jobs) {
        this.service = service;
        this.jobs = jobs;
    }

    @Operation(summary = "Post a manual opening stock entry (ledger-backed, audited)")
    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_OPENING_STOCK + "')")
    public ResponseEntity<Map<String, Object>> post(@RequestBody OpeningStockService.OpeningStockRequest req,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return ResponseEntity.status(201).body(service.post(req, idemKey));
    }

    @Operation(summary = "Bulk opening stock CSV — PREVIEW (row-level validation, nothing posted)")
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_OPENING_STOCK + "')")
    public Map<String, Object> importPreview(@RequestBody String csv,
                                             @RequestParam(defaultValue = "opening-stock.csv") String fileName) {
        return service.importPreview(csv, fileName);
    }

    @Operation(summary = "Commit a reviewed opening-stock import (atomic per row; invalid rows skipped)")
    @PostMapping("/import/{jobId}/commit")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_OPENING_STOCK + "')")
    public Map<String, Object> importCommit(@PathVariable UUID jobId) {
        return service.importCommit(jobId);
    }

    @Operation(summary = "Opening stock CSV template")
    @GetMapping("/template")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_OPENING_STOCK + "')")
    public ResponseEntity<String> template() {
        return ResponseEntity.ok().header("Content-Type", "text/csv")
                .header("Content-Disposition", "attachment; filename=opening-stock-template.csv")
                .body(String.join("\n", service.template()));
    }

    @Operation(summary = "Import job status/report")
    @GetMapping("/import/{jobId}")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_OPENING_STOCK + "')")
    public Map<String, Object> job(@PathVariable UUID jobId) {
        ImportJob job = jobs.findById(jobId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Import job not found"));
        return Map.of("id", job.getId().toString(), "entityType", job.getEntityType(),
                "status", job.getStatus(), "totalRows", job.getTotalRows(),
                "validRows", job.getValidRows(), "errorRows", job.getErrorRows(),
                "errorSummary", job.getErrorSummary() == null ? "" : job.getErrorSummary(),
                "committedAt", job.getCommittedAt() == null ? "" : job.getCommittedAt().toString());
    }
}
