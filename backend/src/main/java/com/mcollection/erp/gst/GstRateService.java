package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GST rate master lifecycle: DRAFT → PENDING_APPROVAL → APPROVED (usable for
 * posting when effective) → DISABLED/EXPIRED. Creator ≠ approver. Every change
 * is audited; no rate value is invented by the system.
 */
@Service
public class GstRateService {

    private final GstRateMasterRepository rates;
    private final CompanyRepository companies;
    private final AuditService audit;

    public GstRateService(GstRateMasterRepository rates, CompanyRepository companies, AuditService audit) {
        this.rates = rates;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional
    public GstRateMaster create(String name, String taxCategory, BigDecimal cgstPct, BigDecimal sgstPct,
                                BigDecimal igstPct, BigDecimal utgstPct, BigDecimal cessPct,
                                String supplyType, String taxTreatment, LocalDate effectiveFrom,
                                LocalDate effectiveUntil, String sourceReference) {
        SecurityUtils.requirePermission(Permissions.GST_RATE_MANAGE);
        validatePercentages(cgstPct, sgstPct, igstPct, utgstPct, cessPct);
        if (!List.of("ANY", "INTRA", "INTER").contains(supplyType)) {
            throw new ApiExceptions.ValidationException("supplyType must be ANY, INTRA or INTER");
        }
        if (!List.of("STANDARD", "EXEMPT", "NIL", "ZERO_RATED", "RCM").contains(taxTreatment)) {
            throw new ApiExceptions.ValidationException("Unsupported tax treatment");
        }
        if (effectiveFrom == null) {
            throw new ApiExceptions.ValidationException("effectiveFrom is required");
        }
        if (effectiveUntil != null && effectiveUntil.isBefore(effectiveFrom)) {
            throw new ApiExceptions.ValidationException("effectiveUntil cannot precede effectiveFrom");
        }
        GstRateMaster r = new GstRateMaster();
        r.setCompanyId(companies.requirePrimary().getId());
        r.setName(name);
        r.setTaxCategory(taxCategory);
        r.setCgstPct(nz(cgstPct));
        r.setSgstPct(nz(sgstPct));
        r.setIgstPct(nz(igstPct));
        r.setUtgstPct(nz(utgstPct));
        r.setCessPct(nz(cessPct));
        r.setSupplyType(supplyType);
        r.setTaxTreatment(taxTreatment);
        r.setEffectiveFrom(effectiveFrom);
        r.setEffectiveUntil(effectiveUntil);
        r.setSourceReference(sourceReference);
        r.setCreatedBy(SecurityUtils.currentUser().userId());
        r = rates.save(r);
        audit.record("GST_RATE_CREATED", "GST_RATE_MASTER", r.getId(),
                Map.of("name", name, "effectiveFrom", effectiveFrom.toString()));
        return r;
    }

    private void validatePercentages(BigDecimal... pct) {
        for (BigDecimal p : pct) {
            if (p != null && (p.signum() < 0 || p.compareTo(new BigDecimal("100")) > 0)) {
                throw new ApiExceptions.ValidationException("Tax percentages must be between 0 and 100");
            }
        }
        // structural consistency: intra (CGST+SGST) and inter (IGST) should agree
        BigDecimal cgst = nz(pct[0]).add(nz(pct[1]));
        if (nz(pct[2]).signum() > 0 && cgst.signum() > 0
                && nz(pct[2]).compareTo(cgst) != 0) {
            throw new ApiExceptions.ValidationException(
                    "IGST " + pct[2] + "% does not equal CGST+SGST " + cgst + "% — component consistency check");
        }
    }

    @Transactional
    public GstRateMaster submit(UUID id) {
        SecurityUtils.requirePermission(Permissions.GST_RATE_MANAGE);
        GstRateMaster r = require(id);
        if (!GstRateMaster.ST_DRAFT.equals(r.getStatus()) && !GstRateMaster.ST_DISABLED.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException("Only DRAFT/DISABLED rules can be submitted");
        }
        r.setStatus(GstRateMaster.ST_PENDING);
        return r;
    }

    @Transactional
    public GstRateMaster approve(UUID id) {
        SecurityUtils.requirePermission(Permissions.GST_RATE_APPROVE);
        GstRateMaster r = require(id);
        if (!GstRateMaster.ST_PENDING.equals(r.getStatus())) {
            throw new ApiExceptions.ValidationException("Only PENDING_APPROVAL rules can be approved");
        }
        UUID approver = SecurityUtils.currentUser().userId();
        if (r.getCreatedBy() != null && r.getCreatedBy().equals(approver)) {
            throw new ApiExceptions.ForbiddenException("Separation of duties: creator cannot approve");
        }
        r.setStatus(GstRateMaster.ST_APPROVED);
        r.setApprovedBy(approver);
        r.setApprovedAt(java.time.OffsetDateTime.now());
        audit.record("GST_RATE_APPROVED", "GST_RATE_MASTER", id, Map.of("name", r.getName()));
        return r;
    }

    @Transactional
    public GstRateMaster disable(UUID id, String reason) {
        SecurityUtils.requirePermission(Permissions.GST_RATE_APPROVE);
        GstRateMaster r = require(id);
        r.setStatus(GstRateMaster.ST_DISABLED);
        audit.record("GST_RATE_DISABLED", "GST_RATE_MASTER", id,
                Map.of("reason", String.valueOf(reason)));
        return r;
    }

    /** Mark expired rules (operator utility; the engine also checks dates). */
    @Transactional
    public int markExpired() {
        List<GstRateMaster> all = rates.findByCompanyIdOrderByEffectiveFromDesc(
                companies.requirePrimary().getId());
        int n = 0;
        LocalDate today = LocalDate.now();
        for (GstRateMaster r : all) {
            if (r.getEffectiveUntil() != null && r.getEffectiveUntil().isBefore(today)
                    && (GstRateMaster.ST_APPROVED.equals(r.getStatus()) || GstRateMaster.ST_ACTIVE.equals(r.getStatus()))) {
                r.setStatus(GstRateMaster.ST_EXPIRED);
                rates.save(r);
                n++;
            }
        }
        return n;
    }

    @Transactional(readOnly = true)
    public List<GstRateMaster> list() {
        return rates.findByCompanyIdOrderByEffectiveFromDesc(companies.requirePrimary().getId());
    }

    private GstRateMaster require(UUID id) {
        return rates.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Rate rule not found"));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
