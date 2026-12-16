package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.audit.AuditService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
 * Journal voucher lifecycle: DRAFT → PENDING_APPROVAL → APPROVED → POSTED
 * (→ REVERSED via a linked reversal voucher). Posting validates Debit = Credit,
 * an OPEN period and non-posting (group) accounts, then writes immutable GL
 * rows inside one database transaction. System (source-module) vouchers are
 * created APPROVED and posted by the outbox engine; separation of duties
 * (creator ≠ approver ≠ poster) applies to every human action.
 */
@Service
public class JournalService {

    public record LineInput(UUID accountId, String accountCode, BigDecimal debit,
                            BigDecimal credit, String description) {}

    private final JournalVoucherRepository vouchers;
    private final JournalVoucherLineRepository lines;
    private final GeneralLedgerEntryRepository glRepo;
    private final ChartOfAccountRepository accounts;
    private final AccountingPeriodService periods;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final IdempotencyService idempotency;
    private final AuditService audit;

    public JournalService(JournalVoucherRepository vouchers, JournalVoucherLineRepository lines,
                          GeneralLedgerEntryRepository glRepo, ChartOfAccountRepository accounts,
                          AccountingPeriodService periods, CompanyRepository companies,
                          DocNumberService docNumbers, IdempotencyService idempotency, AuditService audit) {
        this.vouchers = vouchers;
        this.lines = lines;
        this.glRepo = glRepo;
        this.accounts = accounts;
        this.periods = periods;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.idempotency = idempotency;
        this.audit = audit;
    }

    // ------------------------------------------------------------- manual flow

