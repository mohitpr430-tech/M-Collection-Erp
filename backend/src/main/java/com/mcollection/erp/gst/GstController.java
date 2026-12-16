package com.mcollection.erp.gst;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** GST configuration, HSN master, rate master, dashboard and reports. */
@RestController
@RequestMapping("/api/v1/gst")
public class GstController {

    private final GstConfigService config;
    private final GstClassificationService classification;
    private final GstRateService rates;
    private final GstDashboardService dashboard;
    private final GstPurchaseRecordRepository purchases;
    private final GstAdjustmentDocumentRepository adjustments;
    private final GstInvoiceSnapshotRepository snapshots;
    private final GstTaxLineItemRepository taxLines;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.mcollection.erp.company.CompanyRepository companies;

    public GstController(GstConfigService config, GstClassificationService classification,
                         GstRateService rates, GstDashboardService dashboard,
                         GstPurchaseRecordRepository purchases, GstAdjustmentDocumentRepository adjustments,
                         GstInvoiceSnapshotRepository snapshots, GstTaxLineItemRepository taxLines,
                         org.springframework.jdbc.core.JdbcTemplate jdbc,
                         com.mcollection.erp.company.CompanyRepository companies) {
        this.config = config;
        this.classification = classification;
        this.rates = rates;
        this.dashboard = dashboard;
        this.purchases = purchases;
        this.adjustments = adjustments;
        this.snapshots = snapshots;
        this.taxLines = taxLines;
        this.jdbc = jdbc;
        this.companies = companies;
    }

    // -------------------------------------------------------------- configuration

    @GetMapping("/configuration")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public Map<String, Object> configuration() {
        return Map.of("profile", config.profile(), "registrations", config.registrations(),
                "accountMappings", config.mappings());
    }

    @PutMapping("/configuration")
    @PreAuthorize("hasAuthority('" + Permissions.GST_CONFIGURATION_MANAGE + "')")
    public GstCompanyProfile updateConfiguration(@RequestBody Map<String, Object> req) {
        return config.updateProfile(req);
    }

    public record RegistrationRequest(String gstin, String legalName, String tradeName,
                                      String registrationType, String state, String address,
                                      String registrationDate) {}

