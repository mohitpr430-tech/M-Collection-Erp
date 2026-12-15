package com.mcollection.erp.inventory;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Physical/cycle stock counts. Saving counted quantities NEVER touches
 * inventory — only an APPROVED session posts a STOCK_COUNT_VARIANCE movement
 * per differed line through the StockPostingService.
 */
@Service
public class StockCountService {

    public record CountLineRequest(String variantId, String countedQty) {}

    public record CreateCountRequest(String warehouseId, String locationId, String scope,
                                     List<String> variantIds, String note) {}

    public record EntryRequest(String variantId, String locationId, String stockStatus, String countedQty) {}

    private final StockCountSessionRepository sessions;
    private final StockCountLineRepository countLines;
    private final StockPostingService posting;
    private final DocNumberService docNumbers;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public StockCountService(StockCountSessionRepository sessions, StockCountLineRepository countLines,
                             StockPostingService posting, DocNumberService docNumbers,
                             CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.sessions = sessions;
        this.countLines = countLines;
        this.posting = posting;
        this.docNumbers = docNumbers;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Create a count session and snapshot system quantities (FULL / LOCATION / VARIANT_LIST). */
    @Transactional
    public StockCountSession create(CreateCountRequest req) {
        UUID warehouseId = InventoryQueryService.parseUuid(req.warehouseId(), "warehouseId");
        UUID locationId = req.locationId() != null && !req.locationId().isBlank()
                ? InventoryQueryService.parseUuid(req.locationId(), "locationId") : null;
        String scope = req.scope() == null ? "FULL" : req.scope();
        if (!List.of("FULL", "LOCATION", "VARIANT_LIST").contains(scope)) {
            throw new ApiExceptions.ValidationException("scope must be FULL, LOCATION or VARIANT_LIST");
        }
        if ("LOCATION".equals(scope) && locationId == null) {
            throw new ApiExceptions.ValidationException("LOCATION scope requires locationId");
        }

        StockCountSession s = new StockCountSession();
        s.setCompanyId(companies.requirePrimary().getId());
        s.setCountNo(docNumbers.next("CNT"));
        s.setWarehouseId(warehouseId);
        s.setLocationId(locationId);
        s.setScope(scope);
        s.setNote(req.note());
        s.setCreatedBy(SecurityUtils.requireUser().userId());
        sessions.save(s);

        // snapshot the system quantities for the scoped balances
        List<Map<String, Object>> snapshot = jdbc.queryForList("""
                SELECT b.variant_id, b.location_id, b.stock_status, b.on_hand_qty
                FROM stock_balances b
                WHERE b.warehouse_id = ?
                  AND (?::uuid IS NULL OR b.location_id = ?::uuid)
                  AND ('FULL' = ? OR 'LOCATION' = ? OR b.variant_id = ANY(?::uuid[]))
                """, warehouseId, locationId, locationId, scope,
                "VARIANT_LIST".equals(scope) ? "VARIANT_LIST" : "LOCATION",
                req.variantIds() == null ? null : "{" + String.join(",", req.variantIds()) + "}");
        if (snapshot.isEmpty() && "VARIANT_LIST".equals(scope)) {
            throw new ApiExceptions.ValidationException("No stock balances found for the selected variants");
        }
        for (Map<String, Object> row : snapshot) {
            StockCountLine line = new StockCountLine();
            line.setSessionId(s.getId());
            line.setVariantId((UUID) row.get("variant_id"));
            line.setLocationId((UUID) row.get("location_id"));
            line.setStockStatus((String) row.get("stock_status"));
            line.setSystemQty((BigDecimal) row.get("on_hand_qty"));
            countLines.save(line);
        }
        audit.record("STOCK_COUNT_CREATED", "STOCK_COUNT_SESSION", s.getId(),
                Map.of("countNo", s.getCountNo(), "scope", scope, "warehouseId", warehouseId.toString(),
                        "lines", snapshot.size()));
        return s;
    }

    /** Record/replace a counted quantity (mobile-assisted barcode counting uses this too). */
    @Transactional
    public StockCountLine saveEntry(UUID sessionId, EntryRequest req) {
        StockCountSession s = sessions.findById(sessionId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Stock count session not found"));
        if (!"IN_PROGRESS".equals(s.getStatus())) {
            throw new ApiExceptions.ValidationException("Session is " + s.getStatus() + "; entries can only be saved while IN_PROGRESS");
        }
        UUID variantId = InventoryQueryService.parseUuid(req.variantId(), "variantId");
        UUID locationId = InventoryQueryService.parseUuid(req.locationId(), "locationId");
        BigDecimal counted = new BigDecimal(req.countedQty() == null ? "0" : req.countedQty().trim());
        if (counted.signum() < 0) throw new ApiExceptions.ValidationException("countedQty cannot be negative");

        String status = req.stockStatus() == null || req.stockStatus().isBlank() ? "SELLABLE" : req.stockStatus();
        StockCountLine line = countLines
                .findBySessionIdAndVariantIdAndLocationIdAndStockStatus(sessionId, variantId, locationId, status)
                .orElseGet(() -> {
                    // ad-hoc line (e.g. found stock at an unlisted location)
                    Map<String, Object> sys = jdbc.queryForMap("""
                            SELECT COALESCE(SUM(on_hand_qty), 0) AS on_hand FROM stock_balances
                            WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                            """, variantId, locationId, status);
                    StockCountLine l = new StockCountLine();
                    l.setSessionId(sessionId);
                    l.setVariantId(variantId);
                    l.setLocationId(locationId);
                    l.setStockStatus(status);
                    l.setSystemQty((BigDecimal) sys.get("on_hand"));
                    return l;
                });
        line.setCountedQty(counted);
        line.setVarianceQty(counted.subtract(line.getSystemQty()));
        countLines.save(line);
        return line;
    }

    @Transactional
    public StockCountSession submit(UUID id) {
        StockCountSession s = require(id);
        if (!"IN_PROGRESS".equals(s.getStatus())) {
            throw new ApiExceptions.ValidationException("Session is " + s.getStatus());
        }
        List<StockCountLine> lines = countLines.findBySessionIdOrderByIdAsc(id);
        if (lines.isEmpty()) throw new ApiExceptions.ValidationException("No counted lines to submit");
        boolean anyCounted = lines.stream().anyMatch(l -> l.getCountedQty() != null);
        if (!anyCounted) throw new ApiExceptions.ValidationException("Enter at least one counted quantity");
        s.setStatus("SUBMITTED");
        s.setSubmittedBy(SecurityUtils.requireUser().userId());
        s.setSubmittedAt(OffsetDateTime.now());
        s.setUpdatedAt(OffsetDateTime.now());
        sessions.save(s);
        audit.record("STOCK_COUNT_SUBMITTED", "STOCK_COUNT_SESSION", s.getId(), Map.of("countNo", s.getCountNo()));
        return s;
    }

    @Transactional
    public StockCountSession approve(UUID id) {
        StockCountSession s = require(id);
        if (!"SUBMITTED".equals(s.getStatus())) {
            throw new ApiExceptions.ValidationException("Session is " + s.getStatus() + "; expected SUBMITTED");
        }
        if (SecurityUtils.requireUser().userId().equals(s.getCreatedBy())) {
            // counts: creator approval allowed only with a distinct approver permission — enforced by @PreAuthorize
        }
        s.setStatus("APPROVED");
        s.setApprovedBy(SecurityUtils.requireUser().userId());
        s.setApprovedAt(OffsetDateTime.now());
        s.setUpdatedAt(OffsetDateTime.now());
        sessions.save(s);
        audit.record("STOCK_COUNT_APPROVED", "STOCK_COUNT_SESSION", s.getId(),
                Map.of("countNo", s.getCountNo(), "approver", SecurityUtils.actorName()));
        return s;
    }

    /** POST: each differing line becomes a STOCK_COUNT_VARIANCE movement (increase or decrease). */
    @Transactional
    public StockCountSession post(UUID id) {
        StockCountSession s = require(id);
        if (!"APPROVED".equals(s.getStatus())) {
            throw new ApiExceptions.ValidationException("Session is " + s.getStatus() + "; expected APPROVED");
        }
        List<StockCountLine> changed = new ArrayList<>();
        for (StockCountLine line : countLines.findBySessionIdOrderByIdAsc(id)) {
            if (line.getCountedQty() == null || line.getVarianceQty() == null) continue;
            if (line.getVarianceQty().signum() == 0) continue;
            changed.add(line);
        }
        UUID postedMovement = null;
        int postedLines = 0;
        for (StockCountLine line : changed) {
            BigDecimal delta = line.getVarianceQty();
            String reason = "Stock count " + s.getCountNo() + " variance";
            InventoryMovement m;
            if (delta.signum() > 0) {
                m = posting.postAdd(s.getWarehouseId(), line.getLocationId(), line.getVariantId(),
                        line.getStockStatus(), delta, "STOCK_COUNT_VARIANCE", s.getCountNo(), reason, null, null);
            } else {
                m = posting.postRemove(s.getWarehouseId(), line.getLocationId(), line.getVariantId(),
                        line.getStockStatus(), delta.negate(), "STOCK_COUNT_VARIANCE", s.getCountNo(), reason);
            }
            postedMovement = m.getId();
            postedLines++;
        }
        s.setStatus("POSTED");
        s.setPostedMovementId(postedMovement);
        s.setUpdatedAt(OffsetDateTime.now());
        sessions.save(s);
        audit.record("STOCK_COUNT_POSTED", "STOCK_COUNT_SESSION", s.getId(),
                Map.of("countNo", s.getCountNo(), "varianceLines", postedLines));
        return s;
    }

    private StockCountSession require(UUID id) {
        return sessions.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Stock count session not found"));
    }
}
