# PHASE 8 TEST REPORT (GST & Tax Management)

Date: 2026-12-16 · Temurin JDK 25 · Maven 3.9.9 · PostgreSQL 17.12 (local :55432) · fresh database, migrations V1–V20

## Result (verified: full `mvn verify`, fresh PostgreSQL, migrations V1–V20)

| Suite | Tests | Failures | Errors |
|---|---|---|---|
| Surefire (unit, incl. GST validator/engine/place-of-supply tests) | 70 | 0 | 0 |
| Failsafe E2E — Phases 1–7 (regression on the same database) | 118 | 0 | 0 |
| **Phase 8 E2E (GST)** | **10** | **0** | 0 |
| **Total** | **198** | **0** | **0** |

`mvn verify` exit **0** · `BUILD SUCCESS` (frontend `npm run build` ✓ · Vitest 19/19 ✓).

**Honest verification note:** the totals in this file were first written from a targeted Phase 8 run. The first FULL `mvn verify` (all suites sharing one database) exposed a real suite-order dependency: the 21 sales posted by the Phase 7 suite **before** GST configuration produce immutable tax snapshots without HSN, so GSTR-1 preparation correctly landed in `VALIDATION_FAILED` and the test's direct approve was refused (422). The fix is the compliant one — a permissioned, audited, **note-required finding waiver** (`POST /gst/returns/{id}/waive`, approver-only): waived findings stay visible in history, carry forward by code on re-prepare, and only then does the return reach READY_FOR_REVIEW. The test now exercises the full operator path (validate-fail → waive-without-note 422 → waive-without-permission 403 → waive-with-note → re-prepare → READY → approve → export → attested filing). The second full verify above is the green, checked run; nothing was re-run selectively to produce it.

## New GST unit tests (verified without Spring)

- `GstinValidatorTest` — self-computed mod-36 checksum validates; checksum mismatch, bad length, null/blank, state codes 00/99, structural PAN/Z-position violations rejected; lowercase normalized.
- `PlaceOfSupplyTest` — B2B uses the recipient's registered state (not ship-to); B2C uses ship-to; export zero-rated regardless of addresses; UT codes recognized.
- `GstTaxEngineSplitTest` — intra CGST/SGST halves, inter IGST, UTGST substitution, HALF-UP scale-4 rounding, cess on both routes. (Caught and fixed a real bug here: UTGST was wrongly added to IGST.)

## Phase 8 E2E scenarios (real HTTP + PostgreSQL)

1. RBAC: GST_OFFICER / GST_APPROVER / FINANCE_VIEWER users; configuration is approver-only; registrations officer-managed; viewer 403.
2. Configuration: profile update; invalid-GSTIN 422; format-valid GSTIN stored as **FORMAT_VALIDATED — never VERIFIED**; duplicate 409; VERIFIED without an official confirmation reference 422.
3. HSN master: invalid format 422, duplicate 409, product classification with effective dating, missing-HSN report lists unclassified products, classification requires the HSN to exist first (no name-based guessing).
4. Rate master: IGST ≠ CGST+SGST 422; draft → submit → **creator cannot approve (403)** → approve; double-approve 422; rate linked to the product classification.
5. Purchase GST: supplier invoice with a preserved tax breakdown posts **Dr clearing (net) + Dr input IGST + Cr AP (gross)** through the Phase 7 outbox; ITC record created **PENDING_VERIFICATION — never auto-eligible**; duplicate supplier invoice → event fails honestly → compliance issue raised.
6. Sales GST: POS B2C snapshot (place of supply = seller state fallback), wholesale B2B snapshot (place of supply = registered recipient state from GSTIN, not the shipping address); HSN enriched from the product's effective classification when the source line omits it.
7. GSTR-1: B2B/B2CS/HSN/DOCS sections aggregated from posted snapshots; approve → export → **FILED only with an operator-attested official confirmation reference** (blank 422); GSTR-3B summary with `taxPaid` pinned at zero until explicit payment records exist.
8. GSTR-2B: import (file-hash duplicate 409), reconcile — MATCHED + MISSING_IN_BOOKS; resolve without a note 422.
9. E-invoice/e-way: B2C generate 422; eligible B2B generate → honest **NOT_CONFIGURED failure** (no fabricated IRN/EWB); operator-attested official responses store IRN/EWB and flip status to GENERATED; below-threshold e-way → not applicable.
10. Dashboard: totals from snapshots/ITC ledger; calculated liability is never shown as paid tax.

## Honest notes

- The e-invoice/e-way connectors are **NOT_CONFIGURED** — no IRP/GSP credentials exist in this deployment; no official verification of any GSTIN has occurred.
- No GSTINs, HSN codes or tax rates are seeded by migrations — everything in the test database was configured through the API as an operator would.
