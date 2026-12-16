# PHASE-8 AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Baseline: `main` @ `59f7060` (Phases 1–7 committed; Phase 7 E2E suite present, verification re-running after sandbox recycle)

## 1. Verified GST-relevant state (inspected, not assumed)

| Module | Contract used by Phase 8 | Status |
|---|---|---|
| `pos/PosSettings` | `gst_enabled`, `seller_state`, `default_gst_rate_percent`, `prices_tax_inclusive` — Phase 4 GST foundation | ✅ reused |
| `pos/TaxMath` | `lineTax` → CGST/SGST/IGST split by intra/inter-state; `grandTotal`, `changeDue` | ✅ reused (Phase 8 engine supersedes single-rate fallback, never edits it) |
| `sales/Sale` + `SaleItem` | preserved per-line `taxable_value`, `cgst`, `sgst`, `igst`, `line_total`, `hsn` — the snapshot source for POS | ✅ reused |
| `wholesale` invoices/credit notes | subtotal, discount_total, cgst/sgst/igst totals, credit-note `tax_adjustment` | ✅ reused |
| `purchase` GRN + `payable` | `unitCostNet` excludes recoverable input tax (LANDED_COST_POLICY.md); `supplier_invoice_references` is the supplier-invoice evidence | ✅ reused |
| `accounting` (Phase 7) | output GST accounts 2041–2043 + input placeholders 1071–1073 seeded; `accounting_source_mappings` slots OUT_CGST/OUT_SGST/OUT_IGST; finance_settings carries all GST account codes | ✅ reused |
| Phase 7 outbox | `accounting_events` exactly-once posting — Phase 8 tax split rides the same `SUPPLIER_INVOICE/RECORDED` event | ✅ reused |
| `audit/AuditService`, RBAC, DocNumberService | rate/registration/return lifecycle audit, GST permissions, adjustment numbering | ✅ reused |

## 2. Gaps and dispositions

| ID | Gap | Disposition |
|---|---|---|
| P8-01 | No GSTIN validation anywhere; customers/suppliers store only free-form state | `GstinValidator` (15-char format + state code + entity code + mod-36 checksum) — **format validation ≠ registration verification**; verification_status stays NOT_VERIFIED until an authorized lookup confirms |
| P8-02 | No HSN master; product master has no HSN/tax classification | `gst_hsn_master` + effective-dated `gst_product_tax_class`; missing-HSN becomes a compliance issue, never a silent default |
| P8-03 | POS uses a single configured default rate (Phase 4 foundation); no effective-dated rate master | `gst_rate_master` with Draft→Pending Approval→Approved→Active→Expired lifecycle; engine resolves Approved+effective rules; **seed ships with NO rates** — administrators configure actual rates from official notifications |
| P8-04 | Purchases do not track input tax split (net capitalized; tax sits in GRN-clearing excess) | supplier-invoice recording extended to carry optional tax breakdown → Phase 7 event posts Dr clearing (net) + Dr input CGST/SGST/IGST + Cr AP (gross) — clears the clearing exactly; ITC ledger classified (default PENDING_VERIFICATION, never auto-eligible) |
| P8-05 | No returns preparation, 2B recon, e-invoice/e-way | GSTR-1/3B builders from posted snapshots + approved adjustments; 2B import + matching; e-invoice/e-way **frameworks** with NOT_CONFIGURED connector status — no IRN/AWB numbers can ever be fabricated |
| P8-06 | Playwright absent | API-level E2E + Vitest (same disposition as Phases 5–7) |

## 3. Architecture decisions

1. **Snapshots are immutable**: every completed supply writes `gst_invoice_snapshots` + `gst_tax_line_items` transactionally (via the Phase 7 outbox events, exactly-once); later rate changes never rewrite them.
2. **One tax engine, two consumers**: POS keeps its synchronous TaxMath (Phase 4 behavior preserved) and also captures a snapshot; the Phase 8 engine validates/calculates from effective-dated rules and is the reference for wholesale/e-commerce/returns data.
3. **Place of supply** follows the applicable rules (registered recipient's state for B2B; ship-to for B2C intra/inter-state determination; zero-rated exports) — never a bare shipping-address lookup.
4. **Returns are preparation only**: statuses stop at Exported; FILED requires explicit operator attestation of an official filing confirmation (audited) — never auto-set.
5. Spring Boot stays 4.1.3 (repo pin), Redis/RabbitMQ still unused at this scale (documented since Phase 3).

## 4. Phase 7 preservation check

Phase 7 E2E suite (`Phase7FinanceEndToEndIntegrationTest`, 14 scenarios) must stay green after Phase 8 migrations; the GST supplier-invoice tax split is additive payload fields (absent = exact Phase 7 behavior).
