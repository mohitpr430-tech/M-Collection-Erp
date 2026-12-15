package com.mcollection.erp.supplier;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.DocNumberService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.storage.StorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class SupplierService {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_INACTIVE = "INACTIVE";
    public static final String STATUS_BLOCKED = "BLOCKED";

    public static final List<String> SUPPLIER_TYPES =
            List.of("MANUFACTURER", "WHOLESALER", "DISTRIBUTOR", "IMPORTER");
    public static final List<String> ORIGINS = List.of("CHINA", "INDIA", "OTHER");
    public static final List<String> DOC_TYPES =
            List.of("GST_CERT", "PAN_CARD", "AGREEMENT", "MSME", "BANK_DETAILS", "OTHER");

    private static final Pattern GSTIN_IN = Pattern.compile(
            "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][A-Z0-9]Z[0-9A-Z]$");
    private static final Pattern PAN_IN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final long MAX_DOC_BYTES = 10L * 1024 * 1024;

    private final SupplierRepository suppliers;
    private final SupplierContactRepository contacts;
    private final SupplierAddressRepository addresses;
    private final SupplierDocumentRepository documents;
    private final CompanyRepository companies;
    private final DocNumberService docNumbers;
    private final AuditService audit;
    private final StorageService storage;
    private final JdbcTemplate jdbc;

    public SupplierService(SupplierRepository suppliers, SupplierContactRepository contacts,
                           SupplierAddressRepository addresses, SupplierDocumentRepository documents,
                           CompanyRepository companies, DocNumberService docNumbers,
                           AuditService audit, StorageService storage, JdbcTemplate jdbc) {
        this.suppliers = suppliers;
        this.contacts = contacts;
        this.addresses = addresses;
        this.documents = documents;
        this.companies = companies;
        this.docNumbers = docNumbers;
        this.audit = audit;
        this.storage = storage;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ CRUD

    @Transactional
    public SupplierDtos.View create(SupplierDtos.CreateRequest req) {
        validateTaxIds(req.country(), req.gstin(), req.pan());
        UUID companyId = companies.requirePrimary().getId();
        if (req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Supplier name is required");
        }
        if (suppliers.existsByName(companyId, req.name().trim())) {
            throw new ApiExceptions.ConflictException("A supplier with this name already exists");
        }

        Supplier s = new Supplier();
        s.setCompanyId(companyId);
        s.setCode(docNumbers.next("SUP"));
        applyMasterFields(s, req.name(), req.supplierType(), req.origin(), req.contactPerson(),
                req.mobile(), req.whatsapp(), req.email(), req.addressLine(), req.city(), req.state(),
                req.country(), req.gstin(), req.pan(), req.paymentTerms(), req.creditLimit(), req.notes());
        s.setOpeningBalance(nz(req.openingBalance()));
        var actor = SecurityUtils.requireUser();
        s.setCreatedBy(actor.userId());
        s.setUpdatedBy(actor.userId());
        s = suppliers.saveAndFlush(s); // flush: the opening-balance txn has an FK to this row
        if (req.openingBalance() != null && req.openingBalance().signum() != 0) {
            // seed the supplier balance ledger so outstanding = opening + Σ transactions
            jdbc.update("""
                    INSERT INTO supplier_balance_transactions
                        (company_id, supplier_id, txn_type, amount, reference_type, txn_date, created_by)
                    VALUES (?, ?, 'OPENING_BALANCE', ?, 'SUPPLIER', CURRENT_DATE, ?)
                    """, companyId, s.getId(), req.openingBalance(), actor.userId());
        }
        replaceChildren(s.getId(), req.contacts(), req.addresses());
        audit.record("SUPPLIER_CREATED", "SUPPLIER", s.getId(),
                Map.of("code", s.getCode(), "name", s.getName(), "origin", s.getOrigin()));
        return toView(s);
    }

    @Transactional
    public SupplierDtos.View update(UUID id, Long version, SupplierDtos.UpdateRequest req) {
        Supplier s = requireSupplier(id);
        if (version != null && s.getVersion() != version) {
            throw new ApiExceptions.ConflictException("Supplier was modified by someone else — reload");
        }
        if (req.gstin() != null || req.pan() != null) {
            validateTaxIds(req.country() != null ? req.country() : s.getCountry(), req.gstin(), req.pan());
        }
        UUID companyId = s.getCompanyId();
        {
            // duplicate-name guard (excluding this supplier)
            Integer dup = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM suppliers WHERE company_id = ? AND lower(name) = lower(?) AND id <> ?",
                    Integer.class, companyId, req.name().trim(), id);
            if (dup != null && dup > 0) {
                throw new ApiExceptions.ConflictException("A supplier with this name already exists");
            }
        }
        applyMasterFields(s, req.name(), req.supplierType(), req.origin(), req.contactPerson(),
                req.mobile(), req.whatsapp(), req.email(), req.addressLine(), req.city(), req.state(),
                req.country(), req.gstin(), req.pan(), req.paymentTerms(), req.creditLimit(), req.notes());
        var actor = SecurityUtils.requireUser();
        s.setUpdatedBy(actor.userId());
        s = suppliers.save(s);
        replaceChildren(s.getId(), req.contacts(), req.addresses());
        audit.record("SUPPLIER_UPDATED", "SUPPLIER", s.getId(),
                Map.of("code", s.getCode(), "name", s.getName()));
        return toView(s);
    }

    @Transactional
    public SupplierDtos.View setStatus(UUID id, String status, String reason) {
        Supplier s = requireSupplier(id);
        if (!List.of(STATUS_ACTIVE, STATUS_INACTIVE, STATUS_BLOCKED).contains(status)) {
            throw new ApiExceptions.ValidationException("status must be ACTIVE, INACTIVE or BLOCKED");
        }
        String previous = s.getStatus();
        s.setStatus(status);
        s.setUpdatedBy(SecurityUtils.requireUser().userId());
        s = suppliers.save(s);
        audit.record("SUPPLIER_STATUS_CHANGED", "SUPPLIER", s.getId(),
                Map.of("code", s.getCode(), "from", previous, "to", status,
                        "reason", reason == null ? "" : reason));
        return toView(s);
    }

    @Transactional
    public SupplierDtos.View archive(UUID id) {
        Supplier s = requireSupplier(id);
        Integer openDocs = jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM purchase_orders WHERE supplier_id = ?
                        AND status NOT IN ('CANCELLED','CLOSED','REJECTED'))
                     + (SELECT COUNT(*) FROM purchase_returns WHERE supplier_id = ? AND status IN ('DRAFT','APPROVED'))
                """, Integer.class, id, id);
        if (openDocs != null && openDocs > 0) {
            throw new ApiExceptions.ValidationException(
                    "Supplier has open purchase documents — cancel/close them before archiving");
        }
        s.setStatus(STATUS_INACTIVE);
        s.setArchivedAt(java.time.OffsetDateTime.now());
        s.setUpdatedBy(SecurityUtils.requireUser().userId());
        s = suppliers.save(s);
        audit.record("SUPPLIER_ARCHIVED", "SUPPLIER", s.getId(), Map.of("code", s.getCode()));
        return toView(s);
    }

    // ------------------------------------------------------------------ reads

    public Page<Supplier> search(String q, String type, String origin, String status,
                                 String country, int page, int size) {
        UUID companyId = companies.requirePrimary().getId();
        return suppliers.search(companyId, blankToNull(q), blankToNull(type), blankToNull(origin),
                blankToNull(status), blankToNull(country), PageRequest.of(page, Math.min(size, 100)));
    }

    public SupplierDtos.View get(UUID id) {
        return toView(requireSupplier(id));
    }

    public Supplier requireSupplier(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        return suppliers.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Supplier not found"));
    }

    /** Aggregated real-transaction timeline: POs, GRNs, returns, credit notes, invoice refs. */
    public SupplierDtos.HistoryPage history(UUID supplierId, int page, int size) {
        requireSupplier(supplierId);
        int limit = Math.min(size, 100);
        int offset = page * limit;
        List<SupplierDtos.PurchaseHistoryRow> rows = new ArrayList<>();
        Long total = jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM purchase_orders WHERE supplier_id = ?)
                     + (SELECT COUNT(*) FROM goods_receipts WHERE supplier_id = ?)
                     + (SELECT COUNT(*) FROM purchase_returns WHERE supplier_id = ?)
                     + (SELECT COUNT(*) FROM supplier_credit_notes WHERE supplier_id = ?)
                     + (SELECT COUNT(*) FROM supplier_invoice_references WHERE supplier_id = ?)
                """, Long.class, supplierId, supplierId, supplierId, supplierId, supplierId);
        jdbc.query("""
                SELECT * FROM (
                    SELECT 'PURCHASE_ORDER' AS doc_type, po_number AS doc_no, status, order_date::date AS doc_date,
                           grand_total AS amount, id::text AS doc_id FROM purchase_orders WHERE supplier_id = ?
                    UNION ALL
                    SELECT 'GRN', grn_number, status, receipt_date::date, 0, id::text FROM goods_receipts WHERE supplier_id = ?
                    UNION ALL
                    SELECT 'PURCHASE_RETURN', return_no, status, created_at::date, 0, id::text FROM purchase_returns WHERE supplier_id = ?
                    UNION ALL
                    SELECT 'CREDIT_NOTE', credit_note_no, status, issue_date::date, amount, id::text FROM supplier_credit_notes WHERE supplier_id = ?
                    UNION ALL
                    SELECT 'INVOICE', invoice_no, status, invoice_date::date, invoice_amount, id::text FROM supplier_invoice_references WHERE supplier_id = ?
                ) h ORDER BY doc_date DESC, doc_no DESC LIMIT ? OFFSET ?
                """, (rs, i) -> new SupplierDtos.PurchaseHistoryRow(
                        rs.getString("doc_type"), rs.getString("doc_no"), rs.getString("status"),
                        rs.getDate("doc_date").toLocalDate(),
                        rs.getBigDecimal("amount") == null ? BigDecimal.ZERO : rs.getBigDecimal("amount"),
                        UUID.fromString(rs.getString("doc_id"))),
                supplierId, supplierId, supplierId, supplierId, supplierId, limit, offset)
                .forEach(rows::add);
        return new SupplierDtos.HistoryPage(rows, total == null ? 0 : total, page, limit);
    }

    /** Outstanding = opening balance + Σ signed ledger transactions + open invoice references. */
    @Transactional(readOnly = true)
    public SupplierDtos.OutstandingView outstanding(UUID supplierId) {
        Supplier s = requireSupplier(supplierId);
        BigDecimal ledger = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM supplier_balance_transactions WHERE supplier_id = ?",
                BigDecimal.class, supplierId);
        BigDecimal openInvoices = jdbc.queryForObject("""
                SELECT COALESCE(SUM(invoice_amount - advance_amount - credit_note_amount - paid_amount), 0)
                FROM supplier_invoice_references WHERE supplier_id = ? AND status IN ('OPEN','PART_PAID')
                """, BigDecimal.class, supplierId);
        List<Map<String, Object>> invoices = jdbc.queryForList("""
                SELECT id::text, invoice_no, invoice_date::date AS invoice_date, due_date::date AS due_date,
                       invoice_amount, advance_amount, credit_note_amount, paid_amount,
                       (invoice_amount - advance_amount - credit_note_amount - paid_amount) AS remaining, status
                FROM supplier_invoice_references WHERE supplier_id = ? AND status IN ('OPEN','PART_PAID')
                ORDER BY invoice_date DESC LIMIT 50
                """, supplierId);
        BigDecimal ledgerTotal = ledger == null ? BigDecimal.ZERO : ledger;
        return new SupplierDtos.OutstandingView(s.getId(), s.getCode(), s.getName(),
                s.getOpeningBalance(), ledgerTotal,
                s.getOpeningBalance().add(ledgerTotal),
                openInvoices == null ? BigDecimal.ZERO : openInvoices, invoices);
    }

    // ------------------------------------------------------------- documents

    @Transactional
    public SupplierDtos.DocumentView addDocument(UUID supplierId, String docType,
                                                 String fileName, String mimeType, byte[] data) {
        Supplier s = requireSupplier(supplierId);
        if (!DOC_TYPES.contains(docType)) {
            throw new ApiExceptions.ValidationException("docType must be one of " + DOC_TYPES);
        }
        if (data == null || data.length == 0) throw new ApiExceptions.ValidationException("Empty file");
        if (data.length > MAX_DOC_BYTES) throw new ApiExceptions.ValidationException("File exceeds 10 MB");
        if (fileName != null && fileName.toLowerCase().matches(".*\\.(exe|bat|sh|dll|js|vbs)$")) {
            throw new ApiExceptions.ValidationException("Executable files are not allowed");
        }
        String sha256 = sha256Hex(data);
        String key = storage.store("supplier-docs/" + s.getId(), fileName,
                new java.io.ByteArrayInputStream(data));
        var actor = SecurityUtils.requireUser();
        SupplierDocument d = new SupplierDocument();
        d.setSupplierId(s.getId());
        d.setDocType(docType);
        d.setFileName(fileName == null ? "document" : fileName);
        d.setMimeType(mimeType == null ? "application/octet-stream" : mimeType);
        d.setSizeBytes(data.length);
        d.setSha256(sha256);
        d.setStorageKey(key);
        d.setUploadedBy(actor.userId());
        d = documents.save(d);
        audit.record("SUPPLIER_DOCUMENT_UPLOADED", "SUPPLIER_DOCUMENT", d.getId(),
                Map.of("supplierId", s.getId().toString(), "docType", docType, "file", d.getFileName()));
        return new SupplierDtos.DocumentView(d.getId(), d.getDocType(), d.getFileName(),
                d.getMimeType(), d.getSizeBytes(), d.getCreatedAt());
    }

    public List<SupplierDtos.DocumentView> documents(UUID supplierId) {
        requireSupplier(supplierId);
        return documents.findBySupplierIdOrderByCreatedAtAsc(supplierId).stream()
                .map(d -> new SupplierDtos.DocumentView(d.getId(), d.getDocType(), d.getFileName(),
                        d.getMimeType(), d.getSizeBytes(), d.getCreatedAt()))
                .toList();
    }

    public SupplierDocument documentMeta(UUID docId) {
        return documents.findById(docId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Document not found"));
    }

    @Transactional
    public void deleteDocument(UUID docId) {
        SupplierDocument d = documentMeta(docId);
        requireSupplier(d.getSupplierId()); // tenant check
        documents.delete(d);
        audit.record("SUPPLIER_DOCUMENT_DELETED", "SUPPLIER_DOCUMENT", docId,
                Map.of("supplierId", d.getSupplierId().toString(), "file", d.getFileName()));
    }

    public java.io.InputStream openDocument(SupplierDocument d) {
        return storage.open(d.getStorageKey());
    }

    // -------------------------------------------------------------- internals

    private void replaceChildren(UUID supplierId,
                                 List<SupplierDtos.ContactRequest> reqContacts,
                                 List<SupplierDtos.AddressRequest> reqAddresses) {
        contacts.deleteBySupplierId(supplierId);
        addresses.deleteBySupplierId(supplierId);
        if (reqContacts != null) {
            boolean anyPrimary = reqContacts.stream().anyMatch(c -> Boolean.TRUE.equals(c.primary()));
            for (int i = 0; i < reqContacts.size(); i++) {
                SupplierDtos.ContactRequest c = reqContacts.get(i);
                if (c.name() == null || c.name().isBlank()) continue;
                SupplierContact sc = new SupplierContact();
                sc.setSupplierId(supplierId);
                sc.setName(c.name());
                sc.setDesignation(c.designation());
                sc.setMobile(c.mobile());
                sc.setWhatsapp(c.whatsapp());
                sc.setEmail(c.email());
                sc.setPrimary(Boolean.TRUE.equals(c.primary()) || (!anyPrimary && i == 0));
                contacts.save(sc);
            }
        }
        if (reqAddresses != null) {
            boolean anyDefault = reqAddresses.stream().anyMatch(a -> Boolean.TRUE.equals(a.defaultAddress()));
            for (int i = 0; i < reqAddresses.size(); i++) {
                SupplierDtos.AddressRequest a = reqAddresses.get(i);
                SupplierAddress sa = new SupplierAddress();
                sa.setSupplierId(supplierId);
                sa.setLabel(a.label() == null ? "BILLING" : a.label());
                sa.setAddressLine(a.addressLine());
                sa.setCity(a.city());
                sa.setState(a.state());
                sa.setCountry(a.country() == null ? "INDIA" : a.country());
                sa.setPincode(a.pincode());
                sa.setDefaultAddress(Boolean.TRUE.equals(a.defaultAddress()) || (!anyDefault && i == 0));
                addresses.save(sa);
            }
        }
    }

    private void applyMasterFields(Supplier s, String name, String supplierType, String origin,
                                   String contactPerson, String mobile, String whatsapp, String email,
                                   String addressLine, String city, String state, String country,
                                   String gstin, String pan, String paymentTerms,
                                   BigDecimal creditLimit, String notes) {
        if (!SUPPLIER_TYPES.contains(supplierType)) {
            throw new ApiExceptions.ValidationException("supplierType must be one of " + SUPPLIER_TYPES);
        }
        if (!ORIGINS.contains(origin)) {
            throw new ApiExceptions.ValidationException("origin must be one of " + ORIGINS);
        }
        s.setName(name.trim());
        s.setSupplierType(supplierType);
        s.setOrigin(origin);
        s.setContactPerson(contactPerson);
        s.setMobile(mobile);
        s.setWhatsapp(whatsapp);
        s.setEmail(email);
        s.setAddressLine(addressLine);
        s.setCity(city);
        s.setState(state);
        s.setCountry(country == null || country.isBlank() ? "INDIA" : country.trim());
        // Foreign suppliers may carry their own tax ids without Indian format validation
        s.setGstin(gstin == null || gstin.isBlank() ? null : gstin.trim().toUpperCase());
        s.setPan(pan == null || pan.isBlank() ? null : pan.trim().toUpperCase());
        s.setPaymentTerms(paymentTerms);
        if (creditLimit != null) {
            if (creditLimit.signum() < 0) {
                throw new ApiExceptions.ValidationException("creditLimit cannot be negative");
            }
            s.setCreditLimit(creditLimit);
        }
        s.setNotes(notes);
    }

    /** Indian tax-id formats are enforced ONLY for domestic suppliers (country=INDIA). */
    private void validateTaxIds(String country, String gstin, String pan) {
        boolean india = "INDIA".equalsIgnoreCase(country == null ? "INDIA" : country.trim());
        if (india) {
            if (gstin != null && !gstin.isBlank() && !GSTIN_IN.matcher(gstin.trim().toUpperCase()).matches()) {
                throw new ApiExceptions.ValidationException(
                        "Invalid GSTIN format for an Indian supplier (e.g. 27ABCDE1234F1Z5)");
            }
            if (pan != null && !pan.isBlank() && !PAN_IN.matcher(pan.trim().toUpperCase()).matches()) {
                throw new ApiExceptions.ValidationException(
                        "Invalid PAN format for an Indian supplier (e.g. ABCDE1234F)");
            }
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private SupplierDtos.View toView(Supplier s) {
        List<SupplierDtos.ContactView> cs = contacts.findBySupplierIdOrderByCreatedAtAsc(s.getId())
                .stream().map(c -> new SupplierDtos.ContactView(c.getId(), c.getName(), c.getDesignation(),
                        c.getMobile(), c.getWhatsapp(), c.getEmail(), c.isPrimary()))
                .toList();
        List<SupplierDtos.AddressView> as = addresses.findBySupplierIdOrderByCreatedAtAsc(s.getId())
                .stream().map(a -> new SupplierDtos.AddressView(a.getId(), a.getLabel(), a.getAddressLine(),
                        a.getCity(), a.getState(), a.getCountry(), a.getPincode(), a.isDefaultAddress()))
                .toList();
        return new SupplierDtos.View(s.getId(), s.getCode(), s.getName(), s.getSupplierType(), s.getOrigin(),
                s.getContactPerson(), s.getMobile(), s.getWhatsapp(), s.getEmail(),
                s.getAddressLine(), s.getCity(), s.getState(), s.getCountry(),
                s.getGstin(), s.getPan(), s.getPaymentTerms(),
                s.getCreditLimit(), s.getOpeningBalance(), s.getNotes(),
                s.getStatus(), s.getArchivedAt(), s.getVersion(), cs, as);
    }
}
