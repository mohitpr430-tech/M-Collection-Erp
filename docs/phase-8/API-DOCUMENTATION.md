# API DOCUMENTATION (Phase 8 — GST & Tax Management)

Base `/api/v1/gst`. All endpoints RBAC-enforced server-side. Amounts are JSON numbers/strings resolved to BigDecimal server-side. **No endpoint fabricates official identifiers.**

## Configuration
| Method & path | Permission | Notes |
|---|---|---|
| GET `/configuration` | GST_VIEW | profile + registrations + account mappings |
| PUT `/configuration` | GST_CONFIGURATION_MANAGE | legal/trade name, PAN, state(+code), address, return frequency (MONTHLY/QUARTERLY/QRMP), composition flag, e-invoice/e-way applicability |
| POST `/registrations` | GST_REGISTRATION_MANAGE | GSTIN validated (format + mod-36 checksum) → stored as FORMAT_VALIDATED; duplicate 409 |
| POST `/registrations/{id}/verification` | GST_REGISTRATION_MANAGE | operator-only: VERIFICATION_PENDING / VERIFIED (official reference required) / INVALID / INACTIVE |
| POST `/account-mappings` | GST_CONFIGURATION_MANAGE | remap OUTPUT/INPUT CGST-SGST-IGST-CESS, GST_PAYABLE/RECEIVABLE, RCM_PAYABLE, ITC_REVERSAL, GST_ROUNDING |

## HSN, classification & rates
| Method & path | Permission | Notes |
|---|---|---|
| GET `/hsn?q` · POST `/hsn` · POST `/hsn/bulk` | GST_VIEW / GST_HSN_MANAGE | 4/6/8-digit codes with source reference; bulk import reports skipped duplicates |
| POST `/product-tax-class` | GST_HSN_MANAGE | effective-dated, append-only history (previous rows closed, never rewritten); HSN must exist in the master; rate optional |
| GET `/product-tax-class/{productId}` | GST_VIEW | classification history |
| GET `/reports/missing-hsn` | GST_COMPLIANCE_VIEW | active products without an effective classification |
| GET `/rates` · POST `/rates` | GST_VIEW / GST_RATE_MANAGE | component %s (CGST+SGST must equal IGST — 422 otherwise), supply type, treatment, effective window, source reference |
| POST `/rates/{id}/submit` · `/approve` · `/disable` | GST_RATE_MANAGE / GST_RATE_APPROVE | Draft → Pending Approval → Approved; **creator ≠ approver (403)** |

## Reports & dashboard
| Method & path | Permission | Notes |
|---|---|---|
| GET `/dashboard?from&to` | GST_VIEW | taxable sales, output components, ITC (total/eligible/pending), net liability **calculated** vs taxPaid, return/recon/e-inv/e-way statuses |
| GET `/sales-register?from&to` | GST_INVOICE_VIEW | from immutable snapshots with voucher references |
| GET `/purchase-register?period` | GST_INVOICE_VIEW | ITC ledger with eligibility + 2B recon status |
| GET `/credit-note-register?period` | GST_INVOICE_VIEW | sales/purchase credit-debit notes |

## Returns (preparation ≠ filing)
| Method & path | Permission | Notes |
|---|---|---|
| GET `/returns` · GET `/returns/{id}` | GST_VIEW | periods + aggregated sections |
| POST `/returns/prepare` | GST_RETURN_PREPARE | `{returnType: GSTR1|GSTR3B, period}` — aggregates POSTED snapshots + captured adjustments; validation findings set VALIDATION_FAILED |
| POST `/returns/{id}/approve` · `/export` | GST_RETURN_APPROVE / GST_RETURN_EXPORT | READY → APPROVED → EXPORTED (JSON artifact) |
| POST `/returns/{id}/waive` | GST_RETURN_APPROVE | waives a validation finding; mandatory justification note; waived findings stay in history and carry forward by code on re-prepare |
| POST `/returns/{id}/file-confirmation` | GST_RETURN_FILE_STATUS_UPDATE | **the only path to FILED** — requires an official confirmation reference (blank 422) |

## GSTR-2B reconciliation
| Method & path | Permission | Notes |
|---|---|---|
| POST `/2b/import` | GST_RECONCILIATION_MANAGE | JSON B2B rows; file-hash duplicate → 409; reconcile runs after import commits |
| GET `/2b/reconciliation?period` | GST_VIEW | MATCHED / PARTIALLY_MATCHED / MISSING_IN_BOOKS / MISSING_IN_2B / VALUE/TAX_MISMATCH with Σ diffs |
| POST `/2b/reconciliation/{id}/resolve` | GST_RECONCILIATION_MANAGE | note required (audited) |

## Compliance
| Method & path | Permission | Notes |
|---|---|---|
| POST `/compliance/scan` | GST_COMPLIANCE_VIEW | missing/invalid GSTIN, zero-tax-on-taxable, missing/invalid HSN, failed accounting events (e.g. duplicate supplier invoices) |
| GET `/compliance-issues` · POST `/{id}/resolve` | GST_COMPLIANCE_VIEW / RESOLVE | severity OPEN→RESOLVED/WAIVED with mandatory note |

## E-invoice & e-way bill (frameworks)
| Method & path | Permission | Notes |
|---|---|---|
| POST `/einvoice/{snapshotId}/generate` | GST_EINVOICE_MANAGE | eligibility checks (B2B + applicability flag); connector **NOT_CONFIGURED** → status FAILED with the precise reason — never a fabricated IRN |
| POST `/einvoice/{snapshotId}/irp-response` | GST_EINVOICE_MANAGE | stores an official IRP response (IRN + ack mandatory) → GENERATED |
| GET `/einvoice/{snapshotId}` · `/einvoice-register` | GST_VIEW | lifecycle + register |
| POST `/ewaybill/generate` | GST_EWAYBILL_MANAGE | applicability check (flag + value threshold); NOT_CONFIGURED → FAILED with reason; below threshold → ELIGIBLE (not applicable) |
| POST `/ewaybill/{id}/portal-response` · `/{id}/cancel` | GST_EWAYBILL_MANAGE | official EWB number storage / cancellation with reason |
| GET `/ewaybill/{id}` · `/ewaybill-register` | GST_VIEW | lifecycle + register |

## Cross-module integration
- Snapshots/adjustments/ITC records are captured **inside the Phase 7 outbox transaction** (UNIQUE(source, event) → exactly-once) — no separate capture path exists.
- Supplier-invoice recording accepts an optional preserved tax breakdown (`inputCgst/inputSgst/inputIgst`): the accounting event then posts net to GRN-clearing + input GST accounts + AP gross. Absent fields = exact Phase 7 behavior.
