package com.mcollection.erp.payable;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.supplier.SupplierService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Supplier payable FOUNDATION: invoice reference records + signed balance
 * transactions. Deliberately NOT a settlement engine — no payments, no aging,
 * no auto-reconciliation (Phase 7). Records here are reconciliation-ready.
 */
@Service
public class PayableService {

    private final SupplierInvoiceReferenceRepository invoices;
    private final SupplierService suppliers;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public PayableService(SupplierInvoiceReferenceRepository invoices, SupplierService suppliers,
                          CompanyRepository companies, AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.invoices = invoices;
        this.suppliers = suppliers;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
    }

    @Transactional
    public SupplierInvoiceReference createInvoice(SupplierInvoiceReference inv) {
        suppliers.requireSupplier(inv.getSupplierId());
        UUID companyId = companies.requirePrimary().getId();
        inv.setCompanyId(companyId);
        if (inv.getInvoiceAmount() == null || inv.getInvoiceAmount().signum() <= 0) {
            throw new ApiExceptions.ValidationException("invoiceAmount must be positive");
        }
        BigDecimal adv = inv.getAdvanceAmount() == null ? BigDecimal.ZERO : inv.getAdvanceAmount();
        BigDecimal cn = inv.getCreditNoteAmount() == null ? BigDecimal.ZERO : inv.getCreditNoteAmount();
        if (adv.signum() < 0 || cn.signum() < 0) {
            throw new ApiExceptions.ValidationException("advance/credit-note amounts cannot be negative");
        }
        if (adv.add(cn).compareTo(inv.getInvoiceAmount()) > 0) {
            throw new ApiExceptions.ValidationException(
                    "advance + credit notes cannot exceed the invoice amount");
        }
        inv.setAdvanceAmount(adv);
        inv.setCreditNoteAmount(cn);
        inv.setCreatedBy(SecurityUtils.requireUser().userId());
        inv = invoices.save(inv);

        // signed balance entry: invoice increases what we owe
        jdbc.update("""
                INSERT INTO supplier_balance_transactions
                    (company_id, supplier_id, txn_type, amount, reference_type, reference_id, txn_date, notes, created_by)
                VALUES (?, ?, 'INVOICE', ?, 'SUPPLIER_INVOICE', ?, CURRENT_DATE, ?, ?)
                """, companyId, inv.getSupplierId(), inv.getInvoiceAmount(), inv.getId(),
                "Invoice " + inv.getInvoiceNo(), SecurityUtils.requireUser().userId());
        audit.record("SUPPLIER_INVOICE_RECORDED", "SUPPLIER_INVOICE", inv.getId(),
                Map.of("invoiceNo", inv.getInvoiceNo(), "amount", inv.getInvoiceAmount(),
                        "supplierId", inv.getSupplierId().toString()));
        // Phase 7: GRN-clearing moves to accounts payable (invoice received)
        accountingEvents.record("SUPPLIER_INVOICE", inv.getId(), "RECORDED", Map.of(
                "invoiceNo", inv.getInvoiceNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "amount", inv.getInvoiceAmount().toPlainString(),
                "inputCgst", (inv.getInputCgst() == null ? BigDecimal.ZERO : inv.getInputCgst()).toPlainString(),
                "inputSgst", (inv.getInputSgst() == null ? BigDecimal.ZERO : inv.getInputSgst()).toPlainString(),
                "inputIgst", (inv.getInputIgst() == null ? BigDecimal.ZERO : inv.getInputIgst()).toPlainString(),
                "supplierId", inv.getSupplierId().toString(),
                "ref", inv.getInvoiceNo(),
                "narration", "Supplier invoice " + inv.getInvoiceNo()));
        return inv;
    }

    @Transactional
    public SupplierInvoiceReference voidInvoice(UUID id, String reason) {
        SupplierInvoiceReference inv = require(id);
        if (!List.of(SupplierInvoiceReference.ST_OPEN, SupplierInvoiceReference.ST_PART_PAID)
                .contains(inv.getStatus())) {
            throw new ApiExceptions.ValidationException("Only OPEN/PART_PAID invoices can be voided");
        }
        inv.setStatus(SupplierInvoiceReference.ST_VOID);
        invoices.save(inv);
        // reverse the balance entry (append-only ledger → compensating row)
        jdbc.update("""
                INSERT INTO supplier_balance_transactions
                    (company_id, supplier_id, txn_type, amount, reference_type, reference_id, txn_date, notes, created_by)
                VALUES (?, ?, 'ADJUSTMENT', ?, 'SUPPLIER_INVOICE_VOID', ?, CURRENT_DATE, ?, ?)
                """, inv.getCompanyId(), inv.getSupplierId(), inv.getInvoiceAmount().negate(),
                inv.getId(), "Void invoice " + inv.getInvoiceNo() + ": " + reason,
                SecurityUtils.requireUser().userId());
        audit.record("SUPPLIER_INVOICE_VOIDED", "SUPPLIER_INVOICE", id,
                Map.of("invoiceNo", inv.getInvoiceNo(), "reason", reason == null ? "" : reason));
        // Phase 7: reverse the invoice's AP posting (compensating voucher)
        accountingEvents.record("SUPPLIER_INVOICE", inv.getId(), "VOIDED", Map.of(
                "invoiceNo", inv.getInvoiceNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "amount", inv.getInvoiceAmount().toPlainString(),
                "supplierId", inv.getSupplierId().toString(),
                "ref", inv.getInvoiceNo(),
                "narration", "Supplier invoice voided: " + (reason == null ? "" : reason)));
        return inv;
    }

    public Page<SupplierInvoiceReference> search(UUID supplierId, String status, UUID poId,
                                                 int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return invoices.search(companyId, supplierId,
                status == null || status.isBlank() ? null : status, poId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    public SupplierInvoiceReference require(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        SupplierInvoiceReference inv = invoices.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));
        if (!inv.getCompanyId().equals(companyId)) {
            throw new ApiExceptions.NotFoundException("Invoice not found");
        }
        return inv;
    }

    /** Signed balance ledger for one supplier (append-only; reconciles to outstanding). */
    public List<Map<String, Object>> balanceTransactions(UUID supplierId, int limit) {
        suppliers.requireSupplier(supplierId);
        return jdbc.queryForList("""
                SELECT id::text, txn_type, amount, reference_type, reference_id::text AS reference_id,
                       txn_date::date AS txn_date, notes, created_at
                FROM supplier_balance_transactions WHERE supplier_id = ?
                ORDER BY created_at DESC, id LIMIT ?
                """, supplierId, Math.min(limit, 200));
    }
}
