package com.mcollection.erp.inventory;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.importexport.ImportJob;
import com.mcollection.erp.product.importexport.ImportJobRepository;
import com.mcollection.erp.product.importexport.ImportJobRow;
import com.mcollection.erp.product.importexport.ImportJobRowRepository;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Opening stock: records the physical inventory that exists before the ERP
 * goes live. Posted as OPENING_STOCK ledger movements — never direct balance
 * inserts. Supports manual entry and validated bulk CSV import
 * (preview → commit; an invalid row never corrupts valid data).
 */
@Service
public class OpeningStockService {

    public record OpeningStockLine(String variantId, String locationId, String stockStatus,
                                   String quantity, String packagingOverride, String referenceNo) {}

    public record OpeningStockRequest(String warehouseId, String openingDate, String referenceNo,
                                      String reason, List<OpeningStockLine> lines) {}

    private final StockPostingService posting;
    private final InventoryMovementRepository movements;
    private final ProductVariantRepository variantRepo;
    private final ImportJobRepository jobs;
    private final ImportJobRowRepository jobRows;
    private final IdempotencyService idempotency;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public OpeningStockService(StockPostingService posting, InventoryMovementRepository movements,
                               ProductVariantRepository variantRepo, ImportJobRepository jobs,
                               ImportJobRowRepository jobRows, IdempotencyService idempotency,
                               CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.posting = posting;
        this.movements = movements;
        this.variantRepo = variantRepo;
        this.jobs = jobs;
        this.jobRows = jobRows;
        this.idempotency = idempotency;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /**
     * Post a manual opening stock entry (1..200 lines). Each line becomes one
     * OPENING_STOCK movement + ledger row in this single transaction.
     */
    @Transactional
    public Map<String, Object> post(OpeningStockRequest req, String idemKey) {
        idempotency.claim("OPENING_STOCK", idemKey);
        if (req.lines() == null || req.lines().isEmpty() || req.lines().size() > 200) {
            throw new ApiExceptions.ValidationException("Opening stock needs 1-200 lines");
        }
        UUID warehouseId = InventoryQueryService.parseUuid(req.warehouseId(), "warehouseId");
        if (req.reason() == null || req.reason().isBlank()) {
            throw new ApiExceptions.ValidationException("An opening reason is required (e.g. 'Existing physical inventory at go-live')");
        }
        List<Map<String, Object>> posted = new ArrayList<>();
        for (int i = 0; i < req.lines().size(); i++) {
            OpeningStockLine line = req.lines().get(i);
            try {
                UUID variantId = InventoryQueryService.parseUuid(line.variantId(), "variantId");
                UUID locationId = InventoryQueryService.parseUuid(line.locationId(), "locationId");
                BigDecimal qty = parseQty(line.quantity());
                String status = line.stockStatus() == null || line.stockStatus().isBlank() ? "SELLABLE" : line.stockStatus();
                InventoryMovement m = posting.postAdd(warehouseId, locationId, variantId, status, qty,
                        "OPENING_STOCK", line.referenceNo() != null ? line.referenceNo() : req.referenceNo(),
                        req.reason(), null, null);
                posted.add(Map.of("line", i + 1, "movementNo", m.getMovementNo(), "movementId", m.getId().toString()));
            } catch (ApiExceptions.ApiException e) {
                throw new ApiExceptions.ValidationException("Line " + (i + 1) + ": " + e.getMessage());
            }
        }
        audit.record("OPENING_STOCK_POSTED", "STOCK_MOVEMENT", posted.get(0).get("movementId"),
                Map.of("lines", posted.size(), "warehouseId", warehouseId.toString(),
                        "referenceNo", req.referenceNo() == null ? "" : req.referenceNo()));
        return Map.of("postedLines", posted.size(), "movements", posted);
    }

    // ------------------------------------------------------------- CSV import

    private static final List<String> TEMPLATE_COLUMNS = List.of(
            "warehouse_code", "location_code", "sku", "quantity", "stock_status", "reference_no");

    @Transactional
    public Map<String, Object> importPreview(String csv, String fileName) {
        List<String[]> rows = parseCsv(csv);
        if (rows.isEmpty()) throw new ApiExceptions.ValidationException("CSV is empty");
        String[] header = rows.get(0);
        for (String col : TEMPLATE_COLUMNS) {
            if (!List.of(header).contains(col)) {
                throw new ApiExceptions.ValidationException("CSV template mismatch: missing column '" + col + "'. Download the template first.");
            }
        }
        ImportJob job = new ImportJob();
        job.setCompanyId(companies.requirePrimary().getId());
        job.setJobType("IMPORT");
        job.setEntityType("OPENING_STOCK");
        job.setStatus("AWAITING_REVIEW");
        job.setFileName(fileName);
        job.setTotalRows(rows.size() - 1);
        jobs.save(job);

        int valid = 0, errors = 0;
        StringBuilder summary = new StringBuilder();
        for (int r = 1; r < rows.size(); r++) {
            String[] cells = rows.get(r);
            List<String> rowErrors = validateRow(header, cells);
            ImportJobRow row = new ImportJobRow();
            row.setJobId(job.getId());
            row.setRowNumber(r);
            row.setRawData(toJson(header, cells));
            row.setStatus(rowErrors.isEmpty() ? "VALID" : "ERROR");
            row.setErrorMessages(rowErrors.isEmpty() ? null : String.join("; ", rowErrors));
            jobRows.save(row);
            if (rowErrors.isEmpty()) valid++;
            else {
                errors++;
                if (summary.length() < 4000) summary.append("Row ").append(r).append(": ").append(String.join("; ", rowErrors)).append("\n");
            }
        }
        job.setValidRows(valid);
        job.setErrorRows(errors);
        job.setErrorSummary(summary.toString());
        jobs.save(job);
        audit.record("OPENING_STOCK_IMPORT_PREVIEW", "IMPORT_JOB", job.getId(),
                Map.of("totalRows", job.getTotalRows(), "valid", valid, "errors", errors));
        return Map.of("jobId", job.getId().toString(), "status", job.getStatus(),
                "totalRows", job.getTotalRows(), "validRows", valid, "errorRows", errors,
                "templateColumns", TEMPLATE_COLUMNS);
    }

    /** Commit: posts every valid row; error rows are skipped (never block valid data). */
    @Transactional
    public Map<String, Object> importCommit(UUID jobId) {
        ImportJob job = jobs.findById(jobId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Import job not found"));
        if (!"AWAITING_REVIEW".equals(job.getStatus()) || !"OPENING_STOCK".equals(job.getEntityType())) {
            throw new ApiExceptions.ValidationException("Job is not an open opening-stock import awaiting review");
        }
        List<ImportJobRow> rows = jobRows.findByJobIdOrderByRowNumberAsc(jobId);
        List<String[]> headerRef = null;
        int committed = 0;
        List<Map<String, Object>> movementRefs = new ArrayList<>();
        for (ImportJobRow row : rows) {
            if (!"VALID".equals(row.getStatus())) continue; // invalid rows never commit
            Map<String, String> fields = parsePayload(row.getRawData());
            try {
                UUID warehouseId = requireWarehouseByCode(fields.get("warehouse_code"));
                UUID locationId = requireLocationByCode(warehouseId, fields.get("location_code"));
                UUID variantId = requireVariantBySku(fields.get("sku"));
                BigDecimal qty = parseQty(fields.get("quantity"));
                String status = fields.get("stock_status") == null || fields.get("stock_status").isBlank()
                        ? "SELLABLE" : fields.get("stock_status");
                InventoryMovement m = posting.postAdd(warehouseId, locationId, variantId, status, qty,
                        "OPENING_STOCK", fields.get("reference_no"), "Bulk opening stock import (job " + job.getId() + ")",
                        null, job.getId());
                committed++;
                movementRefs.add(Map.of("row", row.getRowNumber(), "movementNo", m.getMovementNo()));
            } catch (ApiExceptions.ApiException e) {
                // race-free: row revalidated at commit; a now-invalid row is reported, not silently posted
                row.setStatus("ERROR");
                row.setErrorMessages((row.getErrorMessages() == null ? "" : row.getErrorMessages() + "; ")
                        + "commit revalidation: " + e.getMessage());
                jobRows.save(row);
            }
        }
        job.setStatus("COMMITTED");
        job.setCommittedAt(java.time.OffsetDateTime.now());
        job.setValidRows(committed);
        jobs.save(job);
        audit.record("OPENING_STOCK_IMPORT_COMMITTED", "IMPORT_JOB", job.getId(),
                Map.of("committed", committed, "totalValidBefore", rows.size()));
        return Map.of("jobId", job.getId().toString(), "committedRows", committed, "movements", movementRefs);
    }

    @Transactional(readOnly = true)
    public List<String> template() {
        return List.of(String.join(",", TEMPLATE_COLUMNS),
                "WH01,R01-S01,MC-SHO-CH-SMB-SMK1-WHITE-UK08,12,SELLING-REFERENCE,OS-2026-001");
    }

    // ------------------------------------------------------------- helpers

    private List<String[]> parseCsv(String csv) {
        List<String[]> rows = new ArrayList<>();
        for (String line : csv.split("\r?\n")) {
            if (line.isBlank()) continue;
            List<String> cells = new ArrayList<>();
            boolean inQuotes = false;
            StringBuilder cell = new StringBuilder();
            for (int i = 0; i < line.length(); i++) {
                char ch = line.charAt(i);
                if (ch == '"') inQuotes = !inQuotes;
                else if (ch == ',' && !inQuotes) { cells.add(cell.toString()); cell.setLength(0); }
                else cell.append(ch);
            }
            cells.add(cell.toString());
            rows.add(cells.toArray(new String[0]));
        }
        return rows;
    }

    private List<String> validateRow(String[] header, String[] cells) {
        List<String> errors = new ArrayList<>();
        Map<String, String> f = new java.util.LinkedHashMap<>();
        for (int i = 0; i < header.length && i < cells.length; i++) f.put(header[i].trim(), cells[i].trim());
        if (f.get("warehouse_code") == null || f.get("warehouse_code").isBlank()) errors.add("warehouse_code required");
        if (f.get("location_code") == null || f.get("location_code").isBlank()) errors.add("location_code required");
        if (f.get("sku") == null || f.get("sku").isBlank()) errors.add("sku required");
        try {
            BigDecimal qty = parseQty(f.get("quantity"));
            if (qty.signum() <= 0) errors.add("quantity must be positive");
        } catch (Exception e) {
            errors.add("quantity invalid: " + f.get("quantity"));
        }
        if (f.get("warehouse_code") != null) {
            UUID wh = findWarehouseByCode(f.get("warehouse_code"));
            if (wh == null) errors.add("unknown warehouse_code " + f.get("warehouse_code"));
            else if (f.get("location_code") != null && findLocationByCode(wh, f.get("location_code")) == null) {
                errors.add("unknown location_code " + f.get("location_code") + " in warehouse");
            }
        }
        if (f.get("sku") != null && !f.get("sku").isBlank() && findVariantBySku(f.get("sku")) == null) {
            errors.add("unknown sku " + f.get("sku"));
        }
        String st = f.get("stock_status");
        if (st != null && !st.isBlank() && !List.of("SELLABLE", "DAMAGED", "QUARANTINED", "BLOCKED").contains(st)) {
            errors.add("stock_status must be SELLABLE, DAMAGED, QUARANTINED or BLOCKED");
        }
        return errors;
    }

    private UUID requireWarehouseByCode(String code) {
        UUID id = findWarehouseByCode(code);
        if (id == null) throw new ApiExceptions.ValidationException("Unknown warehouse_code " + code);
        return id;
    }

    private UUID requireLocationByCode(UUID warehouseId, String code) {
        UUID id = findLocationByCode(warehouseId, code);
        if (id == null) throw new ApiExceptions.ValidationException("Unknown location_code " + code);
        return id;
    }

    private UUID requireVariantBySku(String sku) {
        UUID id = findVariantBySku(sku);
        if (id == null) throw new ApiExceptions.ValidationException("Unknown sku " + sku);
        return id;
    }

    private UUID findWarehouseByCode(String code) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM warehouses WHERE upper(code) = upper(?)", UUID.class, code);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private UUID findLocationByCode(UUID warehouseId, String code) {
        List<UUID> ids = jdbc.queryForList(
                "SELECT id FROM warehouse_locations WHERE warehouse_id = ? AND upper(code) = upper(?)", UUID.class, warehouseId, code);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private UUID findVariantBySku(String sku) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM product_variants WHERE sku = ?", UUID.class, sku);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static BigDecimal parseQty(String value) {
        if (value == null || value.isBlank()) throw new ApiExceptions.ValidationException("quantity required");
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiExceptions.ValidationException("quantity is not a number: " + value);
        }
    }

    private String toJson(String[] header, String[] cells) {
        Map<String, String> f = new java.util.LinkedHashMap<>();
        for (int i = 0; i < header.length && i < cells.length; i++) f.put(header[i].trim(), cells[i].trim());
        return new tools.jackson.databind.ObjectMapper().writeValueAsString(f);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> parsePayload(String json) {
        return new tools.jackson.databind.ObjectMapper().readValue(json, java.util.Map.class);
    }
}
