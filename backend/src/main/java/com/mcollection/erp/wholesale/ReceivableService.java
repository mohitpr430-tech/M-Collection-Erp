package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Receivables: receipts (immutable after posting; REVERSED as correction),
 * allocation across invoices under the customer-row lock, outstanding,
 * aging (by due date) and statements. Pending money is never treated as
 * collected; allocation never exceeds either balance.
 */
@Service
public class ReceivableService {

    private final CustomerReceiptRepository receipts;
    private final CustomerPaymentAllocationRepository allocations;
    private final WholesaleInvoiceRepository invoices;
    private final CustomerRepository customers;
    private final CreditService credit;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.accounting.AccountingEventService accountingEvents;

    public ReceivableService(CustomerReceiptRepository receipts,
                             CustomerPaymentAllocationRepository allocations,
                             WholesaleInvoiceRepository invoices, CustomerRepository customers,
                             CreditService credit, CompanyRepository companies,
                             DocNumberService docNumbers, IdempotencyService idempotency,
                             AuditService audit, JdbcTemplate jdbc,
            com.mcollection.erp.accounting.AccountingEventService accountingEvents) {
        this.receipts = receipts;
        this.allocations = allocations;
        this.invoices = invoices;
        this.customers = customers;
        this.credit = credit;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
        this.jdbc = jdbc;
        this.accountingEvents = accountingEvents;
    }

    // ---------------------------------------------------------------- receipts

    @Transactional
    public WholesaleDtos.ReceiptView createReceipt(WholesaleDtos.ReceiptCreateRequest req, String idemKey) {
        idempotency.claim("RECEIPT_CREATE", (req.customerId() == null ? "" : req.customerId())
                + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.PAYMENT_COLLECTION_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (req.amount() == null || req.amount().signum() <= 0) {
            throw new ApiExceptions.ValidationException("Receipt amount must be positive");
        }
        if (!List.of("CASH", "UPI", "BANK_TRANSFER", "CARD", "CHEQUE", "OTHER").contains(req.method())) {
            throw new ApiExceptions.ValidationException("Invalid payment method");
        }
        if (!"CASH".equals(req.method())
                && (req.txnId() == null || req.txnId().isBlank())
                && (req.referenceNo() == null || req.referenceNo().isBlank())) {
            throw new ApiExceptions.ValidationException(
                    req.method() + " collections require a transaction/reference number — pending money is not verified money");
        }
        Customer customer = customers.findByIdAndCompanyId(req.customerId(), companyId)
                .orElseThrow(() -> new ApiExceptions.ValidationException("Customer not found"));
        var actor = SecurityUtils.requireUser();

        CustomerReceipt r = new CustomerReceipt();
        r.setCompanyId(companyId);
        r.setReceiptNo(docNumbers.next("RCP"));
        r.setCustomerId(customer.getId());
        r.setReceiptDate(req.receiptDate() != null ? req.receiptDate() : credit.today());
        r.setAmount(req.amount());
        r.setMethod(req.method());
        r.setReferenceNo(req.referenceNo());
        r.setTxnId(req.txnId());
        r.setStatus(CustomerReceipt.ST_PENDING);
        r.setNotes(req.notes());
        r.setRecordedBy(actor.userId());
        r = receipts.save(r);
        audit.record("PAYMENT_COLLECTION_RECORDED", "CUSTOMER_RECEIPT", r.getId(),
                Map.of("receiptNo", r.getReceiptNo(), "customerId", customer.getId().toString(),
                        "amount", r.getAmount(), "method", r.getMethod()));
        return receiptView(r);
    }

    /** Verify a pending receipt: PENDING → VERIFIED (or FAILED). */
    @Transactional
    public WholesaleDtos.ReceiptView verify(UUID id, boolean approve) {
        SecurityUtils.requirePermission(Permissions.PAYMENT_VERIFY);
        CustomerReceipt r = receipts.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Receipt not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Receipt not found");
        }
        if (!CustomerReceipt.ST_PENDING.equals(r.getStatus())) {
            throw new ApiExceptions.ConflictException("Receipt is " + r.getStatus() + " — only PENDING can be verified");
        }
        var actor = SecurityUtils.requireUser();
        r.setStatus(approve ? CustomerReceipt.ST_VERIFIED : CustomerReceipt.ST_FAILED);
        r.setVerifiedBy(actor.userId());
        r.setVerifiedAt(OffsetDateTime.now());
        receipts.save(r);
        audit.record(approve ? "PAYMENT_VERIFIED" : "PAYMENT_MARKED_FAILED", "CUSTOMER_RECEIPT", id,
                Map.of("receiptNo", r.getReceiptNo(), "amount", r.getAmount()));
        // Phase 7: verified money enters cash/bank as an unallocated customer advance
        if (approve) {
            accountingEvents.record("CUSTOMER_RECEIPT", r.getId(), "VERIFIED", Map.of(
                    "receiptNo", r.getReceiptNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "amount", r.getAmount().toPlainString(),
                    "method", r.getMethod() == null ? "BANK" : r.getMethod(),
                    "ref", r.getReceiptNo(),
                    "narration", "Customer receipt " + r.getReceiptNo() + " verified"));
        }
        return receiptView(r);
    }

