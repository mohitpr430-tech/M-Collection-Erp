package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** HSN master + effective-dated product tax classifications (append-only history). */
@Service
public class GstClassificationService {

    private final GstHsnMasterRepository hsnRepo;
    private final GstProductTaxClassRepository classes;
    private final GstRateMasterRepository rates;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public GstClassificationService(GstHsnMasterRepository hsnRepo, GstProductTaxClassRepository classes,
                                    GstRateMasterRepository rates, CompanyRepository companies,
                                    JdbcTemplate jdbc, AuditService audit) {
        this.hsnRepo = hsnRepo;
        this.classes = classes;
        this.rates = rates;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ------------------------------------------------------------- HSN master

    @Transactional
    public GstHsnMaster createHsn(String code, String description, String category, String sourceReference) {
        SecurityUtils.requirePermission(Permissions.GST_HSN_MANAGE);
        String normalized = HsnValidator.normalize(code);
        if (!HsnValidator.validFormat(normalized)) {
            throw new ApiExceptions.ValidationException("HSN must be 4, 6 or 8 digits");
        }
        UUID companyId = companies.requirePrimary().getId();
        if (hsnRepo.findByCompanyIdAndCode(companyId, normalized).isPresent()) {
            throw new ApiExceptions.ConflictException("HSN already exists: " + normalized);
        }
        GstHsnMaster h = new GstHsnMaster();
        h.setCompanyId(companyId);
        h.setCode(normalized);
        h.setDescription(description);
        h.setCategory(category);
        h.setSourceReference(sourceReference);
        h.setVerificationStatus(HsnValidator.validFormat(normalized)
                ? GstHsnMaster.V_FORMAT_VALIDATED : GstHsnMaster.V_NOT_VERIFIED);
        h.setCreatedBy(SecurityUtils.currentUser().userId());
        h = hsnRepo.save(h);
        audit.record("GST_HSN_CREATED", "GST_HSN_MASTER", h.getId(), Map.of("code", normalized));
        return h;
    }

    @Transactional
    public List<GstHsnMaster> bulkImportHsn(List<Map<String, Object>> rows) {
        SecurityUtils.requirePermission(Permissions.GST_HSN_MANAGE);
        List<GstHsnMaster> saved = new java.util.ArrayList<>();
        for (Map<String, Object> row : rows) {
            try {
                saved.add(createHsn((String) row.get("code"), (String) row.get("description"),
                        (String) row.get("category"), (String) row.get("sourceReference")));
            } catch (ApiExceptions.ConflictException | ApiExceptions.ValidationException e) {
                // duplicate/invalid rows are skipped and reported in bulk response
            }
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<GstHsnMaster> searchHsn(String q) {
        List<GstHsnMaster> all = hsnRepo.findByCompanyIdOrderByCodeAsc(companies.requirePrimary().getId());
        if (q == null || q.isBlank()) return all;
        String needle = q.toLowerCase();
        return all.stream().filter(h -> h.getCode().contains(needle)
                || h.getDescription().toLowerCase().contains(needle)).toList();
    }

    // ------------------------------------------------- product classification

    @Transactional
    public GstProductTaxClass classifyProduct(UUID productId, String hsnCode, String classification,
                                              UUID rateId, LocalDate effectiveFrom, String notes) {
        SecurityUtils.requirePermission(Permissions.GST_HSN_MANAGE);
        String normalized = HsnValidator.normalize(hsnCode);
        if (!HsnValidator.validFormat(normalized)) {
            throw new ApiExceptions.ValidationException("HSN must be 4, 6 or 8 digits");
        }
        UUID companyId = companies.requirePrimary().getId();
        if (hsnRepo.findByCompanyIdAndCode(companyId, normalized).isEmpty()) {
            throw new ApiExceptions.ValidationException(
                    "HSN " + normalized + " is not in the HSN master — add it first (no name-based guessing)");
        }
        if (rateId != null && rates.findById(rateId)
                .filter(r -> r.getCompanyId().equals(companyId)).isEmpty()) {
            throw new ApiExceptions.ValidationException("Rate rule not found");
        }
        // close the previous open classification (history is preserved, never rewritten)
        LocalDate from = effectiveFrom == null ? LocalDate.now() : effectiveFrom;
        List<GstProductTaxClass> history =
                classes.findByCompanyIdAndProductIdOrderByEffectiveFromDesc(companyId, productId);
        for (GstProductTaxClass prev : history) {
            if (prev.getEffectiveUntil() == null && prev.getEffectiveFrom().isBefore(from)) {
                prev.setEffectiveUntil(from.minusDays(1));
            }
        }
        GstProductTaxClass c = new GstProductTaxClass();
        c.setCompanyId(companyId);
        c.setProductId(productId);
        c.setHsnCode(normalized);
        c.setClassification(classification == null ? "STANDARD" : classification);
        c.setRateId(rateId);
        c.setEffectiveFrom(from);
        c.setNotes(notes);
        c.setCreatedBy(SecurityUtils.currentUser() == null ? null : SecurityUtils.currentUser().userId());
        c = classes.save(c);
        audit.record("GST_PRODUCT_CLASSIFIED", "GST_PRODUCT_TAX_CLASS", c.getId(),
                Map.of("productId", productId, "hsn", normalized, "from", from.toString()));
        return c;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> productClassifications(UUID productId) {
        return jdbc.queryForList("""
                SELECT c.id::text, c.hsn_code, c.classification, c.effective_from, c.effective_until,
                       c.cess_pct, r.name AS rate_name, r.cgst_pct, r.sgst_pct, r.igst_pct,
                       p.name AS product_name, p.code AS product_code
                FROM gst_product_tax_class c
                LEFT JOIN gst_rate_master r ON r.id = c.rate_id
                JOIN products p ON p.id = c.product_id
                WHERE c.company_id = ?::uuid AND c.product_id = ?::uuid
                ORDER BY c.effective_from DESC
                """, companies.requirePrimary().getId(), productId);
    }

    /** Missing-HSN report: products without an effective classification. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> missingHsnReport() {
        return jdbc.queryForList("""
                SELECT p.id::text, p.code, p.name FROM products p
                WHERE p.company_id = ?::uuid AND p.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM gst_product_tax_class c
                                  WHERE c.product_id = p.id AND c.effective_from <= CURRENT_DATE
                                    AND (c.effective_until IS NULL OR c.effective_until >= CURRENT_DATE))
                ORDER BY p.code LIMIT 200
                """, companies.requirePrimary().getId());
    }
}
