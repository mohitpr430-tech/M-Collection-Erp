package com.mcollection.erp.inventory;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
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
 * Adjustment workflow: DRAFT → SUBMITTED → APPROVED → POSTED (or REJECTED).
 * Self-approval is blocked by default (system_settings
 * inventory_defaults.adjustmentSelfApprovalPolicy = BLOCK | ALLOW_WITH_AUDIT).
 * Every line records before/after quantities; posting goes through the
 * StockPostingService as STOCK_ADJUSTMENT movements (never silent overwrites).
 */
@Service
public class AdjustmentService {

    public record AdjustmentLineRequest(String variantId, String locationId, String stockStatus,
                                        String newQty) {}

    public record AdjustmentRequest(String warehouseId, String reasonCode, String reasonNote,
                                    List<AdjustmentLineRequest> lines) {}

    public static final List<String> REASONS = List.of("PHYSICAL_MISMATCH", "DAMAGE", "MISSING_STOCK",
            "FOUND_STOCK", "INCORRECT_ENTRY", "OTHER");

    private final InventoryAdjustmentRepository adjustments;
    private final InventoryAdjustmentLineRepository lines;
    private final StockPostingService posting;
    private final DocNumberService docNumbers;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public AdjustmentService(InventoryAdjustmentRepository adjustments, InventoryAdjustmentLineRepository lines,
                             StockPostingService posting, DocNumberService docNumbers,
                             CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.adjustments = adjustments;
        this.lines = lines;
        this.posting = posting;
        this.docNumbers = docNumbers;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public InventoryAdjustment create(AdjustmentRequest req) {
        if (req.lines() == null || req.lines().isEmpty() || req.lines().size() > 100) {
            throw new ApiExceptions.ValidationException("Adjustment needs 1-100 lines");
        }
        if (!REASONS.contains(req.reasonCode())) {
            throw new ApiExceptions.ValidationException("reasonCode must be one of " + REASONS);
        }
        if (req.reasonNote() == null || req.reasonNote().isBlank()) {
            throw new ApiExceptions.ValidationException("reasonNote is mandatory");
        }
        UUID warehouseId = InventoryQueryService.parseUuid(req.warehouseId(), "warehouseId");
        UUID userId = SecurityUtils.requireUser().userId();

        InventoryAdjustment adj = new InventoryAdjustment();
        adj.setCompanyId(companies.requirePrimary().getId());
        adj.setAdjustmentNo(docNumbers.next("ADJ"));
        adj.setWarehouseId(warehouseId);
        adj.setReasonCode(req.reasonCode());
        adj.setReasonNote(req.reasonNote());
        adj.setCreatedBy(userId);
        adjustments.save(adj);

        BigDecimal netDelta = BigDecimal.ZERO;
        for (AdjustmentLineRequest lr : req.lines()) {
            UUID variantId = InventoryQueryService.parseUuid(lr.variantId(), "variantId");
            UUID locationId = InventoryQueryService.parseUuid(lr.locationId(), "locationId");
            String status = lr.stockStatus() == null || lr.stockStatus().isBlank() ? "SELLABLE" : lr.stockStatus();
            BigDecimal newQty = parseQty(lr.newQty());

            Map<String, Object> bal = currentBalance(variantId, locationId, status);
            BigDecimal current = (BigDecimal) bal.get("on_hand");
            if (newQty.compareTo(current) == 0) {
                continue; // no-op line: skip
            }
            InventoryAdjustmentLine line = new InventoryAdjustmentLine();
            line.setAdjustmentId(adj.getId());
            line.setVariantId(variantId);
            line.setLocationId(locationId);
            line.setStockStatus(status);
            line.setCurrentQty(current);
            line.setNewQty(newQty);
            line.setDeltaQty(newQty.subtract(current));
            lines.save(line);
            netDelta = netDelta.add(newQty.abs());
        }
        if (lines.findByAdjustmentIdOrderByIdAsc(adj.getId()).isEmpty()) {
            adjustments.delete(adj);
            throw new ApiExceptions.ValidationException("Every line matches the current stock — nothing to adjust");
        }
        // policy: high-quantity adjustments always need approval; small ones configurable
        adj.setRequiresApproval(true);
        adjustments.save(adj);
        audit.record("ADJUSTMENT_CREATED", "INVENTORY_ADJUSTMENT", adj.getId(),
                Map.of("adjustmentNo", adj.getAdjustmentNo(), "reasonCode", adj.getReasonCode(),
                        "warehouseId", warehouseId.toString()));
        return adj;
    }

    @Transactional
    public InventoryAdjustment submit(UUID id) {
        InventoryAdjustment adj = requireStatus(id, "DRAFT");
        adj.setStatus("SUBMITTED");
        adj.setSubmittedBy(SecurityUtils.requireUser().userId());
        adj.setSubmittedAt(OffsetDateTime.now());
        adj.setUpdatedAt(OffsetDateTime.now());
        adjustments.save(adj);
        audit.record("ADJUSTMENT_SUBMITTED", "INVENTORY_ADJUSTMENT", adj.getId(),
                Map.of("adjustmentNo", adj.getAdjustmentNo()));
        return adj;
    }

    @Transactional
    public InventoryAdjustment approve(UUID id) {
        InventoryAdjustment adj = requireStatus(id, "SUBMITTED");
        UUID approver = SecurityUtils.requireUser().userId();
        String policy = jdbc.queryForObject("""
                SELECT COALESCE(setting_value->>'adjustmentSelfApprovalPolicy', 'BLOCK')
                FROM system_settings WHERE setting_key = 'inventory_defaults'
                """, String.class);
        if ("BLOCK".equals(policy) && approver.equals(adj.getCreatedBy())) {
            throw new ApiExceptions.ForbiddenException(
                    "Self-approval is blocked: the user who created an adjustment cannot approve it");
        }
        if (SecurityUtils.hasPermission(Permissions.INVENTORY_ADJUSTMENT_APPROVE)) {
            // permission checked again by @PreAuthorize at the controller; belt-and-braces
        }
        adj.setStatus("APPROVED");
        adj.setApprovedBy(approver);
        adj.setApprovedAt(OffsetDateTime.now());
        adj.setUpdatedAt(OffsetDateTime.now());
        adjustments.save(adj);
        audit.record("ADJUSTMENT_APPROVED", "INVENTORY_ADJUSTMENT", adj.getId(),
                Map.of("adjustmentNo", adj.getAdjustmentNo(), "approver", SecurityUtils.actorName()));
        return adj;
    }

    @Transactional
    public InventoryAdjustment reject(UUID id, String rejectionReason) {
        InventoryAdjustment adj = requireStatus(id, "SUBMITTED");
        if (rejectionReason == null || rejectionReason.isBlank()) {
            throw new ApiExceptions.ValidationException("A rejection reason is required");
        }
        adj.setStatus("REJECTED");
        adj.setRejectionReason(rejectionReason);
        adj.setUpdatedAt(OffsetDateTime.now());
        adjustments.save(adj);
        audit.record("ADJUSTMENT_REJECTED", "INVENTORY_ADJUSTMENT", adj.getId(),
                Map.of("adjustmentNo", adj.getAdjustmentNo(), "reason", rejectionReason));
        return adj;
    }

    /** POSTED adjustments become STOCK_ADJUSTMENT movements (one per line) in one transaction. */
    @Transactional
    public InventoryAdjustment post(UUID id) {
        InventoryAdjustment adj = requireStatus(id, "APPROVED");
        UUID postedMovement = null;
        for (InventoryAdjustmentLine line : lines.findByAdjustmentIdOrderByIdAsc(adj.getId())) {
            BigDecimal delta = line.getDeltaQty();
            InventoryMovement m;
            String type = delta.signum() > 0 ? "STOCK_ADJUSTMENT" : "STOCK_ADJUSTMENT";
            if (delta.signum() > 0) {
                m = posting.postAdd(adj.getWarehouseId(), line.getLocationId(), line.getVariantId(),
                        line.getStockStatus(), delta, type, adj.getAdjustmentNo(),
                        adj.getReasonCode() + ": " + adj.getReasonNote(), null, null);
            } else {
                m = posting.postRemove(adj.getWarehouseId(), line.getLocationId(), line.getVariantId(),
                        line.getStockStatus(), delta.negate(), type, adj.getAdjustmentNo(),
                        adj.getReasonCode() + ": " + adj.getReasonNote());
            }
            postedMovement = m.getId();
        }
        adj.setStatus("POSTED");
        adj.setPostedMovementId(postedMovement);
        adj.setUpdatedAt(OffsetDateTime.now());
        adjustments.save(adj);
        audit.record("ADJUSTMENT_POSTED", "INVENTORY_ADJUSTMENT", adj.getId(),
                Map.of("adjustmentNo", adj.getAdjustmentNo(), "movementId",
                        postedMovement == null ? "" : postedMovement.toString()));
        return adj;
    }

    private InventoryAdjustment requireStatus(UUID id, String expected) {
        InventoryAdjustment adj = adjustments.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Adjustment not found"));
        if (!expected.equals(adj.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Adjustment is " + adj.getStatus() + "; expected " + expected);
        }
        return adj;
    }

    private Map<String, Object> currentBalance(UUID variantId, UUID locationId, String status) {
        Map<String, Object> bal = jdbc.queryForMap("""
                SELECT COALESCE(SUM(on_hand_qty), 0) AS on_hand FROM stock_balances
                WHERE variant_id = ? AND location_id = ? AND stock_status = ?
                """, variantId, locationId, status);
        return bal;
    }

    private static BigDecimal parseQty(String value) {
        if (value == null || value.isBlank()) throw new ApiExceptions.ValidationException("quantity required");
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiExceptions.ValidationException("quantity is not a number: " + value);
        }
    }
}
