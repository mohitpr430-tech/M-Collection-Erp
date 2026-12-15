package com.mcollection.erp.product.importexport;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Product Import/Export")
@SecurityRequirement(name = "bearerAuth")
public class ImportExportController {

    private final CsvProductService csv;
    private final ImportJobRepository jobs;
    private final ImportJobRowRepository jobRows;
    private final CompanyRepository companies;
    private final AuditService audit;

    public ImportExportController(CsvProductService csv, ImportJobRepository jobs,
                                  ImportJobRowRepository jobRows, CompanyRepository companies, AuditService audit) {
        this.csv = csv;
        this.jobs = jobs;
        this.jobRows = jobRows;
        this.companies = companies;
        this.audit = audit;
    }

    public record ImportJobView(String id, String jobType, String status, String fileName,
                                int totalRows, int validRows, int errorRows, String errorSummary,
                                String createdAt, String committedAt) {}

    public record ImportRowView(int rowNumber, String status, String errorMessages, Map<String, String> rawData) {}

    @GetMapping("/import/template")
    @Operation(summary = "Download the CSV import template")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_IMPORT + "')")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=mcollection-products-template.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv.template());
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload and validate a product CSV (preview before commit)")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_IMPORT + "')")
    public ImportJobView upload(@RequestPart("file") MultipartFile file) {
        ImportJob job = csv.uploadAndValidate(currentCompanyId(), file);
        return toJobView(job);
    }

    @GetMapping("/import/{jobId}")
    @Operation(summary = "Import job status and validation report")
    @PreAuthorize("hasAuthority('" + Permissions.IMPORT_JOB_VIEW + "')")
    public Map<String, Object> job(@PathVariable UUID jobId,
                                   @RequestParam(defaultValue = "25") int errorLimit) {
        ImportJob job = jobs.findById(jobId).orElseThrow(() -> new ApiExceptions.NotFoundException("Import job not found"));
        List<ImportRowView> errorRows = new ArrayList<>();
        jobRows.findByJobIdOrderByRowNumberAsc(jobId).stream()
                .filter(r -> "ERROR".equals(r.getStatus()))
                .limit(Math.min(Math.max(errorLimit, 1), 100))
                .forEach(r -> errorRows.add(new ImportRowView(r.getRowNumber(), r.getStatus(),
                        r.getErrorMessages(), parseRaw(r.getRawData()))));
        return Map.of("job", toJobView(job), "errorRows", errorRows);
    }

    @PostMapping("/import/{jobId}/commit")
    @Operation(summary = "Commit a validated import (all valid rows in one transaction)")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_IMPORT + "')")
    public ImportJobView commit(@PathVariable UUID jobId) {
        ImportJob job = csv.commit(jobId);
        return toJobView(job);
    }

    @GetMapping("/import/history")
    @Operation(summary = "Import job history")
    @PreAuthorize("hasAuthority('" + Permissions.IMPORT_JOB_VIEW + "')")
    public List<ImportJobView> history() {
        List<ImportJobView> result = new ArrayList<>();
        jobs.findAll().stream().sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                .limit(100).forEach(j -> result.add(toJobView(j)));
        return result;
    }

    @GetMapping("/export")
    @Operation(summary = "Export products (one row per variant) as CSV")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_EXPORT + "')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String q,
                                         @RequestParam(required = false) String status) {
        byte[] data = csv.exportProducts(currentCompanyId(), q, status);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=mcollection-products-export.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(data);
    }

    private UUID currentCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> parseRaw(String json) {
        try {
            return new tools.jackson.databind.ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static ImportJobView toJobView(ImportJob j) {
        return new ImportJobView(j.getId().toString(), j.getJobType(), j.getStatus(), j.getFileName(),
                j.getTotalRows(), j.getValidRows(), j.getErrorRows(), j.getErrorSummary(),
                j.getCreatedAt().toString(), j.getCommittedAt() != null ? j.getCommittedAt().toString() : null);
    }
}
