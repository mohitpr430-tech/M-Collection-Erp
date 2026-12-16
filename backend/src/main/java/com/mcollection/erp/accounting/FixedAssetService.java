package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.IdempotencyService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Fixed asset foundation: registration, straight-line schedule generation
 * (DRAFT rows), and authorized monthly depreciation posting (Dr depreciation
 * expense / Cr accumulated depreciation). Inventory products are never assets.
 */
@Service
public class FixedAssetService {

    private final FixedAssetRepository assets;
    private final DepreciationScheduleRepository schedules;
    private final ChartOfAccountRepository accounts;
    private final JournalService journals;
    private final CompanyRepository companies;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final FinanceSettingsService settings;

    public FixedAssetService(FixedAssetRepository assets, DepreciationScheduleRepository schedules,
                             ChartOfAccountRepository accounts, JournalService journals,
                             CompanyRepository companies, IdempotencyService idempotency,
                             AuditService audit, FinanceSettingsService settings) {
        this.assets = assets;
        this.schedules = schedules;
        this.accounts = accounts;
        this.journals = journals;
        this.companies = companies;
        this.idempotency = idempotency;
        this.audit = audit;
        this.settings = settings;
    }

    @Transactional
    public FixedAsset create(String assetCode, String name, String category, UUID glAccountId,
                             LocalDate purchaseDate, BigDecimal purchaseValue, BigDecimal residualValue,
                             int usefulLifeMonths, String location) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (purchaseValue.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Purchase value must be positive");
        }
        if (residualValue == null) residualValue = BigDecimal.ZERO;
        if (residualValue.compareTo(purchaseValue) >= 0) {
            throw new ApiExceptions.ValidationException("Residual value must be below purchase value");
        }
        if (usefulLifeMonths <= 0) {
            throw new ApiExceptions.ValidationException("Useful life must be positive");
        }
        if (assets.findByCompanyIdAndAssetCode(companyId, assetCode).isPresent()) {
            throw new ApiExceptions.ConflictException("Asset code already exists: " + assetCode);
        }
        ChartOfAccount acc = accounts.findById(glAccountId)
                .filter(a -> a.getCompanyId().equals(companyId))
                .orElseThrow(() -> new ApiExceptions.ValidationException("Asset GL account not found"));
        if (!ChartOfAccount.T_ASSET.equals(acc.getAccountType()) || acc.isGroup()) {
            throw new ApiExceptions.ValidationException("Asset GL account must be a posting ASSET account");
        }
        FixedAsset a = new FixedAsset();
        a.setCompanyId(companyId);
        a.setAssetCode(assetCode);
        a.setName(name);
        a.setCategory(category);
        a.setGlAccountId(glAccountId);
        a.setPurchaseDate(purchaseDate);
        a.setPurchaseValue(purchaseValue);
        a.setResidualValue(residualValue);
        a.setUsefulLifeMonths(usefulLifeMonths);
        a.setLocation(location);
        a.setCreatedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        return assets.save(a);
    }

    /** Generate the DRAFT monthly schedule from the purchase month. */
    @Transactional
    public Map<String, Object> generateSchedule(UUID assetId) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_CREATE);
        FixedAsset a = require(assetId);
        YearMonth start = YearMonth.from(a.getPurchaseDate());
        int generated = 0;
        for (int m = 1; m <= a.getUsefulLifeMonths(); m++) {
            LocalDate periodStart = start.plusMonths(m - 1L).atDay(1);
            if (schedules.findByAssetIdAndPeriodStart(assetId, periodStart).isPresent()) continue;
            DepreciationSchedule s = new DepreciationSchedule();
            s.setCompanyId(a.getCompanyId());
            s.setAssetId(assetId);
            s.setPeriodStart(periodStart);
            s.setAmount(DepreciationMath.chargeForMonth(a.getPurchaseValue(), a.getResidualValue(),
                    a.getUsefulLifeMonths(), m));
            s.setStatus(DepreciationSchedule.ST_DRAFT);
            schedules.save(s);
            generated++;
        }
        return Map.of("assetId", assetId, "generated", generated,
                "totalLife", a.getUsefulLifeMonths());
    }

    @Transactional(readOnly = true)
    public List<DepreciationSchedule> schedule(UUID assetId) {
        return schedules.findByCompanyIdAndStatusOrderByPeriodStartAsc(
                companies.requirePrimary().getId(), DepreciationSchedule.ST_DRAFT).stream()
                .filter(s -> s.getAssetId().equals(assetId))
                .toList();
    }

    /** Post all DRAFT depreciation rows of one month as a single DEP voucher. */
    @Transactional
    public Map<String, Object> postDepreciation(LocalDate periodStart, String idemKey) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        idempotency.claim("DEPRECIATION_POST", periodStart.toString() + "|" + (idemKey == null ? "" : idemKey));
        UUID companyId = companies.requirePrimary().getId();
        List<DepreciationSchedule> rows = schedules
                .findByCompanyIdAndStatusOrderByPeriodStartAsc(companyId, DepreciationSchedule.ST_DRAFT)
                .stream().filter(s -> s.getPeriodStart().equals(periodStart.withDayOfMonth(1)))
                .toList();
        if (rows.isEmpty()) {
            throw new ApiExceptions.ValidationException("No draft depreciation rows for " + periodStart);
        }
        FinanceSettings fs = settings.require();
        UUID expenseAccount = accounts
                .findByCompanyIdAndCode(companyId, "5212")
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Depreciation expense account missing"))
                .getId();
        UUID accumAccount = accounts.findByCompanyIdAndCode(companyId, fs.getAccumulatedDepAccount())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Accumulated depreciation account missing"))
                .getId();
        BigDecimal total = BigDecimal.ZERO;
        StringBuilder detail = new StringBuilder();
        for (DepreciationSchedule s : rows) {
            FixedAsset asset = assets.findById(s.getAssetId()).orElseThrow();
            if (FixedAsset.ST_DISPOSED.equals(asset.getStatus())) {
                s.setStatus(DepreciationSchedule.ST_SKIPPED);
                schedules.save(s);
                continue;
            }
            total = total.add(s.getAmount());
            detail.append(asset.getAssetCode()).append(' ').append(s.getAmount()).append("; ");
        }
        if (total.signum() == 0) {
            throw new ApiExceptions.ValidationException("All rows skipped — nothing to post");
        }
        JournalVoucher v = journals.createSystemVoucher(JournalVoucher.T_DEP, periodStart.withDayOfMonth(1),
                periodStart.withDayOfMonth(1).toString(),
                "Depreciation " + periodStart.withDayOfMonth(1) + " — " + detail,
                "DEPRECIATION", null,
                List.of(new JournalService.LineInput(expenseAccount, null, total, BigDecimal.ZERO, null),
                        new JournalService.LineInput(accumAccount, null, BigDecimal.ZERO, total, null)));
        journals.postInternal(v, SecurityUtils.currentUser() == null ? null
                : SecurityUtils.currentUser().userId());
        for (DepreciationSchedule s : rows) {
            if (DepreciationSchedule.ST_DRAFT.equals(s.getStatus())) {
                s.setStatus(DepreciationSchedule.ST_POSTED);
                s.setVoucherId(v.getId());
                schedules.save(s);
            }
        }
        audit.record("DEPRECIATION_POSTED", "JOURNAL_VOUCHER", v.getId(),
                Map.of("period", periodStart.toString(), "total", total, "assets", rows.size()));
        return Map.of("voucherNo", v.getVoucherNo(), "voucherId", v.getId(), "total", total,
                "assets", rows.size());
    }

    @Transactional(readOnly = true)
    public java.util.List<FixedAsset> list(String status) {
        return assets.findByCompanyIdAndStatusOrderByAssetCodeAsc(
                companies.requirePrimary().getId(), status);
    }

    private FixedAsset require(UUID id) {
        return assets.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Asset not found"));
    }
}
