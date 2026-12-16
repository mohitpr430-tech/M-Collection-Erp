package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Operating expenses: DRAFT → PENDING_APPROVAL → APPROVED → POSTED (voucher
 * posted synchronously — module-native accounting) → PAID. Drafts never touch
 * the GL; posted expenses are immutable; approval and posting are RBAC-separated.
 */
@Service
public class ExpenseService {

    private final ExpenseRecordRepository expenses;
    private final ChartOfAccountRepository accounts;
    private final BankService banks;
    private final JournalService journals;
    private final FinanceSettingsService settings;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final AuditService audit;

    public ExpenseService(ExpenseRecordRepository expenses, ChartOfAccountRepository accounts,
                          BankService banks, JournalService journals, FinanceSettingsService settings,
                          CompanyRepository companies, DocNumberService docNumbers, AuditService audit) {
        this.expenses = expenses;
        this.accounts = accounts;
        this.banks = banks;
        this.journals = journals;
        this.settings = settings;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.audit = audit;
    }

    @Transactional
    public ExpenseRecord create(String category, UUID accountId, String payee, BigDecimal amount,
                                String paymentMode, UUID bankAccountId, LocalDate expenseDate,
                                LocalDate dueDate, String referenceNo, String description) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (amount == null || amount.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Amount must be positive");
        }
        ChartOfAccount acc = accounts.findById(accountId)
                .filter(a -> a.getCompanyId().equals(companyId))
                .orElseThrow(() -> new ApiExceptions.ValidationException("Expense account not found"));
        if (!ChartOfAccount.T_EXPENSE.equals(acc.getAccountType()) || acc.isGroup()) {
            throw new ApiExceptions.ValidationException("Account must be a posting EXPENSE account");
        }
        String mode = paymentMode == null ? "CREDIT" : paymentMode;
        if (!List.of("CASH", "BANK", "CREDIT").contains(mode)) {
            throw new ApiExceptions.ValidationException("paymentMode must be CASH, BANK or CREDIT");
        }
        if (("CASH".equals(mode) || "BANK".equals(mode)) && bankAccountId == null) {
            throw new ApiExceptions.ValidationException("paymentMode " + mode + " requires a cash/bank account");
        }
        ExpenseRecord e = new ExpenseRecord();
        e.setCompanyId(companyId);
        e.setExpenseNo(docNumbers.next(JournalVoucher.T_EX));
        e.setCategory(category);
        e.setAccountId(accountId);
        e.setPayee(payee);
        e.setAmount(amount);
        e.setPaymentMode(mode);
        e.setBankAccountId(bankAccountId);
        e.setExpenseDate(expenseDate == null ? LocalDate.now() : expenseDate);
        e.setDueDate(dueDate);
        e.setReferenceNo(referenceNo);
        e.setDescription(description);
        e.setCreatedBy(SecurityUtils.currentUser().userId());
        return expenses.save(e);
    }

    @Transactional(readOnly = true)
    public Page<ExpenseRecord> search(String status, String q, int page, int size) {
        return expenses.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status,
                q == null || q.isBlank() ? null : q, PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional(readOnly = true)
    public ExpenseRecord require(UUID id) {
        return expenses.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Expense not found"));
    }

    @Transactional
    public ExpenseRecord submit(UUID id) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_CREATE);
        ExpenseRecord e = require(id);
        if (!ExpenseRecord.ST_DRAFT.equals(e.getStatus()) && !ExpenseRecord.ST_REJECTED.equals(e.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT/REJECTED expenses can be submitted");
        }
        e.setStatus(ExpenseRecord.ST_PENDING);
        return e;
    }

    @Transactional
    public ExpenseRecord approve(UUID id) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_APPROVE);
        ExpenseRecord e = require(id);
        if (!ExpenseRecord.ST_PENDING.equals(e.getStatus())) {
            throw new ApiExceptions.ValidationException("Only PENDING_APPROVAL expenses can be approved");
        }
        if (e.getCreatedBy() != null && e.getCreatedBy().equals(SecurityUtils.currentUser().userId())) {
            throw new ApiExceptions.ForbiddenException("Separation of duties: creator cannot approve");
        }
        e.setStatus(ExpenseRecord.ST_APPROVED);
        e.setApprovedBy(SecurityUtils.currentUser().userId());
        audit.record("EXPENSE_APPROVED", "EXPENSE_RECORD", id, Map.of("expenseNo", e.getExpenseNo()));
        return e;
    }

    @Transactional
    public ExpenseRecord reject(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_APPROVE);
        ExpenseRecord e = require(id);
        if (!ExpenseRecord.ST_PENDING.equals(e.getStatus())) {
            throw new ApiExceptions.ValidationException("Only PENDING_APPROVAL expenses can be rejected");
        }
        e.setStatus(ExpenseRecord.ST_REJECTED);
        e.setDescription((e.getDescription() == null ? "" : e.getDescription() + " | ")
                + "Rejected: " + (reason == null ? "" : reason));
        return e;
    }

    /** Post an approved expense: Dr expense account; Cr cash/bank (paid now) or AP (on credit). */
    @Transactional
    public Map<String, Object> post(UUID id, String idemKey) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_POST);
        ExpenseRecord e = require(id);
        if (List.of(ExpenseRecord.ST_POSTED, ExpenseRecord.ST_PAID,
                ExpenseRecord.ST_PARTIALLY_PAID).contains(e.getStatus())) {
            throw new ApiExceptions.ConflictException("Expense already posted");
        }
        if (!ExpenseRecord.ST_APPROVED.equals(e.getStatus())) {
            throw new ApiExceptions.ValidationException("Only APPROVED expenses can be posted");
        }
        UUID creditAccountId;
        if ("CASH".equals(e.getPaymentMode()) || "BANK".equals(e.getPaymentMode())) {
            creditAccountId = banks.require(e.getBankAccountId()).getGlAccountId();
        } else {
            creditAccountId = accounts.findByCompanyIdAndCode(companies.requirePrimary().getId(),
                    settings.require().getDefaultApAccount())
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("AP account missing")).getId();
        }
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_PV, e.getExpenseDate(),
                e.getReferenceNo(),
                "Expense " + e.getExpenseNo() + (e.getPayee() == null ? "" : " — " + e.getPayee())
                        + (e.getDescription() == null ? "" : " — " + e.getDescription()),
                "EXPENSE", e.getId(),
                List.of(new JournalService.LineInput(e.getAccountId(), null, e.getAmount(),
                                BigDecimal.ZERO, e.getCategory()),
                        new JournalService.LineInput(creditAccountId, null, BigDecimal.ZERO,
                                e.getAmount(), e.getPaymentMode())));
        journals.postInternal(v, SecurityUtils.currentUser().userId());
        e.setStatus(ExpenseRecord.ST_POSTED);
        e.setVoucherId(v.getId());
        e.setPostedBy(SecurityUtils.currentUser().userId());
        audit.record("EXPENSE_POSTED", "EXPENSE_RECORD", id,
                Map.of("expenseNo", e.getExpenseNo(), "voucherNo", v.getVoucherNo(),
                        "amount", e.getAmount()));
        return Map.of("expenseId", id, "voucherNo", v.getVoucherNo(), "voucherId", v.getId(),
                "status", e.getStatus());
    }

    /** Pay a posted CREDIT expense: Dr AP; Cr cash/bank. Status → PAID. */
    @Transactional
    public Map<String, Object> pay(UUID id, UUID bankAccountId, String idemKey) {
        SecurityUtils.requirePermission(Permissions.EXPENSE_POST);
        ExpenseRecord e = require(id);
        if (!ExpenseRecord.ST_POSTED.equals(e.getStatus())) {
            throw new ApiExceptions.ValidationException("Only POSTED expenses can be paid");
        }
        UUID creditAccountId = banks.require(bankAccountId).getGlAccountId();
        UUID apAccountId = accounts.findByCompanyIdAndCode(companies.requirePrimary().getId(),
                settings.require().getDefaultApAccount())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("AP account missing")).getId();
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_PV, LocalDate.now(),
                e.getExpenseNo(), "Expense payment " + e.getExpenseNo(),
                "EXPENSE_PAID", e.getId(),
                List.of(new JournalService.LineInput(apAccountId, null, e.getAmount(),
                                BigDecimal.ZERO, "Expense payable settled"),
                        new JournalService.LineInput(creditAccountId, null, BigDecimal.ZERO,
                                e.getAmount(), "Expense paid")));
        journals.postInternal(v, SecurityUtils.currentUser().userId());
        e.setStatus(ExpenseRecord.ST_PAID);
        audit.record("EXPENSE_PAID", "EXPENSE_RECORD", id,
                Map.of("expenseNo", e.getExpenseNo(), "voucherNo", v.getVoucherNo()));
        return Map.of("voucherNo", v.getVoucherNo(), "voucherId", v.getId(), "status", e.getStatus());
    }
}
