package com.mcollection.erp.accounting;

import com.mcollection.erp.shared.domain.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Finance configuration for the legal entity: flexible financial-year start
 * (no hardcoded dates anywhere) and default account codes by COA code.
 */
@Entity
@Table(name = "finance_settings")
public class FinanceSettings extends VersionedEntity {

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "fy_start_month", nullable = false)
    private Integer fyStartMonth = 4;

    @Column(name = "fy_start_day", nullable = false)
    private Integer fyStartDay = 1;

    @Column(name = "default_cash_account", nullable = false, length = 20)
    private String defaultCashAccount;

    @Column(name = "default_bank_account", nullable = false, length = 20)
    private String defaultBankAccount;

    @Column(name = "default_sales_retail", nullable = false, length = 20)
    private String defaultSalesRetail;

    @Column(name = "default_sales_wholesale", nullable = false, length = 20)
    private String defaultSalesWholesale;

    @Column(name = "default_sales_online", nullable = false, length = 20)
    private String defaultSalesOnline;

    @Column(name = "default_inventory_account", nullable = false, length = 20)
    private String defaultInventoryAccount;

    @Column(name = "default_ar_account", nullable = false, length = 20)
    private String defaultArAccount;

    @Column(name = "default_ap_account", nullable = false, length = 20)
    private String defaultApAccount;

    @Column(name = "default_expense_account", nullable = false, length = 20)
    private String defaultExpenseAccount;

    @Column(name = "default_cogs_account", nullable = false, length = 20)
    private String defaultCogsAccount;

    @Column(name = "default_rounding_account", nullable = false, length = 20)
    private String defaultRoundingAccount;

    @Column(name = "grn_clearing_account", nullable = false, length = 20)
    private String grnClearingAccount;

    @Column(name = "pg_clearing_account", nullable = false, length = 20)
    private String pgClearingAccount;

    @Column(name = "marketplace_receivable_account", nullable = false, length = 20)
    private String marketplaceReceivableAccount;

    @Column(name = "marketplace_fee_account", nullable = false, length = 20)
    private String marketplaceFeeAccount;

    @Column(name = "gateway_fee_account", nullable = false, length = 20)
    private String gatewayFeeAccount;

    @Column(name = "customer_advances_account", nullable = false, length = 20)
    private String customerAdvancesAccount;

    @Column(name = "accumulated_dep_account", nullable = false, length = 20)
    private String accumulatedDepAccount;

    @Column(name = "output_cgst_account", nullable = false, length = 20)
    private String outputCgstAccount;

    @Column(name = "output_sgst_account", nullable = false, length = 20)
    private String outputSgstAccount;

    @Column(name = "output_igst_account", nullable = false, length = 20)
    private String outputIgstAccount;

    @Column(name = "input_cgst_account", nullable = false, length = 20)
    private String inputCgstAccount;

    @Column(name = "input_sgst_account", nullable = false, length = 20)
    private String inputSgstAccount;

    @Column(name = "input_igst_account", nullable = false, length = 20)
    private String inputIgstAccount;

    @Column(name = "sales_returns_account", nullable = false, length = 20)
    private String salesReturnsAccount;

    @Column(name = "sales_discounts_account", nullable = false, length = 20)
    private String salesDiscountsAccount;

    @Column(name = "owner_capital_account", nullable = false, length = 20)
    private String ownerCapitalAccount;

    @Column(name = "drawings_account", nullable = false, length = 20)
    private String drawingsAccount;

    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID v) { this.companyId = v; }
    public Integer getFyStartMonth() { return fyStartMonth; }
    public void setFyStartMonth(Integer v) { this.fyStartMonth = v; }
    public Integer getFyStartDay() { return fyStartDay; }
    public void setFyStartDay(Integer v) { this.fyStartDay = v; }
    public String getDefaultCashAccount() { return defaultCashAccount; }
    public void setDefaultCashAccount(String v) { this.defaultCashAccount = v; }
    public String getDefaultBankAccount() { return defaultBankAccount; }
    public void setDefaultBankAccount(String v) { this.defaultBankAccount = v; }
    public String getDefaultSalesRetail() { return defaultSalesRetail; }
    public void setDefaultSalesRetail(String v) { this.defaultSalesRetail = v; }
    public String getDefaultSalesWholesale() { return defaultSalesWholesale; }
    public void setDefaultSalesWholesale(String v) { this.defaultSalesWholesale = v; }
    public String getDefaultSalesOnline() { return defaultSalesOnline; }
    public void setDefaultSalesOnline(String v) { this.defaultSalesOnline = v; }
    public String getDefaultInventoryAccount() { return defaultInventoryAccount; }
    public void setDefaultInventoryAccount(String v) { this.defaultInventoryAccount = v; }
    public String getDefaultArAccount() { return defaultArAccount; }
    public void setDefaultArAccount(String v) { this.defaultArAccount = v; }
    public String getDefaultApAccount() { return defaultApAccount; }
    public void setDefaultApAccount(String v) { this.defaultApAccount = v; }
    public String getDefaultExpenseAccount() { return defaultExpenseAccount; }
    public void setDefaultExpenseAccount(String v) { this.defaultExpenseAccount = v; }
    public String getDefaultCogsAccount() { return defaultCogsAccount; }
    public void setDefaultCogsAccount(String v) { this.defaultCogsAccount = v; }
    public String getDefaultRoundingAccount() { return defaultRoundingAccount; }
    public void setDefaultRoundingAccount(String v) { this.defaultRoundingAccount = v; }
    public String getGrnClearingAccount() { return grnClearingAccount; }
    public void setGrnClearingAccount(String v) { this.grnClearingAccount = v; }
    public String getPgClearingAccount() { return pgClearingAccount; }
    public void setPgClearingAccount(String v) { this.pgClearingAccount = v; }
    public String getMarketplaceReceivableAccount() { return marketplaceReceivableAccount; }
    public void setMarketplaceReceivableAccount(String v) { this.marketplaceReceivableAccount = v; }
    public String getMarketplaceFeeAccount() { return marketplaceFeeAccount; }
    public void setMarketplaceFeeAccount(String v) { this.marketplaceFeeAccount = v; }
    public String getGatewayFeeAccount() { return gatewayFeeAccount; }
    public void setGatewayFeeAccount(String v) { this.gatewayFeeAccount = v; }
    public String getCustomerAdvancesAccount() { return customerAdvancesAccount; }
    public void setCustomerAdvancesAccount(String v) { this.customerAdvancesAccount = v; }
    public String getAccumulatedDepAccount() { return accumulatedDepAccount; }
    public void setAccumulatedDepAccount(String v) { this.accumulatedDepAccount = v; }
    public String getOutputCgstAccount() { return outputCgstAccount; }
    public void setOutputCgstAccount(String v) { this.outputCgstAccount = v; }
    public String getOutputSgstAccount() { return outputSgstAccount; }
    public void setOutputSgstAccount(String v) { this.outputSgstAccount = v; }
    public String getOutputIgstAccount() { return outputIgstAccount; }
    public void setOutputIgstAccount(String v) { this.outputIgstAccount = v; }
    public String getInputCgstAccount() { return inputCgstAccount; }
    public void setInputCgstAccount(String v) { this.inputCgstAccount = v; }
    public String getInputSgstAccount() { return inputSgstAccount; }
    public void setInputSgstAccount(String v) { this.inputSgstAccount = v; }
    public String getInputIgstAccount() { return inputIgstAccount; }
    public void setInputIgstAccount(String v) { this.inputIgstAccount = v; }
    public String getSalesDiscountsAccount() { return salesDiscountsAccount; }
    public void setSalesDiscountsAccount(String v) { this.salesDiscountsAccount = v; }
    public String getSalesReturnsAccount() { return salesReturnsAccount; }
    public void setSalesReturnsAccount(String v) { this.salesReturnsAccount = v; }
    public String getOwnerCapitalAccount() { return ownerCapitalAccount; }
    public void setOwnerCapitalAccount(String v) { this.ownerCapitalAccount = v; }
    public String getDrawingsAccount() { return drawingsAccount; }
    public void setDrawingsAccount(String v) { this.drawingsAccount = v; }
}