    /**
     * Allocate a verified receipt across invoices. Customer-row lock serializes
     * concurrent allocations; Σ lines ≤ unallocated; each line ≤ invoice
     * outstanding. Receipt status becomes PARTIALLY/FULLY_ALLOCATED.
     */
    @Transactional
    public WholesaleDtos.ReceiptView allocate(UUID id, WholesaleDtos.AllocationRequest req, String idemKey) {
        idempotency.claim("RECEIPT_ALLOCATE", id + "|" + (idemKey == null ? "" : idemKey));
        SecurityUtils.requirePermission(Permissions.PAYMENT_ALLOCATE);
        CustomerReceipt r = receipts.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Receipt not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Receipt not found");
        }
        if (!List.of(CustomerReceipt.ST_VERIFIED, CustomerReceipt.ST_PARTIALLY_ALLOCATED,
                CustomerReceipt.ST_FULLY_ALLOCATED).contains(r.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Receipt is " + r.getStatus() + " — only verified money can be allocated");
        }
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ApiExceptions.ValidationException("At least one allocation line is required");
        }
        var actor = SecurityUtils.requireUser();
        // serialize credit/allocation math per customer
        Customer customer = customers.lockById(r.getCustomerId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));

        BigDecimal requested = BigDecimal.ZERO;
        for (WholesaleDtos.AllocationLine line : req.lines()) {
            requested = requested.add(line.amount() == null ? BigDecimal.ZERO : line.amount());
        }
        BigDecimal available = r.unallocatedAmount();
        if (requested.compareTo(available) > 0) {
            throw new ApiExceptions.ValidationException(
                    "Allocation total " + requested + " exceeds the unallocated receipt amount " + available);
        }
        for (WholesaleDtos.AllocationLine line : req.lines()) {
            if (line.amount() == null || line.amount().signum() <= 0) {
                throw new ApiExceptions.ValidationException("Allocation amounts must be positive");
            }
            WholesaleInvoice inv = invoices.lockById(line.invoiceId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Invoice not found"));
            if (!inv.getCustomerId().equals(r.getCustomerId())) {
                throw new ApiExceptions.ValidationException(
                        "Invoice " + inv.getInvoiceNo() + " belongs to a different customer");
            }
            if (!WholesaleInvoice.ST_COMPLETED.equals(inv.getStatus())) {
                throw new ApiExceptions.ValidationException("Invoice is cancelled — allocation not allowed");
            }
            BigDecimal outstanding = inv.outstanding();
            if (outstanding.signum() <= 0) {
                throw new ApiExceptions.ConflictException(
                        "Invoice " + inv.getInvoiceNo() + " has no outstanding balance");
            }
            if (line.amount().compareTo(outstanding) > 0) {
                throw new ApiExceptions.ValidationException(
                        "Allocation " + line.amount() + " exceeds invoice " + inv.getInvoiceNo()
                        + " outstanding " + outstanding);
            }
            CustomerPaymentAllocation a = new CustomerPaymentAllocation();
            a.setCompanyId(r.getCompanyId());
            a.setReceiptId(r.getId());
            a.setInvoiceId(inv.getId());
            a.setAmount(line.amount());
            a.setAllocatedBy(actor.userId());
            allocations.save(a);
            inv.setPaidTotal(inv.getPaidTotal().add(line.amount()));
            invoices.save(inv);
            audit.record("PAYMENT_ALLOCATED", "CUSTOMER_RECEIPT", r.getId(),
                    Map.of("receiptNo", r.getReceiptNo(), "invoiceNo", inv.getInvoiceNo(),
                            "amount", line.amount()));
        }
        r.setAllocatedAmount(r.getAllocatedAmount().add(requested));
        r.setStatus(r.unallocatedAmount().signum() == 0
                ? CustomerReceipt.ST_FULLY_ALLOCATED : CustomerReceipt.ST_PARTIALLY_ALLOCATED);
        receipts.save(r);
        audit.record("RECEIPT_ALLOCATION_POSTED", "CUSTOMER_RECEIPT", r.getId(),
                Map.of("receiptNo", r.getReceiptNo(), "allocated", r.getAllocatedAmount(),
                        "unallocated", r.unallocatedAmount(), "status", r.getStatus()));
        // Phase 7: allocated advances become accounts receivable
        if (r.getAllocatedAmount() != null && r.getAllocatedAmount().signum() > 0) {
            accountingEvents.record("CUSTOMER_RECEIPT", r.getId(), "ALLOCATED", Map.of(
                    "receiptNo", r.getReceiptNo(),
                    "docDate", java.time.LocalDate.now().toString(),
                    "allocated", r.getAllocatedAmount().toPlainString(),
                    "ref", r.getReceiptNo(),
                    "narration", "Receipt " + r.getReceiptNo() + " allocated to invoices"));
        }
        return receiptView(r);
    }

    /** Reverse a posted receipt: restore every allocated invoice balance atomically. */
    @Transactional
    public WholesaleDtos.ReceiptView reverse(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.PAYMENT_REVERSE);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A reversal reason is required");
        }
        CustomerReceipt r = receipts.lockById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Receipt not found"));
        if (!r.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Receipt not found");
        }
        if (List.of(CustomerReceipt.ST_PENDING, CustomerReceipt.ST_FAILED, CustomerReceipt.ST_REVERSED)
                .contains(r.getStatus())) {
            throw new ApiExceptions.ConflictException(
                    "Receipt is " + r.getStatus() + " — only posted receipts can be reversed");
        }
        var actor = SecurityUtils.requireUser();
        for (CustomerPaymentAllocation a : allocations.findByReceiptIdOrderByAllocatedAtAsc(r.getId())) {
            WholesaleInvoice inv = invoices.lockById(a.getInvoiceId())
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("Invoice not found"));
            inv.setPaidTotal(inv.getPaidTotal().subtract(a.getAmount()));
            invoices.save(inv);
        }
        r.setStatus(CustomerReceipt.ST_REVERSED);
        r.setReversedBy(actor.userId());
        r.setReversedAt(OffsetDateTime.now());
        r.setReversalReason(reason);
        receipts.save(r);
        audit.record("PAYMENT_REVERSED", "CUSTOMER_RECEIPT", r.getId(),
                Map.of("receiptNo", r.getReceiptNo(), "reason", reason,
                        "amount", r.getAmount(), "allocations", allocations.findByReceiptIdOrderByAllocatedAtAsc(r.getId()).size()));        // Phase 7: reverse the receipt's accounting (money out, advances/AR restored)
        java.math.BigDecimal allocatedRev = r.getAllocatedAmount() == null
                ? java.math.BigDecimal.ZERO : r.getAllocatedAmount();
        accountingEvents.record("CUSTOMER_RECEIPT", r.getId(), "REVERSED", Map.of(
                "receiptNo", r.getReceiptNo(),
                "docDate", java.time.LocalDate.now().toString(),
                "amount", r.getAmount().toPlainString(),
                "allocated", allocatedRev.toPlainString(),
                "method", r.getMethod() == null ? "BANK" : r.getMethod(),
                "ref", r.getReceiptNo(),
                "narration", "Receipt " + r.getReceiptNo() + " reversed: " + reason));
        return receiptView(r);
    }

    // ------------------------------------------------------------------ reads

    public CustomerReceipt requireReceipt(UUID id) {
        return receipts.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Receipt not found"));
    }

    public Page<CustomerReceipt> searchReceipts(String status, UUID customerId, int page, int size) {
        return receipts.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, customerId,
                PageRequest.of(page, Math.min(size, 100)));
    }

    public WholesaleDtos.ReceiptView receiptView(CustomerReceipt r) {
        String customerName = jdbc.queryForObject(
                "SELECT business_name FROM customers WHERE id = ?", String.class, r.getCustomerId());
        String recordedBy = jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getRecordedBy());
        String verifiedBy = r.getVerifiedBy() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getVerifiedBy());
        String reversedBy = r.getReversedBy() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, r.getReversedBy());
        List<WholesaleDtos.AllocationView> rows = new ArrayList<>();
        for (CustomerPaymentAllocation a : allocations.findByReceiptIdOrderByAllocatedAtAsc(r.getId())) {
            String invoiceNo = jdbc.queryForObject(
                    "SELECT invoice_no FROM wholesale_invoices WHERE id = ?", String.class, a.getInvoiceId());
            String byName = jdbc.queryForObject(
                    "SELECT full_name FROM users WHERE id = ?", String.class, a.getAllocatedBy());
            rows.add(new WholesaleDtos.AllocationView(a.getId(), a.getInvoiceId(), invoiceNo,
                    a.getAmount(), byName, a.getAllocatedAt().toString()));
        }
        return new WholesaleDtos.ReceiptView(r.getId(), r.getReceiptNo(), r.getCustomerId(), customerName,
                r.getReceiptDate(), r.getAmount(), r.getMethod(), r.getReferenceNo(), r.getTxnId(),
                r.getStatus(), r.getAllocatedAmount(), r.unallocatedAmount(), r.getNotes(),
                recordedBy, verifiedBy, r.getVerifiedAt() == null ? null : r.getVerifiedAt().toString(),
                reversedBy, r.getReversedAt() == null ? null : r.getReversedAt().toString(),
                r.getReversalReason(), rows);
    }

    /** Customer outstanding dashboard: invoices with aging + credit summary. */
    @Transactional(readOnly = true)
    public WholesaleDtos.OutstandingView outstanding(UUID customerId) {
        Customer c = customers.findByIdAndCompanyId(customerId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));
        CreditService.Exposure e = credit.compute(customerId);
        LocalDate today = credit.today();
        List<WholesaleDtos.OutstandingInvoiceRow> rows = new ArrayList<>();
        BigDecimal currentDue = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        String oldest = null;
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT id::text AS id, invoice_no, invoice_date::text AS invoice_date,
                       due_date::text AS due_date, grand_total, paid_total, credit_note_total,
                       (grand_total - paid_total - credit_note_total) AS outstanding
                FROM wholesale_invoices
                WHERE customer_id = ?::uuid AND status = 'COMPLETED'
                  AND (grand_total - paid_total - credit_note_total) > 0
                ORDER BY COALESCE(due_date, invoice_date)
                """, customerId)) {
            BigDecimal outstanding = (BigDecimal) row.get("outstanding");
            LocalDate dueDate = row.get("due_date") == null ? null : LocalDate.parse((String) row.get("due_date"));
            String bucket = CreditMath.agingBucket(dueDate, today, outstanding);
            if ("NOT_DUE".equals(bucket)) currentDue = currentDue.add(outstanding);
            else if (!"SETTLED".equals(bucket)) overdue = overdue.add(outstanding);
            if (oldest == null) oldest = (String) row.get("invoice_no");
            rows.add(new WholesaleDtos.OutstandingInvoiceRow(
                    UUID.fromString((String) row.get("id")),
                    (String) row.get("invoice_no"),
                    LocalDate.parse((String) row.get("invoice_date")),
                    dueDate,
                    (BigDecimal) row.get("grand_total"),
                    (BigDecimal) row.get("paid_total"),
                    (BigDecimal) row.get("credit_note_total"),
                    outstanding, bucket));
        }
        return new WholesaleDtos.OutstandingView(c.getId(), c.getCode(), c.getBusinessName(),
                c.getCreditLimit(), c.getCreditStatus(),
                e.invoiceOutstanding(), currentDue, overdue,
                CreditMath.availableCredit(c.getCreditLimit(), e.totalExposure()),
                e.unallocatedAdvances(), e.lastPaymentDate(), oldest, rows);
    }

    /** Statement from real documents; opening balances are not migrated (stated, not invented). */
    @Transactional(readOnly = true)
    public WholesaleDtos.StatementView statement(UUID customerId) {
        Customer c = customers.findByIdAndCompanyId(customerId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));
        UUID companyId = c.getCompanyId();
        record Txn(String date, String type, String ref, String desc, BigDecimal debit, BigDecimal credit) {}
        List<Txn> txns = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT invoice_date::text AS d, invoice_no, grand_total
                FROM wholesale_invoices
                WHERE customer_id = ?::uuid AND company_id = ?::uuid AND status = 'COMPLETED'
                ORDER BY invoice_date, created_at
                """, customerId, companyId)) {
            txns.add(new Txn((String) row.get("d"), "INVOICE", (String) row.get("invoice_no"),
                    "Wholesale invoice", (BigDecimal) row.get("grand_total"), BigDecimal.ZERO));
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.receipt_date::text AS d, r.receipt_no, r.method, r.amount,
                       COALESCE(SUM(a.amount), 0) AS allocated
                FROM customer_receipts r
                LEFT JOIN customer_payment_allocations a ON a.receipt_id = r.id
                WHERE r.customer_id = ?::uuid AND r.company_id = ?::uuid
                  AND r.status IN ('VERIFIED','PARTIALLY_ALLOCATED','FULLY_ALLOCATED')
                GROUP BY r.id, r.receipt_date, r.receipt_no, r.method, r.amount
                ORDER BY r.receipt_date, r.created_at
                """, customerId, companyId)) {
            BigDecimal amount = (BigDecimal) row.get("amount");
            BigDecimal allocated = (BigDecimal) row.get("allocated");
            txns.add(new Txn((String) row.get("d"), "RECEIPT", (String) row.get("receipt_no"),
                    "Payment " + row.get("method") + " (allocated " + allocated + ")",
                    BigDecimal.ZERO, amount));
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT cn.issued_at::date::text AS d, cn.credit_no, cn.amount, cn.reason
                FROM wholesale_credit_notes cn
                WHERE cn.customer_id = ?::uuid AND cn.company_id = ?::uuid AND cn.status = 'APPLIED'
                ORDER BY cn.issued_at
                """, customerId, companyId)) {
            txns.add(new Txn((String) row.get("d"), "CREDIT_NOTE", (String) row.get("credit_no"),
                    "Credit note" + (row.get("reason") == null ? "" : " — " + row.get("reason")),
                    BigDecimal.ZERO, (BigDecimal) row.get("amount")));
        }
        txns.sort((a, b) -> a.date().compareTo(b.date()));
        List<WholesaleDtos.StatementRow> rows = new ArrayList<>();
        BigDecimal balance = BigDecimal.ZERO;
        for (Txn t : txns) {
            balance = balance.add(t.debit()).subtract(t.credit()).setScale(4, java.math.RoundingMode.HALF_UP);
            rows.add(new WholesaleDtos.StatementRow(t.date(), t.type(), t.ref(), t.desc(),
                    t.debit(), t.credit(), balance));
        }
        return new WholesaleDtos.StatementView(c.getId(), c.getCode(), c.getBusinessName(),
                "Opening balance not migrated — statement runs from ERP go-live records",
                balance, rows);
    }

    public WholesaleDtos.CustomerListRow customerRow(Customer c) {
        String categoryName = jdbc.queryForObject(
                "SELECT name FROM customer_categories WHERE id = ?", String.class, c.getCategoryId());
        String salespersonName = c.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, c.getSalespersonId());
        return new WholesaleDtos.CustomerListRow(c.getId(), c.getCode(), c.getBusinessName(), c.getMobile(),
                categoryName, c.getStatus(), c.getCreditStatus(), c.getCreditLimit(), salespersonName);
    }
}
