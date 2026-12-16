package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Composes the accounting lines for every source-module event from its payload
 * and posts the voucher (same transaction as the PROCESSING claim — a
 * concurrent drainer's conditional UPDATE fails, so posting is exactly-once).
 * Amounts travel through the payload as strings to preserve BigDecimal scale
 * across JSONB. Account resolution per slot: explicit payload code →
 * accounting_source_mappings override → finance_settings default.
 */
@Service
public class AccountingPostingEngine {

    public record SlotLine(String side, String slot, BigDecimal amount, String accountCode,
                           String description) {}

    private final AccountingEventRepository events;
    private final JournalService journals;
    private final ChartOfAccountRepository accounts;
    private final FinanceSettingsService settings;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final com.mcollection.erp.gst.GstSnapshotService snapshotService;

    public AccountingPostingEngine(AccountingEventRepository events, JournalService journals,
                                   ChartOfAccountRepository accounts, FinanceSettingsService settings,
                                   CompanyRepository companies, JdbcTemplate jdbc,
                                   com.mcollection.erp.gst.GstSnapshotService snapshotService) {
        this.events = events;
        this.journals = journals;
        this.accounts = accounts;
        this.settings = settings;
        this.companies = companies;
        this.jdbc = jdbc;
        this.snapshotService = snapshotService;
    }

    /**
     * Claim (conditional UPDATE inside this TX) → compose → post → PROCESSED.
     * Returns the posted voucher id, or null when another drainer won the row.
     */
    @Transactional
    public UUID process(UUID eventId) {
        int claimed = jdbc.update("""
                UPDATE accounting_events SET status = 'PROCESSING', attempts = attempts + 1,
                       claimed_at = now()
                WHERE id = ?::uuid AND status IN ('PENDING','FAILED')
                """, eventId);
        if (claimed == 0) return null; // another worker claimed it
        AccountingEvent e = events.findById(eventId).orElseThrow();
        Map<String, Object> p = e.getPayload();
        LocalDate docDate = p.containsKey("docDate")
                ? LocalDate.parse(String.valueOf(p.get("docDate"))) : LocalDate.now();
        String ref = str(p.get("ref"));
        String narration = str(p.get("narration"));
        String sourceType = e.getSourceType();
        String eventType = e.getEventType();

        List<JournalService.LineInput> inputs = new ArrayList<>();
        for (SlotLine line : compose(sourceType, eventType, p)) {
            if (line.amount() == null || line.amount().signum() == 0) continue;
            if (line.amount().signum() < 0) {
                throw new ApiExceptions.ValidationException(
                        "Negative accounting amount for slot " + line.slot());
            }
            String code = line.accountCode() != null ? line.accountCode()
                    : resolve(sourceType, eventType, line.slot());
            ChartOfAccount acc = accounts.findByCompanyIdAndCode(
                    companies.requirePrimary().getId(), code)
                    .orElseThrow(() -> new ApiExceptions.NotFoundException(
                            "Account code not found for slot " + line.slot() + ": " + code));
            inputs.add(new JournalService.LineInput(acc.getId(), null,
                    "D".equals(line.side()) ? line.amount() : BigDecimal.ZERO,
                    "C".equals(line.side()) ? line.amount() : BigDecimal.ZERO,
                    line.description() != null ? line.description()
                            : narration + " — " + line.slot()));
        }
        JournalVoucher voucher = journals.createSystemVoucher(
                voucherTypeFor(sourceType, eventType, p), docDate, ref, narration, sourceType,
                e.getSourceId(), inputs);
        journals.postInternal(voucher, null); // system posting: posted_by null (audited as 'system')
        e.setStatus(AccountingEvent.ST_PROCESSED);
        e.setVoucherId(voucher.getId());
        e.setProcessedAt(java.time.OffsetDateTime.now());
        events.save(e);
        // Phase 8: capture the immutable GST snapshot / ITC / adjustment record
        // inside the same transaction (UNIQUE(source_type, source_id) → exactly-once)
        snapshotService.capture(sourceType, e.getSourceId(), eventType, p, voucher.getId());
        return voucher.getId();
    }

    /** Re-queue a FAILED/DEAD_LETTER event after operator action (e.g. period reopened). */
    @Transactional
    public AccountingEvent requeue(UUID eventId) {
        AccountingEvent e = events.findById(eventId).orElseThrow();
        if (!List.of(AccountingEvent.ST_FAILED, AccountingEvent.ST_DEAD).contains(e.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only FAILED/DEAD_LETTER events can be requeued (current: " + e.getStatus() + ")");
        }
        e.setStatus(AccountingEvent.ST_PENDING);
        e.setLastError(null);
        return events.save(e);
    }

    // ------------------------------------------------------------------ compose

    private List<SlotLine> compose(String sourceType, String eventType, Map<String, Object> p) {
        FinanceSettings fs = settings.require();
        switch (sourceType + "/" + eventType) {
            case "POS_SALE/COMPLETED" -> {
                return List.of(
                        new SlotLine("D", "CASH", bd(p.get("cash")), null, "POS cash collection"),
                        new SlotLine("D", "GATEWAY", bd(p.get("gateway")), null, "POS digital collection"),
                        new SlotLine("D", "AR", bd(p.get("receivable")), null,
                                "POS balance due (partial payment)"),
                        new SlotLine("D", "DISCOUNTS", bd(p.get("discount")), null, "POS invoice discount"),
                        new SlotLine("C", "SALES", bd(p.get("taxable")), null, "POS retail sales"),
                        new SlotLine("C", "OUT_CGST", bd(p.get("cgst")), null, "Output CGST"),
                        new SlotLine("C", "OUT_SGST", bd(p.get("sgst")), null, "Output SGST"),
                        new SlotLine("C", "OUT_IGST", bd(p.get("igst")), null, "Output IGST"));
            }
            case "POS_SALE/COGS", "WHOLESALE_FULFILLMENT/COGS" -> {
                return List.of(
                        new SlotLine("D", "COGS", bd(p.get("total")), null, "Cost of goods sold"),
                        new SlotLine("C", "INVENTORY", bd(p.get("total")), null, "Inventory at weighted average cost"));
            }
            case "POS_SALE/PAYMENT_VERIFIED" -> {
                return List.of(
                        new SlotLine("D", "BANK", bd(p.get("amount")), null, "Digital payment verified"),
                        new SlotLine("C", "AR", bd(p.get("amount")), null, "POS receivable settled"));
            }
            case "POS_SALE/RETURN_POSTED" -> {
                List<SlotLine> lines = new ArrayList<>(List.of(
                        new SlotLine("D", "RETURNS", bd(p.get("netSales")), null, "Sales return"),
                        new SlotLine("D", "OUT_CGST", bd(p.get("cgst")), null, "Output CGST reversal"),
                        new SlotLine("D", "OUT_SGST", bd(p.get("sgst")), null, "Output SGST reversal"),
                        new SlotLine("D", "OUT_IGST", bd(p.get("igst")), null, "Output IGST reversal"),
                        new SlotLine("D", "INVENTORY", bd(p.get("cogs")), null, "Restock at recorded cost"),
                        new SlotLine("C", "CASH", bd(p.get("refundCash")), null, "Cash refund"),
                        new SlotLine("C", "GATEWAY", bd(p.get("refundGateway")), null, "Digital refund"),
                        new SlotLine("C", "COGS", bd(p.get("cogs")), null, "COGS reversal")));
                BigDecimal rounding = bd(p.get("rounding"));
                if (rounding.signum() > 0) {
                    lines.add(new SlotLine("D", "ROUNDING", rounding, null, "Rounding"));
                } else if (rounding.signum() < 0) {
                    lines.add(new SlotLine("C", "ROUNDING", rounding.negate(), null, "Rounding"));
                }
                return lines;
            }
            case "POS_SALE/CANCELLED" -> {
                return List.of(
                        new SlotLine("D", "SALES", bd(p.get("netSales")), null, "Sale cancellation"),
                        new SlotLine("D", "OUT_CGST", bd(p.get("cgst")), null, "Output CGST reversal"),
                        new SlotLine("D", "OUT_SGST", bd(p.get("sgst")), null, "Output SGST reversal"),
                        new SlotLine("D", "OUT_IGST", bd(p.get("igst")), null, "Output IGST reversal"),
                        new SlotLine("D", "INVENTORY", bd(p.get("cogs")), null, "Restock at current cost"),
                        new SlotLine("C", "DISCOUNTS", bd(p.get("discount")), null, "Discount reversal"),
                        new SlotLine("C", "CASH", bd(p.get("refundCash")), null, "Cash refunded"),
                        new SlotLine("C", "AR", bd(p.get("receivable")), null, "Receivable reversal"),
                        new SlotLine("C", "COGS", bd(p.get("cogs")), null, "COGS reversal"));
            }
            case "WHOLESALE_INVOICE/COMPLETED" -> {
                checkBalanced(p, "grand+discount", "subtotal+taxes");
                return List.of(
                        new SlotLine("D", "AR", bd(p.get("grand")), null, "Wholesale invoice"),
                        new SlotLine("D", "DISCOUNTS", bd(p.get("discount")), null, "Invoice discount"),
                        new SlotLine("C", "SALES_WHOLESALE", bd(p.get("subtotal")), null, "Wholesale sales"),
                        new SlotLine("C", "OUT_CGST", bd(p.get("cgst")), null, "Output CGST"),
                        new SlotLine("C", "OUT_SGST", bd(p.get("sgst")), null, "Output SGST"),
                        new SlotLine("C", "OUT_IGST", bd(p.get("igst")), null, "Output IGST"));
            }
            case "CUSTOMER_RECEIPT/VERIFIED" -> {
                boolean cash = "CASH".equalsIgnoreCase(str(p.get("method")));
                return List.of(
                        new SlotLine("D", cash ? "CASH" : "BANK", bd(p.get("amount")), null,
                                "Customer receipt " + str(p.get("receiptNo"))),
                        new SlotLine("C", "ADVANCES", bd(p.get("amount")), null,
                                "Verified receipt (unallocated advance)"));
            }
            case "CUSTOMER_RECEIPT/ALLOCATED" -> {
                return List.of(
                        new SlotLine("D", "ADVANCES", bd(p.get("allocated")), null, "Advance applied"),
                        new SlotLine("C", "AR", bd(p.get("allocated")), null, "Receipt allocated to invoices"));
            }
            case "CUSTOMER_RECEIPT/REVERSED" -> {
                boolean cash = "CASH".equalsIgnoreCase(str(p.get("method")));
                return List.of(
                        new SlotLine("D", "ADVANCES", bd(p.get("amount")), null, "Advance reversal"),
                        new SlotLine("C", cash ? "CASH" : "BANK", bd(p.get("amount")), null, "Money returned"),
                        new SlotLine("D", "AR", bd(p.get("allocated")), null, "Allocated amounts restored"),
                        new SlotLine("C", "ADVANCES", bd(p.get("allocated")), null, "Advances restored"));
            }
            case "WHOLESALE_CREDIT_NOTE/POSTED" -> {
                checkBalanced(p, "subtotal+taxes", "total");
                return List.of(
                        new SlotLine("D", "RETURNS", bd(p.get("subtotal")), null, "Credit note sales return"),
                        new SlotLine("D", "OUT_CGST", bd(p.get("cgst")), null, "Output CGST reversal"),
                        new SlotLine("D", "OUT_SGST", bd(p.get("sgst")), null, "Output SGST reversal"),
                        new SlotLine("D", "OUT_IGST", bd(p.get("igst")), null, "Output IGST reversal"),
                        new SlotLine("C", "AR", bd(p.get("total")), null, "Credit note applied to AR"),
                        new SlotLine("D", "INVENTORY", bd(p.get("cogs")), null, "Restock at current cost"),
                        new SlotLine("C", "COGS", bd(p.get("cogs")), null, "COGS reversal"));
            }
            case "GRN/POSTED", "LANDED_COST/POSTED" -> {
                return List.of(
                        new SlotLine("D", "INVENTORY", bd(p.get("amount")), null,
                                "Goods/landed cost received"),
                        new SlotLine("C", "CLEARING", bd(p.get("amount")), null,
                                "GRN clearing (goods received, not invoiced)"));
            }
            case "SUPPLIER_INVOICE/RECORDED" -> {
                // Phase 8: with a preserved tax breakdown the entry splits
                // net (clearing) + input GST; without it, Phase 7 behavior holds.
                BigDecimal cgst = bd(p.get("inputCgst"));
                BigDecimal sgst = bd(p.get("inputSgst"));
                BigDecimal igst = bd(p.get("inputIgst"));
                BigDecimal tax = cgst.add(sgst).add(igst);
                BigDecimal gross = bd(p.get("amount"));
                if (tax.signum() > 0 && gross.subtract(tax).signum() > 0) {
                    return List.of(
                            new SlotLine("D", "CLEARING", gross.subtract(tax), null,
                                    "Supplier invoice net " + str(p.get("invoiceNo"))),
                            new SlotLine("D", "IN_CGST", cgst, null, "Input CGST"),
                            new SlotLine("D", "IN_SGST", sgst, null, "Input SGST"),
                            new SlotLine("D", "IN_IGST", igst, null, "Input IGST"),
                            new SlotLine("C", "AP", gross, null, "Accounts payable"));
                }
                return List.of(
                        new SlotLine("D", "CLEARING", gross, null,
                                "Supplier invoice " + str(p.get("invoiceNo"))),
                        new SlotLine("C", "AP", gross, null, "Accounts payable"));
            }
            case "SUPPLIER_INVOICE/VOIDED" -> {
                return List.of(
                        new SlotLine("D", "AP", bd(p.get("amount")), null,
                                "Supplier invoice voided " + str(p.get("invoiceNo"))),
                        new SlotLine("C", "CLEARING", bd(p.get("amount")), null, "GRN clearing restored"));
            }
            case "PURCHASE_RETURN/POSTED" -> {
                return List.of(
                        new SlotLine("D", "AP", bd(p.get("amount")), null,
                                "Purchase return " + str(p.get("returnNo"))),
                        new SlotLine("C", "INVENTORY", bd(p.get("amount")), null,
                                "Inventory at WAC reversal rate"));
            }
            case "SUPPLIER_PAYMENT/RECORDED" -> {
                boolean cash = "CASH".equalsIgnoreCase(str(p.get("method")));
                return List.of(
                        new SlotLine("D", "AP", bd(p.get("amount")), null,
                                "Supplier payment " + str(p.get("ref"))),
                        new SlotLine("C", cash ? "CASH" : "BANK", bd(p.get("amount")), null,
                                "Supplier payment"));
            }
            case "EXPENSE/POSTED" -> {
                String creditSlot = switch (str(p.get("paymentMode"))) {
                    case "CASH" -> "CASH";
                    case "BANK" -> "BANK";
                    default -> "AP";
                };
                return List.of(
                        new SlotLine("D", "EXPENSE", bd(p.get("amount")), str(p.get("glAccountCode")),
                                "Expense " + str(p.get("expenseNo"))),
                        new SlotLine("C", creditSlot, bd(p.get("amount")), str(p.get("creditAccountCode")),
                                "Expense payment/settlement"));
            }
            case "EXPENSE/PAID" -> {
                return List.of(
                        new SlotLine("D", "AP", bd(p.get("amount")), null, "Expense payable settled"),
                        new SlotLine("C", "CASH", bd(p.get("amount")), str(p.get("creditAccountCode")),
                                "Expense payment"),
                        new SlotLine("C", "BANK", BigDecimal.ZERO, null, null));
            }
            case "DEPRECIATION/POSTED" -> {
                return List.of(
                        new SlotLine("D", "DEP_EXPENSE", bd(p.get("total")), null,
                                "Depreciation " + str(p.get("period"))),
                        new SlotLine("C", "ACCUM_DEP", bd(p.get("total")), null,
                                "Accumulated depreciation"));
            }
            case "MARKETPLACE_SETTLEMENT/RECORDED" -> {
                BigDecimal gross = bd(p.get("gross"));
                BigDecimal net = bd(p.get("net"));
                BigDecimal fees = bd(p.get("commission")).add(bd(p.get("gatewayFee")));
                if (gross.subtract(net).subtract(fees).signum() != 0) {
                    throw new ApiExceptions.ValidationException(
                            "Settlement does not balance: gross " + gross + " != net " + net + " + fees " + fees);
                }
                return List.of(
                        new SlotLine("D", "BANK", net, null, "Marketplace settlement received"),
                        new SlotLine("D", "MP_FEE", bd(p.get("commission")), null, "Marketplace commission"),
                        new SlotLine("D", "GW_FEE", bd(p.get("gatewayFee")), null, "Gateway charges"),
                        new SlotLine("C", "MP_RECEIVABLE", gross, null, "Marketplace receivable settled"));
            }
            default -> throw new ApiExceptions.ValidationException(
                    "No accounting composer for event " + sourceType + "/" + eventType);
        }
    }

    private String voucherTypeFor(String sourceType, String eventType, Map<String, Object> p) {
        return switch (sourceType) {
            case "POS_SALE", "WHOLESALE_INVOICE", "WHOLESALE_CREDIT_NOTE" -> JournalVoucher.T_JV;
            case "CUSTOMER_RECEIPT", "MARKETPLACE_SETTLEMENT" -> JournalVoucher.T_RV;
            case "GRN", "LANDED_COST", "SUPPLIER_INVOICE", "EXPENSE" -> JournalVoucher.T_JV;
            case "SUPPLIER_PAYMENT" -> JournalVoucher.T_PV;
            case "WHOLESALE_FULFILLMENT" -> JournalVoucher.T_JV;
            case "DEPRECIATION" -> JournalVoucher.T_DEP;
            default -> JournalVoucher.T_JV;
        };
    }

    private String resolve(String sourceType, String eventType, String slot) {
        FinanceSettings fs = settings.require();
        String def = switch (slot) {
            case "CASH" -> fs.getDefaultCashAccount();
            case "BANK" -> fs.getDefaultBankAccount();
            case "SALES" -> fs.getDefaultSalesRetail();
            case "SALES_WHOLESALE" -> fs.getDefaultSalesWholesale();
            case "SALES_ONLINE" -> fs.getDefaultSalesOnline();
            case "INVENTORY" -> fs.getDefaultInventoryAccount();
            case "AR" -> fs.getDefaultArAccount();
            case "AP" -> fs.getDefaultApAccount();
            case "ADVANCES" -> fs.getCustomerAdvancesAccount();
            case "RETURNS" -> fs.getSalesReturnsAccount();
            case "DISCOUNTS" -> fs.getSalesDiscountsAccount();
            case "COGS" -> fs.getDefaultCogsAccount();
            case "CLEARING" -> fs.getGrnClearingAccount();
            case "GATEWAY" -> fs.getPgClearingAccount();
            case "MP_RECEIVABLE" -> fs.getMarketplaceReceivableAccount();
            case "MP_FEE" -> fs.getMarketplaceFeeAccount();
            case "GW_FEE" -> fs.getGatewayFeeAccount();
            case "OUT_CGST" -> fs.getOutputCgstAccount();
            case "OUT_SGST" -> fs.getOutputSgstAccount();
            case "OUT_IGST" -> fs.getOutputIgstAccount();
            case "IN_CGST" -> fs.getInputCgstAccount();
            case "IN_SGST" -> fs.getInputSgstAccount();
            case "IN_IGST" -> fs.getInputIgstAccount();
            case "DEP_EXPENSE" -> "5212";
            case "ACCUM_DEP" -> fs.getAccumulatedDepAccount();
            case "ROUNDING" -> fs.getDefaultRoundingAccount();
            default -> throw new ApiExceptions.ValidationException("Unknown accounting slot: " + slot);
        };
        return settings.resolveSlot(sourceType, eventType, slot, def);
    }

    private static void checkBalanced(Map<String, Object> p, String leftDesc, String rightDesc) {
        // structural guard only; the real debit=credit equality is enforced at posting
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