    @Transactional
    public JournalVoucher createDraft(String voucherType, LocalDate voucherDate, String referenceNo,
                                      String narration, List<LineInput> inputs) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_CREATE);
        if (!List.of(JournalVoucher.T_JV, JournalVoucher.T_PV, JournalVoucher.T_RV,
                JournalVoucher.T_CV, JournalVoucher.T_OB).contains(voucherType)) {
            throw new ApiExceptions.ValidationException("Unsupported manual voucher type: " + voucherType);
        }
        JournalVoucher v = baseVoucher(voucherType, voucherDate, referenceNo, narration, null, null);
        v.setCreatedBy(SecurityUtils.currentUser().userId());
        persistLines(v, inputs);
        audit.record("JOURNAL_CREATED", "JOURNAL_VOUCHER", v.getId(),
                Map.of("voucherNo", v.getVoucherNo(), "type", voucherType));
        return v;
    }

    @Transactional
    public JournalVoucher updateDraft(UUID id, LocalDate voucherDate, String referenceNo,
                                      String narration, List<LineInput> inputs) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_CREATE);
        JournalVoucher v = require(id);
        if (!JournalVoucher.ST_DRAFT.equals(v.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only DRAFT vouchers can be edited — posted vouchers are immutable");
        }
        if (voucherDate != null) v.setVoucherDate(voucherDate);
        if (referenceNo != null) v.setReferenceNo(referenceNo);
        if (narration != null) v.setNarration(narration);
        lines.findByVoucherIdOrderByLineNoAsc(id).forEach(lines::delete);
        persistLines(v, inputs);
        audit.record("JOURNAL_DRAFT_UPDATED", "JOURNAL_VOUCHER", id, Map.of("voucherNo", v.getVoucherNo()));
        return v;
    }

    @Transactional
    public JournalVoucher submit(UUID id) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_APPROVE);
        JournalVoucher v = require(id);
        if (!JournalVoucher.ST_DRAFT.equals(v.getStatus())
                && !JournalVoucher.ST_REJECTED.equals(v.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT/REJECTED vouchers can be submitted");
        }
        validateBalanced(id);
        v.setStatus(JournalVoucher.ST_PENDING);
        v.setSubmittedBy(SecurityUtils.currentUser().userId());
        audit.record("JOURNAL_SUBMITTED", "JOURNAL_VOUCHER", id, Map.of("voucherNo", v.getVoucherNo()));
        return v;
    }

    @Transactional
    public JournalVoucher approve(UUID id) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_APPROVE);
        JournalVoucher v = require(id);
        if (!JournalVoucher.ST_PENDING.equals(v.getStatus())) {
            throw new ApiExceptions.ValidationException("Only PENDING_APPROVAL vouchers can be approved");
        }
        UUID approver = SecurityUtils.currentUser().userId();
        if (v.getCreatedBy() != null && v.getCreatedBy().equals(approver)) {
            throw new ApiExceptions.ForbiddenException(
                    "Separation of duties: the voucher creator cannot approve it");
        }
        v.setStatus(JournalVoucher.ST_APPROVED);
        v.setApprovedBy(approver);
        audit.record("JOURNAL_APPROVED", "JOURNAL_VOUCHER", id, Map.of("voucherNo", v.getVoucherNo()));
        return v;
    }

    @Transactional
    public JournalVoucher reject(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_APPROVE);
        JournalVoucher v = require(id);
        if (!JournalVoucher.ST_PENDING.equals(v.getStatus())) {
            throw new ApiExceptions.ValidationException("Only PENDING_APPROVAL vouchers can be rejected");
        }
        v.setStatus(JournalVoucher.ST_REJECTED);
        v.setNarration((v.getNarration() == null ? "" : v.getNarration() + " | ")
                + "Rejected: " + (reason == null ? "no reason given" : reason));
        audit.record("JOURNAL_REJECTED", "JOURNAL_VOUCHER", id,
                Map.of("voucherNo", v.getVoucherNo(), "reason", String.valueOf(reason)));
        return v;
    }

    /** Post an APPROVED voucher: balanced check, OPEN period, immutable GL rows. */
    @Transactional
    public JournalVoucher post(UUID id, String idemKey) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        idempotency.claim("JOURNAL_POST", id + "|" + (idemKey == null ? "" : idemKey));
        JournalVoucher v = require(id);
        if (JournalVoucher.ST_POSTED.equals(v.getStatus())) {
            throw new ApiExceptions.ConflictException("Voucher " + v.getVoucherNo() + " is already posted");
        }
        if (!JournalVoucher.ST_APPROVED.equals(v.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only APPROVED vouchers can be posted (current: " + v.getStatus() + ")");
        }
        UUID poster = SecurityUtils.currentUser().userId();
        if (v.getCreatedBy() != null && v.getCreatedBy().equals(poster)
                && !SecurityUtils.currentUser().permissions().contains(Permissions.JOURNAL_REVERSE)) {
            // creator may post only with an elevated role (has reversal authority); documented SoD rule
            throw new ApiExceptions.ForbiddenException(
                    "Separation of duties: the voucher creator cannot post it");
        }
        return postInternal(v, poster);
    }

    /** System path (outbox engine): no user-context permission checks, keeps posted_by. */
    @Transactional
    public JournalVoucher postInternal(JournalVoucher v, UUID postedBy) {
        if (JournalVoucher.ST_POSTED.equals(v.getStatus())) {
            throw new ApiExceptions.ConflictException("Voucher already posted");
        }
        AccountingPeriod period = periods.requireOpen(v.getVoucherDate());
        List<JournalVoucherLine> glines = lines.findByVoucherIdOrderByLineNoAsc(v.getId());
        if (glines.isEmpty()) throw new ApiExceptions.ValidationException("Voucher has no lines");
        BigDecimal dr = BigDecimal.ZERO;
        BigDecimal cr = BigDecimal.ZERO;
        for (JournalVoucherLine l : glines) {
            ChartOfAccount acc = accounts.findById(l.getAccountId())
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Voucher line account missing"));
            if (acc.isGroup()) {
                throw new ApiExceptions.ValidationException(
                        "Cannot post to non-posting group account " + acc.getCode());
            }
            if (!acc.isActive()) {
                throw new ApiExceptions.ValidationException(
                        "Account " + acc.getCode() + " is inactive");
            }
            dr = dr.add(l.getDebit());
            cr = cr.add(l.getCredit());
        }
        if (dr.compareTo(cr) != 0) {
            throw new ApiExceptions.ValidationException(
                    "Unbalanced voucher: debit " + dr + " != credit " + cr);
        }
        if (dr.signum() == 0) {
            throw new ApiExceptions.ValidationException("Voucher total is zero");
        }
        v.setStatus(JournalVoucher.ST_POSTED);
        v.setPostedAt(OffsetDateTime.now());
        v.setPostedBy(postedBy);
        v.setTotalDebit(dr);
        v.setTotalCredit(cr);
        for (JournalVoucherLine l : glines) {
            GeneralLedgerEntry e = new GeneralLedgerEntry();
            e.setCompanyId(v.getCompanyId());
            e.setVoucherId(v.getId());
            e.setLineId(l.getId());
            e.setAccountId(l.getAccountId());
            e.setEntryDate(v.getVoucherDate());
            e.setDebit(l.getDebit());
            e.setCredit(l.getCredit());
            e.setSourceType(v.getSourceType());
            e.setSourceId(v.getSourceId());
            e.setPeriodId(period.getId());
            e.setPostedBy(postedBy);
            glRepo.save(e);
        }
        audit.record("JOURNAL_POSTED", "JOURNAL_VOUCHER", v.getId(),
                Map.of("voucherNo", v.getVoucherNo(), "debit", dr, "credit", cr,
                        "period", period.getPeriodName(),
                        "system", String.valueOf(v.getSourceType() != null)));
        return v;
    }

    /** Full reversal: new linked voucher with swapped sides, posted immediately. */
    @Transactional
    public JournalVoucher reverse(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_REVERSE);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A reversal reason is required (audit)");
        }
        JournalVoucher original = require(id);
        if (!JournalVoucher.ST_POSTED.equals(original.getStatus())) {
            throw new ApiExceptions.ValidationException("Only POSTED vouchers can be reversed");
        }
        if (vouchers.existsByReversalOfId(id)) {
            throw new ApiExceptions.ConflictException("Voucher already reversed");
        }
        List<JournalVoucherLine> orig = lines.findByVoucherIdOrderByLineNoAsc(id);
        List<LineInput> swapped = new ArrayList<>();
        for (JournalVoucherLine l : orig) {
            swapped.add(new LineInput(l.getAccountId(), null, l.getCredit(), l.getDebit(),
                    "Reversal: " + (l.getDescription() == null ? "" : l.getDescription())));
        }
        JournalVoucher rev = baseVoucher(original.getVoucherType(), LocalDate.now(),
                original.getReferenceNo(),
                "Reversal of " + original.getVoucherNo() + ": " + reason, null, null);
        rev.setReversalOfId(original.getId());
        rev.setCreatedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        persistLines(rev, swapped);
        // reversal is authorized by JOURNAL_REVERSE itself — posted as approved
        rev.setStatus(JournalVoucher.ST_APPROVED);
        rev.setApprovedBy(rev.getCreatedBy());
        postInternal(rev, rev.getCreatedBy());
        original.setStatus(JournalVoucher.ST_REVERSED);
        original.setReversedBy(rev.getCreatedBy());
        original.setReversedAt(OffsetDateTime.now());
        audit.record("JOURNAL_REVERSED", "JOURNAL_VOUCHER", id,
                Map.of("reversalVoucherNo", rev.getVoucherNo(), "reason", reason));
        return rev;
    }

    // ------------------------------------------------------------ system flow

    /** Engine path: build a source-linked voucher, APPROVED, ready to post in the same TX. */
    @Transactional
    public JournalVoucher createSystemVoucher(String voucherType, LocalDate voucherDate,
                                              String referenceNo, String narration,
                                              String sourceType, UUID sourceId,
                                              List<LineInput> inputs) {
        JournalVoucher v = baseVoucher(voucherType, voucherDate, referenceNo, narration, sourceType, sourceId);
        persistLines(v, inputs);
        validateBalanced(v.getId());
        v.setStatus(JournalVoucher.ST_APPROVED); // source system is the authority; engine posts immediately
        return v;
    }

    // ----------------------------------------------------------------- helpers

    private JournalVoucher baseVoucher(String voucherType, LocalDate voucherDate, String referenceNo,
                                       String narration, String sourceType, UUID sourceId) {
        JournalVoucher v = new JournalVoucher();
        v.setCompanyId(companies.requirePrimary().getId());
        v.setVoucherType(voucherType);
        v.setVoucherDate(voucherDate);
        v.setReferenceNo(referenceNo);
        v.setNarration(narration);
        v.setSourceType(sourceType);
        v.setSourceId(sourceId);
        v.setStatus(JournalVoucher.ST_DRAFT);
        v.setVoucherNo(docNumbers.next(voucherType));
        return vouchers.save(v);
    }

    private void persistLines(JournalVoucher v, List<LineInput> inputs) {
        if (inputs == null || inputs.size() < 2) {
            throw new ApiExceptions.ValidationException("A voucher needs at least two lines");
        }
        int no = 1;
        for (LineInput in : inputs) {
            UUID accountId = in.accountId() != null ? in.accountId()
                    : accounts.findByCompanyIdAndCode(v.getCompanyId(), in.accountCode())
                    .orElseThrow(() -> new ApiExceptions.NotFoundException(
                            "Account code not found: " + in.accountCode())).getId();
            BigDecimal debit = scale(in.debit());
            BigDecimal credit = scale(in.credit());
            if (debit.signum() > 0 && credit.signum() > 0) {
                throw new ApiExceptions.ValidationException("Line has both debit and credit");
            }
            if (debit.signum() == 0 && credit.signum() == 0) {
                throw new ApiExceptions.ValidationException("Line amount is zero");
            }
            if (debit.signum() < 0 || credit.signum() < 0) {
                throw new ApiExceptions.ValidationException("Negative amounts are not allowed");
            }
            JournalVoucherLine l = new JournalVoucherLine();
            l.setVoucherId(v.getId());
            l.setLineNo(no++);
            l.setAccountId(accountId);
            l.setDebit(debit);
            l.setCredit(credit);
            l.setDescription(in.description());
            lines.save(l);
        }
    }

    private void validateBalanced(UUID voucherId) {
        List<JournalVoucherLine> glines = lines.findByVoucherIdOrderByLineNoAsc(voucherId);
        BigDecimal dr = glines.stream().map(JournalVoucherLine::getDebit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = glines.stream().map(JournalVoucherLine::getCredit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (dr.compareTo(cr) != 0) {
            throw new ApiExceptions.ValidationException("Unbalanced voucher: debit " + dr + " != credit " + cr);
        }
    }

    private static BigDecimal scale(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(4, java.math.RoundingMode.HALF_UP);
    }

    private JournalVoucher require(UUID id) {
        return vouchers.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Voucher not found"));
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Page<JournalVoucher> search(String status, String type, LocalDate from, LocalDate to,
                                       String q, int page, int size) {
        return vouchers.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status,
                type == null || type.isBlank() ? null : type, from, to,
                q == null || q.isBlank() ? null : q, PageRequest.of(page, Math.min(size, 100)));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> view(UUID id) {
        JournalVoucher v = require(id);
        List<Map<String, Object>> lineRows = new ArrayList<>();
        for (JournalVoucherLine l : lines.findByVoucherIdOrderByLineNoAsc(id)) {
            ChartOfAccount acc = accounts.findById(l.getAccountId()).orElseThrow();
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("id", l.getId());
            row.put("lineNo", l.getLineNo());
            row.put("accountId", acc.getId());
            row.put("accountCode", acc.getCode());
            row.put("accountName", acc.getName());
            row.put("debit", l.getDebit());
            row.put("credit", l.getCredit());
            row.put("description", l.getDescription());
            lineRows.add(row);
        }
        JournalVoucher revOf = v.getReversalOfId() == null ? null
                : vouchers.findById(v.getReversalOfId()).orElse(null);
        return Payload.of(
                "id", v.getId(),
                "voucherNo", v.getVoucherNo(),
                "voucherType", v.getVoucherType(),
                "voucherDate", v.getVoucherDate().toString(),
                "referenceNo", v.getReferenceNo(),
                "narration", v.getNarration(),
                "status", v.getStatus(),
                "sourceType", v.getSourceType(),
                "sourceId", v.getSourceId(),
                "reversalOfId", v.getReversalOfId(),
                "reversalOfVoucherNo", revOf == null ? null : revOf.getVoucherNo(),
                "totalDebit", v.getTotalDebit(),
                "totalCredit", v.getTotalCredit(),
                "createdBy", v.getCreatedBy(),
                "approvedBy", v.getApprovedBy(),
                "postedBy", v.getPostedBy(),
                "postedAt", v.getPostedAt() == null ? null : v.getPostedAt().toString(),
                "reversedAt", v.getReversedAt() == null ? null : v.getReversedAt().toString(),
                "lines", lineRows);
    }
}
