# GST ARCHITECTURE (M COLLECTION ERP — Phase 8)

## 1. Layering

```
Business documents (POS sale · wholesale invoice · GRN · supplier invoice · returns/notes)
        │  same-transaction capture (Phase 7 outbox events, exactly-once)
        ▼
gst_invoice_snapshots + gst_tax_line_items  (IMMUTABLE — never rewritten by later rate changes)
        │
        ├── GstTaxEngine ── gst_rate_master (effective-dated, Approved rules only)
        │        └── place-of-supply resolution (B2B registered state / B2C ship-to / zero-rated export)
        ├── ITC ledger (gst_purchase_records, classified — default PENDING_VERIFICATION)
        ├── GSTR-1 / GSTR-3B builders (gst_return_periods + gst_return_records, never auto-FILED)
        ├── GSTR-2B reconciliation (import + match + resolve)
        └── Compliance engine (gst_compliance_issues: GSTIN/HSN/rate/duplicate/rounding checks)
```

Accounting stays in Phase 7: the supplier-invoice event gains an optional tax split (Dr GRN-clearing net + Dr input CGST/SGST/IGST + Cr AP gross — absent fields = exact Phase 7 behavior); output tax already flows through `POS_SALE`, `WHOLESALE_INVOICE`, `POS_SALE/RETURN_POSTED`, `WHOLESALE_CREDIT_NOTE` events to accounts 2041–2043 (mappings remappable). `gst_account_mappings` mirrors the Phase 7 slots as the GST-facing layer.

## 2. Validation-first design

- `GstinValidator`: 15 chars, numeric state code, entity/PAN letters, 'Z' fixed position, mod-36 checksum — **format validity only**; `verification_status` (NOT_VERIFIED → FORMAT_VALIDATED → … → VERIFIED) is a separate field no local code can set to VERIFIED.
- HSN: 4/6/8-digit numeric format rules; missing/invalid HSN on a supply raises a compliance issue — supplies are never blocked or silently defaulted.
- No tax rate is invented: `gst_rate_master` ships EMPTY; only administrator-configured, approved, effective-on-date rules resolve. Source reference + verification status recorded on every rule.

## 3. Module map (new tables — V19; seeds — V20)

| Area | Tables |
|---|---|
| Configuration | gst_company_profiles, gst_registrations |
| Classification | gst_hsn_master, gst_product_tax_class (append-only history) |
| Rates | gst_rate_master |
| Snapshots | gst_invoice_snapshots, gst_tax_line_items |
| ITC | gst_purchase_records |
| Adjustments | gst_adjustment_documents (references existing POS/wholesale/purchase notes) |
| Returns | gst_return_periods, gst_return_records (status ≤ EXPORTED; FILING status attested) |
| 2B recon | gst_2b_imports, gst_2b_records, gst_reconciliation_records |
| E-invoice / E-way | gst_einvoice_records, gst_ewaybill_records (connector status NOT_CONFIGURED until credentials exist) |
| Compliance | gst_compliance_issues |
| Mappings | gst_account_mappings |

## 4. Return preparation

GSTR-1: B2B (registered recipients), B2C (large/small split by configured threshold), CDNR/CDNUR credit-debit notes, HSN summary, document summary. GSTR-3B: outward taxable/zero-rated/exempt/nil, reverse charge, ITC summary (eligible/pending/reversal), tax payable vs paid (paid amounts come only from explicit GST-payment records — never from accounting cash movements alone). Aggregation reads **POSTED** snapshots + APPROVED adjustments; drafts/cancelled documents are excluded and flagged as inconsistencies.

## 5. Honest-state guarantees

E-invoice/E-way connectors expose `NOT_CONFIGURED` until credentials are stored (Phase 6 credential vault pattern); generation endpoints return a precise configuration error instead of fabricating identifiers. IRN/ACK/EWB numbers enter the system ONLY from a stored IRP/portal response payload. Return `FILED` requires an operator-attested confirmation reference (audited) — never set by aggregation or export.