    @PostMapping("/registrations")
    @PreAuthorize("hasAuthority('" + Permissions.GST_REGISTRATION_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public GstRegistration addRegistration(@RequestBody RegistrationRequest req) {
        return config.createRegistration(req.gstin(), req.legalName(), req.tradeName(),
                req.registrationType() == null ? GstRegistration.T_REGULAR : req.registrationType(),
                req.state(), req.address(),
                req.registrationDate() == null ? null : LocalDate.parse(req.registrationDate()));
    }

    public record VerificationRequest(String status, String note) {}

    @PostMapping("/registrations/{id}/verification")
    @PreAuthorize("hasAuthority('" + Permissions.GST_REGISTRATION_MANAGE + "')")
    public GstRegistration setVerification(@PathVariable UUID id, @RequestBody VerificationRequest req) {
        return config.setVerificationStatus(id, req.status(), req.note());
    }

    public record MappingRequest(String mappingKey, String accountCode) {}

    @PostMapping("/account-mappings")
    @PreAuthorize("hasAuthority('" + Permissions.GST_CONFIGURATION_MANAGE + "')")
    public GstAccountMapping upsertMapping(@RequestBody MappingRequest req) {
        return config.upsertMapping(req.mappingKey(), req.accountCode());
    }

    // -------------------------------------------------------------- HSN + classification

    @GetMapping("/hsn")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<GstHsnMaster> hsn(@RequestParam(required = false) String q) {
        return classification.searchHsn(q);
    }

    public record HsnRequest(String code, String description, String category, String sourceReference) {}

    @PostMapping("/hsn")
    @PreAuthorize("hasAuthority('" + Permissions.GST_HSN_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Map<String, Object> createHsn(@RequestBody HsnRequest req) {
        GstHsnMaster saved = classification.createHsn(req.code(), req.description(),
                req.category(), req.sourceReference());
        return Map.of("id", saved.getId(), "code", saved.getCode());
    }

    @PostMapping("/hsn/bulk")
    @PreAuthorize("hasAuthority('" + Permissions.GST_HSN_MANAGE + "')")
    public Map<String, Object> bulkHsn(@RequestBody List<Map<String, Object>> rows) {
        return Map.of("imported", classification.bulkImportHsn(rows).size(), "submitted", rows.size());
    }

    public record ClassifyRequest(UUID productId, String hsnCode, String classification,
                                  UUID rateId, String effectiveFrom, String notes) {}

    @PostMapping("/product-tax-class")
    @PreAuthorize("hasAuthority('" + Permissions.GST_HSN_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Map<String, Object> classify(@RequestBody ClassifyRequest req) {
        GstProductTaxClass c = classification.classifyProduct(req.productId(), req.hsnCode(),
                req.classification(), req.rateId(),
                req.effectiveFrom() == null ? null : LocalDate.parse(req.effectiveFrom()), req.notes());
        return Map.of("id", c.getId(), "hsnCode", c.getHsnCode(), "effectiveFrom", c.getEffectiveFrom().toString());
    }

    @GetMapping("/product-tax-class/{productId}")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<Map<String, Object>> classifications(@PathVariable UUID productId) {
        return classification.productClassifications(productId);
    }

    @GetMapping("/reports/missing-hsn")
    @PreAuthorize("hasAuthority('" + Permissions.GST_COMPLIANCE_VIEW + "')")
    public List<Map<String, Object>> missingHsn() {
        return classification.missingHsnReport();
    }

    // -------------------------------------------------------------- rates

    @GetMapping("/rates")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<GstRateMaster> ratesList() { return rates.list(); }

    public record RateRequest(String name, String taxCategory, String cgstPct, String sgstPct,
                              String igstPct, String utgstPct, String cessPct, String supplyType,
                              String taxTreatment, String effectiveFrom, String effectiveUntil,
                              String sourceReference) {}

    @PostMapping("/rates")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RATE_MANAGE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public GstRateMaster createRate(@RequestBody RateRequest req) {
        return rates.create(req.name(), req.taxCategory(), bd(req.cgstPct()), bd(req.sgstPct()),
                bd(req.igstPct()), bd(req.utgstPct()), bd(req.cessPct()),
                req.supplyType() == null ? "ANY" : req.supplyType(),
                req.taxTreatment() == null ? "STANDARD" : req.taxTreatment(),
                LocalDate.parse(req.effectiveFrom()),
                req.effectiveUntil() == null ? null : LocalDate.parse(req.effectiveUntil()),
                req.sourceReference());
    }

    @PostMapping("/rates/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RATE_MANAGE + "')")
    public GstRateMaster submitRate(@PathVariable UUID id) { return rates.submit(id); }

    @PostMapping("/rates/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RATE_APPROVE + "')")
    public GstRateMaster approveRate(@PathVariable UUID id) { return rates.approve(id); }

    @PostMapping("/rates/{id}/disable")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RATE_APPROVE + "')")
    public GstRateMaster disableRate(@PathVariable UUID id,
                                     @RequestBody(required = false) Map<String, Object> body) {
        return rates.disable(id, body == null ? null : (String) body.get("reason"));
    }

    @PostMapping("/rates/mark-expired")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RATE_MANAGE + "')")
    public Map<String, Object> markExpired() { return Map.of("expired", rates.markExpired()); }

    // -------------------------------------------------------------- dashboard + registers

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public Map<String, Object> dashboard(@RequestParam String from, @RequestParam String to) {
        return dashboard.dashboard(LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/sales-register")
    @PreAuthorize("hasAuthority('" + Permissions.GST_INVOICE_VIEW + "')")
    public List<Map<String, Object>> salesRegister(@RequestParam String from, @RequestParam String to) {
        return jdbc.queryForList("""
                SELECT s.document_no, s.document_date::text AS document_date, s.supply_type,
                       s.customer_gstin, s.customer_name, s.pos_state_code, s.taxable_value,
                       s.cgst, s.sgst, s.igst, s.cess, s.invoice_total, s.source_type,
                       s.voucher_id::text AS voucher_id, s.e_invoice_status
                FROM gst_invoice_snapshots s WHERE s.company_id = (SELECT id FROM companies WHERE code='MC')
                  AND s.supply_type IN ('B2B','B2C') AND s.document_date BETWEEN ?::date AND ?::date
                ORDER BY s.document_date
                """, LocalDate.parse(from), LocalDate.parse(to));
    }

    @GetMapping("/purchase-register")
    @PreAuthorize("hasAuthority('" + Permissions.GST_INVOICE_VIEW + "')")
    public List<GstPurchaseRecord> purchaseRegister(@RequestParam String period) {
        return purchases.findByCompanyIdAndReturnPeriodOrderBySupplierInvoiceDateAsc(
                companies.requirePrimary().getId(), period);
    }

    @GetMapping("/invoices/{snapshotId}/lines")
    @PreAuthorize("hasAuthority('" + Permissions.GST_INVOICE_VIEW + "')")
    public List<GstTaxLineItem> snapshotLines(@PathVariable UUID snapshotId) {
        return taxLines.findBySnapshotIdOrderByLineNoAsc(snapshotId);
    }

    @GetMapping("/credit-note-register")
    @PreAuthorize("hasAuthority('" + Permissions.GST_INVOICE_VIEW + "')")
    public List<GstAdjustmentDocument> creditNotes(@RequestParam String period) {
        return adjustments.findByCompanyIdAndReturnPeriodOrderByDocDateAsc(
                companies.requirePrimary().getId(), period);
    }

    private static java.math.BigDecimal bd(String v) {
        return v == null ? null : new java.math.BigDecimal(v);
    }
}
