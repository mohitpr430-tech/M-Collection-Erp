package com.mcollection.erp.gst;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Company GST profile + registrations + GST account mappings. A format-valid
 * GSTIN is recorded as FORMAT_VALIDATED — never VERIFIED (verification_status
 * changes to VERIFIED are operator-only and audited).
 */
@Service
public class GstConfigService {

    private final GstCompanyProfileRepository profiles;
    private final GstRegistrationRepository registrations;
    private final GstAccountMappingRepository mappings;
    private final CompanyRepository companies;
    private final AuditService audit;

    public GstConfigService(GstCompanyProfileRepository profiles, GstRegistrationRepository registrations,
                            GstAccountMappingRepository mappings, CompanyRepository companies, AuditService audit) {
        this.profiles = profiles;
        this.registrations = registrations;
        this.mappings = mappings;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional
    public GstCompanyProfile profile() {
        UUID companyId = companies.requirePrimary().getId();
        return profiles.findByCompanyId(companyId).orElseGet(() -> {
            GstCompanyProfile p = new GstCompanyProfile();
            p.setCompanyId(companyId);
            return profiles.save(p);
        });
    }

    @Transactional
    public GstCompanyProfile updateProfile(Map<String, Object> req) {
        SecurityUtils.requirePermission(Permissions.GST_CONFIGURATION_MANAGE);
        GstCompanyProfile p = profile();
        if (req.containsKey("legalName")) p.setLegalName((String) req.get("legalName"));
        if (req.containsKey("tradeName")) p.setTradeName((String) req.get("tradeName"));
        if (req.containsKey("pan")) p.setPan((String) req.get("pan"));
        if (req.containsKey("state")) p.setState((String) req.get("state"));
        if (req.containsKey("stateCode")) p.setStateCode((String) req.get("stateCode"));
        if (req.containsKey("registeredAddress")) p.setRegisteredAddress((String) req.get("registeredAddress"));
        if (req.containsKey("principalPlace")) p.setPrincipalPlace((String) req.get("principalPlace"));
        if (req.containsKey("returnFrequency")) {
            String f = (String) req.get("returnFrequency");
            if (!List.of("MONTHLY", "QUARTERLY", "QRMP").contains(f)) {
                throw new ApiExceptions.ValidationException("returnFrequency must be MONTHLY, QUARTERLY or QRMP");
            }
            p.setReturnFrequency(f);
        }
        if (req.containsKey("compositionScheme")) p.setCompositionScheme((Boolean) req.get("compositionScheme"));
        if (req.containsKey("einvoiceApplicable")) p.setEinvoiceApplicable((Boolean) req.get("einvoiceApplicable"));
        if (req.containsKey("ewaybillApplicable")) p.setEwaybillApplicable((Boolean) req.get("ewaybillApplicable"));
        audit.record("GST_PROFILE_UPDATED", "GST_COMPANY_PROFILE", p.getId(), Map.of());
        return p;
    }

    @Transactional
    public GstRegistration createRegistration(String gstin, String legalName, String tradeName,
                                               String registrationType, String state, String address,
                                               java.time.LocalDate registrationDate) {
        SecurityUtils.requirePermission(Permissions.GST_REGISTRATION_MANAGE);
        UUID companyId = companies.requirePrimary().getId();
        GstinValidator.Result v = GstinValidator.validate(gstin);
        if (!v.valid()) {
            throw new ApiExceptions.ValidationException(v.error());
        }
        String g = gstin.trim().toUpperCase();
        if (registrations.findByCompanyIdOrderByCreatedAtAsc(companyId).stream()
                .anyMatch(r -> r.getGstin().equals(g))) {
            throw new ApiExceptions.ConflictException("GSTIN already registered: " + g);
        }
        if (!List.of(GstRegistration.T_REGULAR, GstRegistration.T_COMPOSITION,
                GstRegistration.T_UNREGISTERED, GstRegistration.T_CONSUMER,
                GstRegistration.T_OTHER).contains(registrationType)) {
            throw new ApiExceptions.ValidationException("Unsupported registration type: " + registrationType);
        }
        GstRegistration r = new GstRegistration();
        r.setCompanyId(companyId);
        r.setGstin(g);
        r.setLegalName(legalName);
        r.setTradeName(tradeName);
        r.setRegistrationType(registrationType);
        r.setState(state);
        r.setStateCode(GstinValidator.stateCode(g));
        r.setAddress(address);
        r.setRegistrationDate(registrationDate);
        r.setVerificationStatus(GstRegistration.V_FORMAT_VALIDATED); // format ≠ verified
        r.setCreatedBy(SecurityUtils.currentUser().userId());
        r = registrations.save(r);
        audit.record("GST_REGISTRATION_CREATED", "GST_REGISTRATION", r.getId(),
                Map.of("gstin", g, "verificationStatus", r.getVerificationStatus(),
                        "note", "format validated only — not independently verified"));
        return r;
    }

    @Transactional
    public GstRegistration setVerificationStatus(UUID id, String status, String note) {
        SecurityUtils.requirePermission(Permissions.GST_REGISTRATION_MANAGE);
        if (!List.of(GstRegistration.V_VERIFICATION_PENDING, GstRegistration.V_VERIFIED,
                GstRegistration.V_INVALID, GstRegistration.V_INACTIVE).contains(status)) {
            throw new ApiExceptions.ValidationException("Operator may only set VERIFICATION_PENDING, VERIFIED, INVALID or INACTIVE");
        }
        GstRegistration r = registrations.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Registration not found"));
        if (GstRegistration.V_VERIFIED.equals(status)) {
            // verification requires an external confirmation reference (audit evidence)
            if (note == null || note.isBlank()) {
                throw new ApiExceptions.ValidationException(
                        "Setting VERIFIED requires an official confirmation reference in the note");
            }
        }
        r.setVerificationStatus(status);
        audit.record("GST_REGISTRATION_VERIFICATION_SET", "GST_REGISTRATION", id,
                Map.of("status", status, "note", String.valueOf(note)));
        return r;
    }

    @Transactional(readOnly = true)
    public List<GstRegistration> registrations() {
        return registrations.findByCompanyIdOrderByCreatedAtAsc(companies.requirePrimary().getId());
    }

    @Transactional(readOnly = true)
    public List<GstAccountMapping> mappings() {
        return mappings.findByCompanyId(companies.requirePrimary().getId());
    }

    @Transactional
    public GstAccountMapping upsertMapping(String key, String accountCode) {
        SecurityUtils.requirePermission(Permissions.GST_CONFIGURATION_MANAGE);
        List<String> allowed = List.of(GstAccountMapping.OUTPUT_CGST, GstAccountMapping.OUTPUT_SGST,
                GstAccountMapping.OUTPUT_IGST, GstAccountMapping.OUTPUT_CESS,
                GstAccountMapping.INPUT_CGST, GstAccountMapping.INPUT_SGST, GstAccountMapping.INPUT_IGST,
                GstAccountMapping.INPUT_CESS, GstAccountMapping.GST_PAYABLE, GstAccountMapping.GST_RECEIVABLE,
                GstAccountMapping.RCM_PAYABLE, GstAccountMapping.ITC_REVERSAL, GstAccountMapping.GST_ROUNDING);
        if (!allowed.contains(key)) {
            throw new ApiExceptions.ValidationException("Unknown mapping key: " + key);
        }
        GstAccountMapping m = mappings.findByCompanyIdAndMappingKey(companies.requirePrimary().getId(), key)
                .orElseGet(() -> {
                    GstAccountMapping n = new GstAccountMapping();
                    n.setCompanyId(companies.requirePrimary().getId());
                    n.setMappingKey(key);
                    return n;
                });
        m.setAccountCode(accountCode);
        m.setUpdatedBy(SecurityUtils.currentUser().userId());
        audit.record("GST_ACCOUNT_MAPPING_SET", "GST_ACCOUNT_MAPPING", m.getId(),
                Map.of("key", key, "accountCode", accountCode));
        return mappings.save(m);
    }

    /** Resolve a mapping key to a COA account code (throws when unset). */
    @Transactional(readOnly = true)
    public String mappingCode(String key) {
        return mappings.findByCompanyIdAndMappingKey(companies.requirePrimary().getId(), key)
                .map(GstAccountMapping::getAccountCode)
                .orElseThrow(() -> new ApiExceptions.ValidationException(
                        "GST account mapping not configured: " + key));
    }

    /** Default registration (first active), else null. */
    @Transactional(readOnly = true)
    public GstRegistration defaultRegistration() {
        return registrations.findByCompanyIdOrderByCreatedAtAsc(companies.requirePrimary().getId())
                .stream().filter(GstRegistration::isActive).findFirst().orElse(null);
    }
}
