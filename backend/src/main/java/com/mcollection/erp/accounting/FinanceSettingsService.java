package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Finance configuration: flexible FY start (month/day), default account codes.
 * Slot resolution order: explicit payload code → accounting_source_mappings
 * override → finance_settings default. Admins remap without code changes.
 */
@Service
public class FinanceSettingsService {

    private final FinanceSettingsRepository settingsRepo;
    private final AccountingSourceMappingRepository mappings;
    private final CompanyRepository companies;

    public FinanceSettingsService(FinanceSettingsRepository settingsRepo,
                                  AccountingSourceMappingRepository mappings,
                                  CompanyRepository companies) {
        this.settingsRepo = settingsRepo;
        this.mappings = mappings;
        this.companies = companies;
    }

    @Transactional(readOnly = true)
    public FinanceSettings require() {
        UUID companyId = companies.requirePrimary().getId();
        return settingsRepo.findByCompanyId(companyId)
                .orElseThrow(() -> new ApiExceptions.ValidationException(
                        "Finance settings are not initialized — accounting is not configured"));
    }

    @Transactional
    public FinanceSettings update(Map<String, Object> req) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_SETTINGS_MANAGE);
        FinanceSettings s = require();
        applyCode(req, "fyStartMonth", v -> s.setFyStartMonth((Integer) v));
        applyCode(req, "fyStartDay", v -> s.setFyStartDay((Integer) v));
        applyString(req, "defaultCashAccount", s::setDefaultCashAccount);
        applyString(req, "defaultBankAccount", s::setDefaultBankAccount);
        applyString(req, "defaultSalesRetail", s::setDefaultSalesRetail);
        applyString(req, "defaultSalesWholesale", s::setDefaultSalesWholesale);
        applyString(req, "defaultSalesOnline", s::setDefaultSalesOnline);
        applyString(req, "defaultInventoryAccount", s::setDefaultInventoryAccount);
        applyString(req, "defaultArAccount", s::setDefaultArAccount);
        applyString(req, "defaultApAccount", s::setDefaultApAccount);
        applyString(req, "defaultExpenseAccount", s::setDefaultExpenseAccount);
        applyString(req, "defaultCogsAccount", s::setDefaultCogsAccount);
        applyString(req, "defaultRoundingAccount", s::setDefaultRoundingAccount);
        applyString(req, "grnClearingAccount", s::setGrnClearingAccount);
        applyString(req, "pgClearingAccount", s::setPgClearingAccount);
        applyString(req, "marketplaceReceivableAccount", s::setMarketplaceReceivableAccount);
        applyString(req, "marketplaceFeeAccount", s::setMarketplaceFeeAccount);
        applyString(req, "gatewayFeeAccount", s::setGatewayFeeAccount);
        applyString(req, "customerAdvancesAccount", s::setCustomerAdvancesAccount);
        applyString(req, "accumulatedDepAccount", s::setAccumulatedDepAccount);
        applyString(req, "outputCgstAccount", s::setOutputCgstAccount);
        applyString(req, "outputSgstAccount", s::setOutputSgstAccount);
        applyString(req, "outputIgstAccount", s::setOutputIgstAccount);
        applyString(req, "inputCgstAccount", s::setInputCgstAccount);
        applyString(req, "inputSgstAccount", s::setInputSgstAccount);
        applyString(req, "inputIgstAccount", s::setInputIgstAccount);
        applyString(req, "salesReturnsAccount", s::setSalesReturnsAccount);
        applyString(req, "ownerCapitalAccount", s::setOwnerCapitalAccount);
        applyString(req, "drawingsAccount", s::setDrawingsAccount);
        return s;
    }

    private void applyString(Map<String, Object> req, String key, java.util.function.Consumer<String> setter) {
        if (req.containsKey(key)) {
            Object v = req.get(key);
            if (v == null || String.valueOf(v).isBlank()) {
                throw new ApiExceptions.ValidationException(key + " cannot be blank");
            }
            setter.accept(String.valueOf(v));
        }
    }

    private void applyCode(Map<String, Object> req, String key, java.util.function.Consumer<Object> setter) {
        if (req.containsKey(key) && req.get(key) != null) setter.accept(req.get(key));
    }

    /** Resolve one posting slot for a source event: mapping override wins over settings default. */
    @Transactional(readOnly = true)
    public String resolveSlot(String sourceType, String eventType, String slot, String settingsDefault) {
        return mappings.findByCompanyIdAndSourceTypeAndEventTypeAndSlot(
                        companies.requirePrimary().getId(), sourceType, eventType, slot)
                .filter(AccountingSourceMapping::isActive)
                .map(AccountingSourceMapping::getAccountCode)
                .orElse(settingsDefault);
    }

    @Transactional(readOnly = true)
    public java.util.List<AccountingSourceMapping> listMappings() {
        return mappings.findByCompanyIdOrderBySourceTypeAsc(companies.requirePrimary().getId());
    }

    @Transactional
    public AccountingSourceMapping upsertMapping(String sourceType, String eventType, String slot,
                                                 String accountCode, boolean active) {
        SecurityUtils.requirePermission(Permissions.ACCOUNTING_SETTINGS_MANAGE);
        AccountingSourceMapping m = mappings
                .findByCompanyIdAndSourceTypeAndEventTypeAndSlot(
                        companies.requirePrimary().getId(), sourceType, eventType, slot)
                .orElseGet(() -> {
                    AccountingSourceMapping n = new AccountingSourceMapping();
                    n.setCompanyId(companies.requirePrimary().getId());
                    n.setSourceType(sourceType);
                    n.setEventType(eventType);
                    n.setSlot(slot);
                    return n;
                });
        m.setAccountCode(accountCode);
        m.setActive(active);
        m.setUpdatedBy(SecurityUtils.currentUser().userId());
        return mappings.save(m);
    }
}
