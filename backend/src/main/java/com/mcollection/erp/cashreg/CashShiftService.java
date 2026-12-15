package com.mcollection.erp.cashreg;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.pos.PosSettings;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cash register shifts: open (cashier + register + opening float), operate
 * (cash sales/payments flow in from sales; CASH_IN/OUT/EXPENSE entries),
 * close (expected vs counted cash, variance, manager approval when the
 * difference exceeds the configured limit). Closed shifts are immutable.
 */
@Service
public class CashShiftService {

    private final CashShiftRepository shifts;
    private final CashMovementRepository movements;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public CashShiftService(CashShiftRepository shifts, CashMovementRepository movements,
                            PosQueryService posQueries, CompanyRepository companies,
                            IdempotencyService idempotency, AuditService audit, JdbcTemplate jdbc) {
        this.shifts = shifts;
        this.movements = movements;
        this.posQueries = posQueries;
        this.companies = companies;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    public record OpenRequest(UUID terminalId, BigDecimal openingCash, String openingNotes) {}
    public record MovementRequest(String type, BigDecimal amount, String reason) {}
    public record CloseRequest(BigDecimal countedCash, String closingNotes) {}
    public record MovementView(UUID id, String type, BigDecimal amount, String reason,
                               String createdByName, String createdAt) {}
    public record ShiftView(UUID id, UUID terminalId, String terminalCode, String cashierName,
                            String status, BigDecimal openingCash, String openingNotes,
                            String openedAt, BigDecimal expectedCash, BigDecimal countedCash,
                            BigDecimal cashVariance, BigDecimal cashSalesTotal, BigDecimal upiTotal,
                            BigDecimal cardTotal, BigDecimal refundTotal, BigDecimal cashInTotal,
                            BigDecimal cashOutTotal, BigDecimal expenseTotal,
                            String closingNotes, boolean approvalRequired,
                            String closedAt, long version, List<MovementView> movements) {}

    // ------------------------------------------------------------------- open

    @Transactional
    public ShiftView open(OpenRequest req) {
        SecurityUtils.requirePermission(Permissions.POS_OPEN_SHIFT);
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.requireUser();
        var terminal = posQueries.terminals().stream()
                .filter(t -> t.id().equals(req.terminalId()))
                .findFirst()
                .orElseThrow(() -> new ApiExceptions.ValidationException("Terminal not found"));
        Integer openCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM cash_register_shifts WHERE terminal_id = ?::uuid AND status = 'OPEN'
                """, Integer.class, req.terminalId());
        if (openCount != null && openCount > 0) {
            throw new ApiExceptions.ConflictException("This register already has an open shift");
        }
        CashShift s = new CashShift();
        s.setCompanyId(companyId);
        s.setTerminalId(req.terminalId());
        s.setCashierId(actor.userId());
        s.setStatus(CashShift.ST_OPEN);
        s.setOpeningCash(req.openingCash() == null ? BigDecimal.ZERO : req.openingCash());
        if (s.getOpeningCash().signum() < 0) {
            throw new ApiExceptions.ValidationException("Opening cash cannot be negative");
        }
        s.setOpeningNotes(req.openingNotes());
        s = shifts.save(s);
        audit.record("SHIFT_OPENED", "CASH_SHIFT", s.getId(),
                Map.of("terminal", terminal.code(), "openingCash", s.getOpeningCash()));
        return view(s.getId());
    }

    // ------------------------------------------------------------- movements

    @Transactional
    public ShiftView addMovement(UUID shiftId, MovementRequest req) {
        SecurityUtils.requirePermission(Permissions.POS_OPEN_SHIFT);
        CashShift s = requireOpen(shiftId);
        if (!List.of(CashMovement.T_CASH_IN, CashMovement.T_CASH_OUT, CashMovement.T_EXPENSE)
                .contains(req.type())) {
            throw new ApiExceptions.ValidationException("type must be CASH_IN, CASH_OUT or EXPENSE");
        }
        if (req.amount() == null || req.amount().signum() <= 0) {
            throw new ApiExceptions.ValidationException("amount must be positive");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new ApiExceptions.ValidationException("A reason is required for cash movements");
        }
        var actor = SecurityUtils.requireUser();
        CashMovement m = new CashMovement();
        m.setCompanyId(s.getCompanyId());
        m.setShiftId(shiftId);
        m.setType(req.type());
        m.setAmount(req.amount());
        m.setReason(req.reason());
        m.setCreatedBy(actor.userId());
        movements.save(m);
        audit.record("CASH_MOVEMENT_RECORDED", "CASH_MOVEMENT", m.getId(),
                Map.of("shiftId", shiftId.toString(), "type", req.type(), "amount", req.amount()));
        return view(shiftId);
    }

    // ------------------------------------------------------------------ close

    @Transactional
    public ShiftView close(UUID shiftId, CloseRequest req, String idemKey) {
        idempotency.claim("SHIFT_CLOSE", shiftId + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.POS_CLOSE_SHIFT);
        CashShift s = shifts.lockById(shiftId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Shift not found"));
        if (!s.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Shift not found");
        }
        if (!CashShift.ST_OPEN.equals(s.getStatus())) {
            throw new ApiExceptions.ConflictException("Shift is already closed");
        }
        if (req.countedCash() == null || req.countedCash().signum() < 0) {
            throw new ApiExceptions.ValidationException("Counted cash is required");
        }
        PosSettings cfg = posQueries.requireSettings(s.getCompanyId());
        Map<String, BigDecimal> totals = totalsFor(shiftId);
        BigDecimal expected = s.getOpeningCash()
                .add(totals.get("cashSales"))
                .subtract(totals.get("refunds"))
                .add(totals.get("cashIn"))
                .subtract(totals.get("cashOut"))
                .subtract(totals.get("expenses"));
        BigDecimal variance = req.countedCash().subtract(expected);
        boolean needsApproval = variance.abs().compareTo(cfg.getShiftVarianceApprovalLimit()) > 0;

        s.setExpectedCash(expected);
        s.setCountedCash(req.countedCash());
        s.setCashVariance(variance);
        s.setCashSalesTotal(totals.get("cashSales"));
        s.setUpiTotal(totals.get("upi"));
        s.setCardTotal(totals.get("card"));
        s.setRefundTotal(totals.get("refunds"));
        s.setClosingNotes(req.closingNotes());
        s.setApprovalRequired(needsApproval);
        if (needsApproval) {
            SecurityUtils.requirePermission(Permissions.POS_APPROVE_DISCOUNT); // managers/admins
            var actor = SecurityUtils.requireUser();
            s.setApprovedBy(actor.userId());
            s.setApprovedAt(OffsetDateTime.now());
        }
        s.setStatus(CashShift.ST_CLOSED);
        s.setClosedAt(OffsetDateTime.now());
        shifts.save(s);
        audit.record("SHIFT_CLOSED", "CASH_SHIFT", shiftId,
                Map.of("expectedCash", expected, "countedCash", req.countedCash(),
                        "variance", variance, "approvalRequired", needsApproval));
        return view(shiftId);
    }

    /** Aggregated collection totals for the shift (real payment data only). */
    private Map<String, BigDecimal> totalsFor(UUID shiftId) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        m.put("cashSales", q(shiftId, """
                SELECT COALESCE(SUM(p.amount), 0) FROM sale_payments p
                JOIN sales s ON s.id = p.sale_id
                WHERE s.shift_id = ?::uuid AND s.status = 'COMPLETED'
                  AND p.method = 'CASH' AND p.status IN ('PAID')
                """));
        m.put("upi", q(shiftId, """
                SELECT COALESCE(SUM(p.amount), 0) FROM sale_payments p
                JOIN sales s ON s.id = p.sale_id
                WHERE s.shift_id = ?::uuid AND s.status = 'COMPLETED'
                  AND p.method = 'UPI' AND p.status IN ('PAID','PENDING','REFUND_PROCESSING','REFUNDED')
                """));
        m.put("card", q(shiftId, """
                SELECT COALESCE(SUM(p.amount), 0) FROM sale_payments p
                JOIN sales s ON s.id = p.sale_id
                WHERE s.shift_id = ?::uuid AND s.status = 'COMPLETED'
                  AND p.method = 'CARD' AND p.status IN ('PAID','PENDING','REFUND_PROCESSING','REFUNDED')
                """));
        m.put("refunds", q(shiftId, """
                SELECT COALESCE(SUM(r.refund_amount), 0) FROM sales_returns r
                JOIN sales s ON s.id = r.sale_id
                WHERE s.shift_id = ?::uuid AND r.status = 'POSTED'
                  AND r.refund_method = 'CASH'
                """));
        m.put("cashIn", q(shiftId, """
                SELECT COALESCE(SUM(amount), 0) FROM cash_movements
                WHERE shift_id = ?::uuid AND type = 'CASH_IN'
                """));
        m.put("cashOut", q(shiftId, """
                SELECT COALESCE(SUM(amount), 0) FROM cash_movements
                WHERE shift_id = ?::uuid AND type = 'CASH_OUT'
                """));
        m.put("expenses", q(shiftId, """
                SELECT COALESCE(SUM(amount), 0) FROM cash_movements
                WHERE shift_id = ?::uuid AND type = 'EXPENSE'
                """));
        return m;
    }

    private BigDecimal q(UUID shiftId, String sql) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, shiftId);
        return v == null ? BigDecimal.ZERO : v;
    }

    // ------------------------------------------------------------------ reads

    public CashShift requireOpen(UUID shiftId) {
        CashShift s = require(shiftId);
        if (!CashShift.ST_OPEN.equals(s.getStatus())) {
            throw new ApiExceptions.ValidationException("Shift is " + s.getStatus());
        }
        return s;
    }

    public CashShift require(UUID shiftId) {
        UUID companyId = companies.requirePrimary().getId();
        return shifts.findByIdAndCompanyId(shiftId, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Shift not found"));
    }

    public org.springframework.data.domain.Page<CashShift> search(String status, UUID terminalId,
                                                                  UUID cashierId, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return shifts.search(companyId, status == null || status.isBlank() ? null : status,
                terminalId, cashierId, org.springframework.data.domain.PageRequest.of(page, Math.min(size, 100)));
    }

    public List<CashShift> openShifts() {
        UUID companyId = companies.requirePrimary().getId();
        return shifts.findByCompanyIdAndStatus(companyId, CashShift.ST_OPEN);
    }

    public ShiftView view(UUID id) {
        CashShift s = require(id);
        String terminalCode = jdbc.queryForObject(
                "SELECT code FROM pos_terminals WHERE id = ?", String.class, s.getTerminalId());
        String cashierName = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, s.getCashierId());
        Map<String, BigDecimal> totals = totalsFor(s.getId());
        List<MovementView> mv = new ArrayList<>();
        for (CashMovement m : movements.findByShiftIdOrderByCreatedAtAsc(id)) {
            String byName = jdbc.queryForObject(
                    "SELECT full_name FROM users WHERE id = ?", String.class, m.getCreatedBy());
            mv.add(new MovementView(m.getId(), m.getType(), m.getAmount(), m.getReason(),
                    byName, m.getCreatedAt().toString()));
        }
        ShiftView v = new ShiftView(s.getId(), s.getTerminalId(), terminalCode, cashierName,
                s.getStatus(), s.getOpeningCash(), s.getOpeningNotes(),
                s.getOpenedAt().toString(), s.getExpectedCash(), s.getCountedCash(),
                s.getCashVariance(), s.getCashSalesTotal(), s.getUpiTotal(), s.getCardTotal(),
                s.getRefundTotal(), totals.get("cashIn"), totals.get("cashOut"), totals.get("expenses"),
                s.getClosingNotes(), s.isApprovalRequired(),
                s.getClosedAt() == null ? null : s.getClosedAt().toString(),
                s.getVersion(), mv);
        return v;
    }
}
