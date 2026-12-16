package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Monthly accounting periods derived from finance_settings FY start (default
 * April 1). Periods are ensured lazily — no hardcoded financial-year dates.
 * Posting into a CLOSED period is rejected; reopening is permissioned + audited.
 */
@Service
public class AccountingPeriodService {

    private final AccountingPeriodRepository periods;
    private final FinanceSettingsService settings;
    private final CompanyRepository companies;
    private final AuditService audit;

    public AccountingPeriodService(AccountingPeriodRepository periods, FinanceSettingsService settings,
                                   CompanyRepository companies, AuditService audit) {
        this.periods = periods;
        this.settings = settings;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<AccountingPeriod> list() {
        return periods.findByCompanyIdOrderByStartDateAsc(companies.requirePrimary().getId());
    }

    /** FY label for a date, e.g. 2026-12-16 → FY26-27 (April-start). */
    @Transactional(readOnly = true)
    public String fyLabelFor(LocalDate date) {
        FinanceSettings fs = settings.require();
        int m = fs.getFyStartMonth(), d = fs.getFyStartDay();
        int startYear = (date.getMonthValue() > m || (date.getMonthValue() == m && date.getDayOfMonth() >= d))
                ? date.getYear() : date.getYear() - 1;
        return String.format("FY%02d-%02d", startYear % 100, (startYear + 1) % 100);
    }

    /** Ensure the monthly periods of the FY covering date exist (unique-concurrency safe). */
    @Transactional
    public void ensureYear(LocalDate date) {
        UUID companyId = companies.requirePrimary().getId();
        FinanceSettings fs = settings.require();
        int m = fs.getFyStartMonth(), d = fs.getFyStartDay();
        int startYear = (date.getMonthValue() > m || (date.getMonthValue() == m && date.getDayOfMonth() >= d))
                ? date.getYear() : date.getYear() - 1;
        String label = String.format("FY%02d-%02d", startYear % 100, (startYear + 1) % 100);
        for (int i = 0; i < 12; i++) {
            java.time.YearMonth ym = java.time.YearMonth.of(startYear, m).plusMonths(i);
            LocalDate start = ym.atDay(d > ym.lengthOfMonth() ? ym.lengthOfMonth() : d);
            LocalDate end = ym.plusMonths(1).atDay(d > ym.plusMonths(1).lengthOfMonth()
                    ? ym.plusMonths(1).lengthOfMonth() : d).minusDays(1);
            if (periods.findByCompanyIdAndStartDate(companyId, start).isEmpty()) {
                AccountingPeriod p = new AccountingPeriod();
                p.setCompanyId(companyId);
                p.setFyLabel(label);
                p.setPeriodNo(i + 1);
                p.setPeriodName(String.format("%04d-%02d", ym.getYear(), ym.getMonthValue()));
                p.setStartDate(start);
                p.setEndDate(end);
                p.setStatus(AccountingPeriod.ST_OPEN);
                try {
                    periods.save(p);
                } catch (DataIntegrityViolationException e) {
                    // concurrent ensure — the unique(company, start_date) row already exists
                }
            }
        }
    }

    /** Period covering the date, ensured to exist and OPEN. */
    @Transactional
    public AccountingPeriod requireOpen(LocalDate date) {
        ensureYear(date);
        AccountingPeriod p = periods
                .findCovering(companies.requirePrimary().getId(), date)
                .orElseThrow(() -> new ApiExceptions.ValidationException(
                        "No accounting period covers " + date));
        if (AccountingPeriod.ST_CLOSED.equals(p.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Accounting period " + p.getPeriodName() + " (" + p.getFyLabel()
                            + ") is CLOSED — posting into a closed period is not allowed");
        }
        return p;
    }

    @Transactional
    public AccountingPeriod close(UUID id) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_PERIOD_CLOSE);
        AccountingPeriod p = periods.findById(id)
                .filter(x -> x.getCompanyId().equals(companies.requirePrimary().getId()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Period not found"));
        if (AccountingPeriod.ST_CLOSED.equals(p.getStatus())) {
            throw new ApiExceptions.ValidationException("Period already closed");
        }
        p.setStatus(AccountingPeriod.ST_CLOSED);
        p.setClosedAt(OffsetDateTime.now());
        p.setClosedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        audit.record("ACCOUNTING_PERIOD_CLOSED", "ACCOUNTING_PERIOD", id,
                Map.of("fyLabel", p.getFyLabel(), "period", p.getPeriodName()));
        return p;
    }

    @Transactional
    public AccountingPeriod reopen(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_PERIOD_REOPEN);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("A reopening reason is required (audit)");
        }
        AccountingPeriod p = periods.findById(id)
                .filter(x -> x.getCompanyId().equals(companies.requirePrimary().getId()))
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Period not found"));
        p.setStatus(AccountingPeriod.ST_OPEN);
        p.setReopenedAt(OffsetDateTime.now());
        p.setReopenedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        p.setReopenReason(reason);
        audit.record("ACCOUNTING_PERIOD_REOPENED", "ACCOUNTING_PERIOD", id,
                Map.of("fyLabel", p.getFyLabel(), "period", p.getPeriodName(), "reason", reason));
        return p;
    }
}
