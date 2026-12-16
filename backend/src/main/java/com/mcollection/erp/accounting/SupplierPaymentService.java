package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Supplier payments (completes the Phase 3 payable foundation): appends the
 * signed supplier_balance_transactions ledger and enqueues the accounting
 * event (Dr AP / Cr cash-bank). No second payable balance is maintained.
 */
@Service
public class SupplierPaymentService {

    private final AccountingEventService events;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public SupplierPaymentService(AccountingEventService events,
                                  CompanyRepository companies, JdbcTemplate jdbc) {
        this.events = events;
        this.companies = companies;
        this.jdbc = jdbc;
    }

    @Transactional
    public Map<String, Object> record(UUID supplierId, BigDecimal amount, String method,
                                      LocalDate date, String reference, String notes) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_POST); // payment authority (documented)
        if (amount.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Payment amount must be positive");
        }
        if (!"CASH".equalsIgnoreCase(method) && !"BANK".equalsIgnoreCase(method)
                && !"UPI".equalsIgnoreCase(method)) {
            throw new ApiExceptions.ValidationException("method must be CASH, BANK or UPI");
        }
        UUID companyId = companies.requirePrimary().getId();
        UUID paymentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO supplier_balance_transactions
                    (company_id, supplier_id, txn_type, amount, reference_type, reference_id,
                     txn_date, notes, created_by)
                VALUES (?, ?, 'PAYMENT', ?, 'SUPPLIER_PAYMENT', ?, ?, ?, ?)
                """, companyId, supplierId, amount.negate(), paymentId,
                date == null ? LocalDate.now() : date,
                (reference == null ? "" : reference + " ") + (notes == null ? "" : notes),
                SecurityUtils.currentUser().userId());
        events.record("SUPPLIER_PAYMENT", paymentId, "RECORDED",
                Map.of("ref", String.valueOf(reference), "supplierId", supplierId.toString(),
                        "docDate", (date == null ? LocalDate.now() : date).toString(),
                        "amount", amount.toPlainString(), "method", method.toUpperCase(),
                        "narration", "Supplier payment " + (reference == null ? "" : reference)
                                + (notes == null ? "" : " — " + notes)));
        return Map.of("paymentId", paymentId, "amount", amount, "method", method.toUpperCase(),
                "queued", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> supplierOutstanding() {
        return Map.of("rows", jdbc.queryForList("""
                SELECT s.id::text, s.code, s.name,
                       COALESCE(SUM(t.amount), 0) AS balance
                FROM suppliers s
                LEFT JOIN supplier_balance_transactions t ON t.supplier_id = s.id
                WHERE s.company_id = ?::uuid
                GROUP BY s.id, s.code, s.name
                ORDER BY s.code
                """, companies.requirePrimary().getId()));
    }
}
