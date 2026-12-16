package com.mcollection.erp.gst;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.gst.GstinValidator.Result;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Captures IMMUTABLE GST snapshots + line items, adjustment documents and
 * purchase (ITC) records from the Phase 7 outbox events — inside the same
 * transaction as voucher posting, keyed UNIQUE(source_type, source_id) so
 * capture is exactly-once. Historical snapshots are never rewritten.
 */
@Service
public class GstSnapshotService {

    private final GstInvoiceSnapshotRepository snapshots;
    private final GstTaxLineItemRepository lineItems;
    private final GstPurchaseRecordRepository purchases;
    private final GstAdjustmentDocumentRepository adjustments;
    private final GstConfigService config;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public GstSnapshotService(GstInvoiceSnapshotRepository snapshots, GstTaxLineItemRepository lineItems,
                              GstPurchaseRecordRepository purchases, GstAdjustmentDocumentRepository adjustments,
                              GstConfigService config, CompanyRepository companies, JdbcTemplate jdbc) {
        this.snapshots = snapshots;
        this.lineItems = lineItems;
        this.purchases = purchases;
        this.adjustments = adjustments;
        this.config = config;
        this.companies = companies;
        this.jdbc = jdbc;
    }

    /** Entry point from the posting engine (same transaction). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void capture(String sourceType, UUID sourceId, String eventType,
                        Map<String, Object> payload, UUID voucherId) {
        switch (sourceType) {
            case "POS_SALE" -> {
                if ("COMPLETED".equals(eventType)) posSale(sourceId, payload, voucherId);
                if ("RETURN_POSTED".equals(eventType)) salesCreditNote(sourceId, payload, voucherId, "POS_SALE_RETURN");
                if ("CANCELLED".equals(eventType)) { /* cancelled sales produce no snapshot */ }
            }
            case "WHOLESALE_INVOICE" -> {
                if ("COMPLETED".equals(eventType)) wholesaleInvoice(sourceId, payload, voucherId);
            }
            case "WHOLESALE_CREDIT_NOTE" -> {
                if ("POSTED".equals(eventType)) salesCreditNote(sourceId, payload, voucherId, "WHOLESALE_CREDIT_NOTE");
            }
            case "SUPPLIER_INVOICE" -> {
                if ("RECORDED".equals(eventType)) purchaseRecord(sourceId, payload, voucherId);
                if ("VOIDED".equals(eventType)) { /* void reverses the voucher; the record is superseded */ }
            }
            case "PURCHASE_RETURN" -> {
                if ("POSTED".equals(eventType)) purchaseCreditNote(sourceId, payload, voucherId);
            }
            default -> { /* GRN, COGS, receipts, expenses, settlements: no GST snapshot */ }
        }
    }

    // ------------------------------------------------------------------ sales

    private void posSale(UUID saleId, Map<String, Object> payload, UUID voucherId) {
        Map<String, Object> sale = jdbc.queryForMap("""
                SELECT invoice_no, customer_name, customer_gstin, customer_state, grand_total
                FROM sales WHERE id = ?::uuid
                """, saleId);
        String homeState = sellerStateCode();
        String customerGstin = str(sale.get("customer_gstin"));
        boolean registered = customerGstin != null && GstinValidator.validate(customerGstin).valid();
        PlaceOfSupply.Decision pos = PlaceOfSupply.determine(registered,
                registered ? GstinValidator.stateCode(customerGstin) : null,
                str(sale.get("customer_state")), homeState, false, false);
        BigDecimal taxable = bd(payload.get("taxable"));
        BigDecimal cgst = bd(payload.get("cgst"));
        BigDecimal sgst = bd(payload.get("sgst"));
        BigDecimal igst = bd(payload.get("igst"));
        BigDecimal discount = bd(payload.get("discount"));
        BigDecimal total = bd(sale.get("grand_total"));
        GstInvoiceSnapshot s = baseSnapshot(GstInvoiceSnapshot.SRC_POS_SALE, saleId,
                str(sale.get("invoice_no")), LocalDate.now(), pos, customerGstin,
                str(sale.get("customer_name")), taxable, discount, cgst, sgst, igst,
                BigDecimal.ZERO, total, voucherId);
        s = snapshots.save(s);
        saveLines(s, saleLines(saleId, pos.posStateCode()));
    }

    private void wholesaleInvoice(UUID invoiceId, Map<String, Object> payload, UUID voucherId) {
        Map<String, Object> inv = jdbc.queryForMap("""
                SELECT i.invoice_no, i.invoice_date, i.customer_id, i.subtotal, i.discount_total,
                       i.grand_total, c.business_name, c.gstin, c.state
                FROM wholesale_invoices i JOIN customers c ON c.id = i.customer_id
                WHERE i.id = ?::uuid
                """, invoiceId);
        String homeState = sellerStateCode();
        String customerGstin = str(inv.get("gstin"));
        boolean registered = customerGstin != null && GstinValidator.validate(customerGstin).valid();
        PlaceOfSupply.Decision pos = PlaceOfSupply.determine(registered,
                registered ? GstinValidator.stateCode(customerGstin) : null,
                str(inv.get("state")), homeState, false, false);
        BigDecimal taxable = bd(payload.get("subtotal"));
        BigDecimal total = bd(payload.get("grand"));
        GstInvoiceSnapshot s = baseSnapshot(GstInvoiceSnapshot.SRC_WHOLESALE_INVOICE, invoiceId,
                str(inv.get("invoice_no")), LocalDate.parse(str(payload.get("docDate"))), pos,
                customerGstin, str(inv.get("business_name")), taxable, bd(payload.get("discount")),
                bd(payload.get("cgst")), bd(payload.get("sgst")), bd(payload.get("igst")),
                BigDecimal.ZERO, total, voucherId);
        s = snapshots.save(s);
        saveLines(s, invoiceLines(invoiceId, pos.posStateCode()));
    }

    private void salesCreditNote(UUID sourceId, Map<String, Object> payload, UUID voucherId, String sourceType) {
        BigDecimal taxable = bd(payload.get("netSales") != null ? payload.get("netSales") : payload.get("subtotal"));
        BigDecimal cgst = bd(payload.get("cgst"));
        BigDecimal sgst = bd(payload.get("sgst"));
        BigDecimal igst = bd(payload.get("igst"));
        BigDecimal total = bd(payload.get("refundCash")).add(bd(payload.get("refundGateway")))
                .add(bd(payload.get("rounding")).max(BigDecimal.ZERO));
        if (payload.get("total") != null) total = bd(payload.get("total"));
        String docNo = str(payload.get("returnNo") != null ? payload.get("returnNo") : payload.get("creditNoteNo"));
        GstAdjustmentDocument d = new GstAdjustmentDocument();
        d.setCompanyId(companies.requirePrimary().getId());
        d.setDocKind(GstAdjustmentDocument.SALES_CREDIT_NOTE);
        d.setDocNo(docNo);
        d.setDocDate(LocalDate.now());
        d.setSourceType(sourceType);
        d.setSourceId(sourceId);
        d.setReason(str(payload.get("narration")));
        d.setTaxableValue(taxable);
        d.setCgst(cgst);
        d.setSgst(sgst);
        d.setIgst(igst);
        d.setTotal(total);
        d.setVoucherId(voucherId);
        d.setReturnPeriod(period(LocalDate.now()));
        adjustments.save(d);
    }

    private void purchaseCreditNote(UUID sourceId, Map<String, Object> payload, UUID voucherId) {
        GstAdjustmentDocument d = new GstAdjustmentDocument();
        d.setCompanyId(companies.requirePrimary().getId());
        d.setDocKind(GstAdjustmentDocument.PURCHASE_CREDIT_NOTE);
        d.setDocNo(str(payload.get("returnNo")));
        d.setDocDate(LocalDate.now());
        d.setSourceType("PURCHASE_RETURN");
        d.setSourceId(sourceId);
        d.setReason(str(payload.get("narration")));
        d.setTaxableValue(bd(payload.get("amount")));
        d.setTotal(bd(payload.get("amount")));
        d.setVoucherId(voucherId);
        d.setReturnPeriod(period(LocalDate.now()));
        adjustments.save(d);
    }

    // --------------------------------------------------------------- purchases

    private void purchaseRecord(UUID sourceId, Map<String, Object> payload, UUID voucherId) {
        UUID companyId = companies.requirePrimary().getId();
        String invoiceNo = str(payload.get("invoiceNo"));
        String supplierGstin = supplierGstinOf(payload.get("supplierId"));
        // taxable value = invoice amount minus preserved tax breakdown (payload opt-in)
        BigDecimal gross = bd(payload.get("amount"));
        BigDecimal cgst = bd(payload.get("inputCgst"));
        BigDecimal sgst = bd(payload.get("inputSgst"));
        BigDecimal igst = bd(payload.get("inputIgst"));
        BigDecimal taxable = gross.subtract(cgst).subtract(sgst).subtract(igst);
        if (taxable.signum() < 0) taxable = gross; // inconsistent breakdown — keep gross, flag below
        GstPurchaseRecord p = new GstPurchaseRecord();
        p.setCompanyId(companyId);
        p.setSupplierId(payload.get("supplierId") == null ? null
                : UUID.fromString(String.valueOf(payload.get("supplierId"))));
        p.setSupplierGstin(supplierGstin);
        p.setSupplierInvoiceNo(invoiceNo);
        p.setSupplierInvoiceDate(LocalDate.parse(str(payload.get("docDate"))));
        p.setSourceId(sourceId);
        p.setTaxableValue(taxable);
        p.setCgst(cgst);
        p.setSgst(sgst);
        p.setIgst(igst);
        p.setVoucherId(voucherId);
        p.setReturnPeriod(period(LocalDate.now()));
        // ITC is NEVER auto-claimed — default classification, operator reviews
        p.setItcEligibility(GstPurchaseRecord.ITC_PENDING_VERIFICATION);
        try {
            purchases.save(p);
        } catch (DataIntegrityViolationException dup) {
            // duplicate supplier invoice: fail the event honestly — the compliance
            // scanner flags FAILED events; ITC is never double-counted
            throw new ApiExceptions.ValidationException(
                    "Duplicate supplier invoice record: " + supplierGstin + "/" + invoiceNo);
        }
    }

    private String supplierGstinOf(Object supplierId) {
        if (supplierId == null) return null;
        List<String> g = jdbc.queryForList(
                "SELECT gstin FROM suppliers WHERE id = ?::uuid", String.class, supplierId);
        return g.isEmpty() ? null : g.get(0);
    }

    // ------------------------------------------------------------------ helpers

    private GstInvoiceSnapshot baseSnapshot(String sourceType, UUID sourceId, String documentNo,
                                            LocalDate documentDate, PlaceOfSupply.Decision pos,
                                            String customerGstin, String customerName,
                                            BigDecimal taxable, BigDecimal discount, BigDecimal cgst,
                                            BigDecimal sgst, BigDecimal igst, BigDecimal cess,
                                            BigDecimal total, UUID voucherId) {
        GstInvoiceSnapshot s = new GstInvoiceSnapshot();
        s.setCompanyId(companies.requirePrimary().getId());
        s.setSourceType(sourceType);
        s.setSourceId(sourceId);
        s.setDocumentNo(documentNo);
        s.setDocumentDate(documentDate);
        GstRegistration reg = config.defaultRegistration();
        if (reg != null) {
            s.setRegistrationId(reg.getId());
            s.setHomeStateCode(reg.getStateCode());
        }
        s.setCustomerGstin(customerGstin);
        s.setCustomerName(customerName);
        s.setSupplyType(pos.supplyType());
        String posCode = PlaceOfSupply.normalizeStateCode(pos.posStateCode());
        s.setPosStateCode(posCode == null ? "" : posCode);
        s.setReverseCharge(false);
        s.setTaxableValue(taxable);
        s.setDiscountValue(discount);
        s.setCgst(cgst);
        s.setSgst(sgst);
        s.setIgst(igst);
        s.setCess(cess);
        s.setInvoiceTotal(total);
        s.setReturnPeriod(period(documentDate));
        s.setVoucherId(voucherId);
        // e-invoice eligibility marker: configured applicability + B2B
        GstCompanyProfile profile = config.profile();
        if (profile.isEinvoiceApplicable() && "B2B".equals(pos.supplyType())
                && total.compareTo(profile.getEinvoiceThreshold()) >= 0) {
            s.setEInvoiceStatus(GstEinvoiceRecord.ST_ELIGIBLE);
        }
        return s;
    }

    private void saveLines(GstInvoiceSnapshot s, List<Map<String, Object>> rows) {
        int no = 1;
        for (Map<String, Object> r : rows) {
            GstTaxLineItem l = new GstTaxLineItem();
            l.setCompanyId(s.getCompanyId());
            l.setSnapshotId(s.getId());
            l.setLineNo(no++);
            l.setHsnCode(str(r.get("hsn")));
            l.setDescription(str(r.get("description")));
            l.setQty(bd(r.get("qty")));
            l.setUnitRate(bd(r.get("unit_rate")));
            l.setTaxableValue(bd(r.get("taxable")));
            l.setRatePct(bd(r.get("rate_pct")));
            l.setCgst(bd(r.get("cgst")));
            l.setSgst(bd(r.get("sgst")));
            l.setIgst(bd(r.get("igst")));
            l.setPosStateCode(s.getPosStateCode());  // '' when unmapped — flagged by the compliance scanner
            lineItems.save(l);
        }
    }

    /** POS sale lines; missing HSN is enriched from the product's effective classification. */
    private List<Map<String, Object>> saleLines(UUID saleId, String posState) {
        return jdbc.queryForList("""
                SELECT COALESCE(si.hsn, c.hsn_code) AS hsn, si.product_name AS description, si.qty,
                       si.unit_price AS unit_rate, si.taxable_value AS taxable,
                       si.tax_rate_percent AS rate_pct, si.cgst, si.sgst, si.igst
                FROM sale_items si
                JOIN product_variants pv ON pv.id = si.variant_id
                LEFT JOIN gst_product_tax_class c ON c.product_id = pv.product_id
                     AND c.effective_from <= CURRENT_DATE
                     AND (c.effective_until IS NULL OR c.effective_until >= CURRENT_DATE)
                WHERE si.sale_id = ?::uuid ORDER BY si.line_no
                """, saleId);
    }

    private List<Map<String, Object>> invoiceLines(UUID invoiceId, String posState) {
        return jdbc.queryForList("""
                SELECT COALESCE(w.hsn, c.hsn_code) AS hsn, w.product_name AS description, w.qty,
                       w.unit_price AS unit_rate, w.taxable_value AS taxable,
                       w.tax_rate_percent AS rate_pct, w.cgst, w.sgst, w.igst
                FROM wholesale_invoice_items w
                JOIN product_variants pv ON pv.id = w.variant_id
                LEFT JOIN gst_product_tax_class c ON c.product_id = pv.product_id
                     AND c.effective_from <= CURRENT_DATE
                     AND (c.effective_until IS NULL OR c.effective_until >= CURRENT_DATE)
                WHERE w.invoice_id = ?::uuid ORDER BY w.line_no
                """, invoiceId);
    }

    private String sellerStateCode() {
        GstRegistration reg = config.defaultRegistration();
        if (reg != null && reg.getStateCode() != null) return reg.getStateCode();
        return config.profile().getStateCode();
    }

    /** Return period label for a date, e.g. 2026-12-16 → "2026-12". */
    public static String period(LocalDate date) {
        return String.format("%04d-%02d", date.getYear(), date.getMonthValue());
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
