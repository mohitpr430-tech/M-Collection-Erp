# KNOWN ISSUES & EXTERNAL DEPENDENCIES (Phase 8)

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| P8-K01 | high | **No official GSTN/IRP/e-way-bill connectivity.** GSTIN verification, e-invoice IRN generation and e-way bill generation all require authorized credentials (GSP/IRP). The frameworks, records, lifecycle states and attested-response paths are implemented; connectors are NOT_CONFIGURED | NEEDS CREDENTIALS — store authorized credentials, wire the connector implementation behind the existing record lifecycle; nothing else needs to change |
| P8-K02 | high | Credit-note (CDNR) tax splits carry the whole tax adjustment on the first output component (Output CGST) where the source preserved only a total | Phase 7 limitation inherited; per-component CDNR arrives with line-level preserved breakdowns |
| P8-K03 | medium | GSTR-1 sections implemented: B2B, B2CL, B2CS, CDNR, HSN, DOCS. Not yet modelled: nil/exempt supplies (treatment exists in the rate master, aggregation pending real exempt supplies), advances received (Section 11A), amendments of prior-period documents | Deferred until the business actually has such supplies — no fabricated rows are emitted |
| P8-K04 | medium | GSTR-9 annual return: only preparatory data paths (the same aggregations) — no dedicated Section-wise table | Deferred (brief: "where applicable") |
| P8-K05 | low | Reverse-charge (RCM) flows: rate treatment + mapping key exist (RCM_PAYABLE); no self-invoice workflow yet | Deferred until RCM purchases occur |
| P8-K06 | low | GST payment register: `taxPaid` is pinned at zero until an explicit GST-payment record feature lands (Phase 9+); liability is calculated only | Documented; dashboard distinguishes calculated vs paid |
| P8-K07 | low | POS keeps its Phase 4 synchronous TaxMath with a single configured default rate; the Phase 8 engine is the reference for wholesale/e-commerce/returns. Convergence: the product classification + effective rate resolution will replace the default-rate fallback in a later hardening phase | Documented, no divergence in totals (both derive from preserved per-line fields) |
| P8-K08 | info | Playwright browser E2E absent (no browser toolchain) | API-level E2E + Vitest (same disposition as Phases 5–7) |
| P8-K09 | info | E-commerce snapshots: online sales currently reach the GST layer through wholesale/POS flows; channel-order revenue recognition stays OFF until live channels exist (Phase 6 disposition) | Inherited |

## Official dependencies (explicitly NOT verified)

- GSTIN verification (GSTN public search / authorized GSP lookup) — **not performed**; all stored GSTINs are FORMAT_VALIDATED only.
- E-invoicing (IRP under the applicable nominating body) — **not connected**.
- E-way bill (EWB portal) — **not connected**.
- Return filing (GST portal) — **never performed by this system**; FILED statuses require an operator-attested official reference.
