# PROCUREMENT TEST PLAN & RESULTS (M COLLECTION ERP — Phase 3)

## 1. Strategy

- **Unit** (JUnit 5, no Spring): pure procurement math — `WacMathTest`, `LandedCostAllocatorTest` (+ existing Phase 1/2 unit suites as regression).
- **Integration** (JUnit 5 + real HTTP on a random port + **PostgreSQL**: Testcontainers in CI, portable PG 17 via `MC_IT_PG_URL` locally): `Phase3EndToEndIntegrationTest` — ordered scenario covering the approved brief's §20 matrix. Phase 1/2 suites run in the same build as regression, in deterministic (alphabetical) order.
- **Frontend** (Vitest + Testing Library): design-system contract tests + pure-logic tests.

## 2. Brief scenario mapping (§20 → verified)

| # | Scenario | Verified by |
|---|---|---|
| 1 | Supplier registration | IT `supplierRegistrationValidationAndBlocking` — China + India suppliers, code format, ledger seeding |
| 2 | Duplicate supplier validation | IT — duplicate name → 409; invalid Indian GSTIN → 422 |
| 3 | Supplier status management | IT — block/unblock audited; blocked supplier's PO creation → 422 |
| 4 | Purchase order creation | IT `poLifecycle...` — totals, PAIRS unit derivation, origin snapshot |
| 5 | Purchase order approval | IT — submit → PENDING_APPROVAL → approve; edit-protection after submit/approve |
| 6 | Partial receiving | IT `partialReceiving...` — 100 → 60 → 40; PO status flips; draft GRN has no stock effect |
| 7 | Excess receiving prevention | IT `overReceiptIsRejected` — 25 vs 20 → 422 at post, no partial effects |
| 8 | Barcode variant identification | Phase 2 lookup reused (`GET /barcode/lookup/{code}`); registry constraints unchanged; scanned-identify covered by UI flow against the live endpoint |
| 9 | Quality inspection | IT `qualityInspection...` — wrong split → 422; SELLABLE/DAMAGED/QUARANTINED buckets |
| 10 | Shelf capacity enforcement | IT `shelfCapacityEnforcedOnGrnPosting` — 20 boxed pairs (30 units) vs 24 → 422; 12 pairs fits |
| 11 | Stock ledger posting | IT `stockLedgerAndAuditConsistency` — Σ ledger == balances; STOCK_RECEIPT + PURCHASE_RETURN movement types |
| 12 | Landed cost allocation | IT `landedCost...` — VALUE allocation exactness, brief ₹650/pair scenario, duplicate post → 409 |
| 13 | Weighted average calculation | IT `weightedAverage...` — 60@500 + 40@500 + 20@600 → 516.666667; brief's exact 560 example in `WacMathTest` |
| 14 | Multiple purchase origins | IT `chinaAndIndiaOriginsTrackedSeparately` — origin split per variant |
| 15 | Purchase return | IT `purchaseReturn...` — eligibility, approve→post, stock out, valuation reversal |
| 16 | Credit note references | IT — auto-created MC-SCN-…, amount = qty × reversal rate, listed for supplier |
| 17 | Unauthorized access | IT `rbacEnforcement_matrix` — 403 matrix (WH user post denied, finance GRN-post denied, read-only create denied) + 401 unauthenticated |
| 18 | Duplicate transaction prevention | IT — same Idempotency-Key → 409; re-post posted GRN → 409 |
| 19 | Concurrent stock receiving | IT `duplicatePostingAndConcurrencyGuards` — two threads post one GRN: exactly one 200, one 409, stock moves once |
| 20 | Historical costing accuracy | IT — cost history events (GRN_POST/LAND_COST) immutable (DB trigger verified by attempted UPDATE) |

## 3. Execution results (2026-12-16, fresh PostgreSQL 17.11, JDK 25 Temurin)

| Suite | Result |
|---|---|
| Backend unit tests (6 classes) | **39 / 39 passed** |
| Phase 1 E2E regression | **20 / 20 passed** |
| Phase 2 E2E regression | **19 / 19 passed** |
| Phase 3 E2E | **17 / 17 passed** |
| Frontend Vitest | **19 / 19 passed** |
| Frontend production build (tsc + vite) | **green** |
| Backend `mvn verify` (compile + all suites) | **BUILD SUCCESS** |

Run log: `mvn verify` with `MC_IT_PG_URL` (portable PG 17.11 on 127.0.0.1:55432); the same configuration runs in CI with Testcontainers (`ci.yml`).

## 4. Deliberate gaps (honest)

- **Playwright E2E** for the browser flows is NOT IMPLEMENTED in Phase 3 (no Playwright toolchain in the sandbox; frontend coverage is Vitest component/logic tests + real-API integration coverage behind the screens). Recorded as a follow-up.
- Per-line inspection photo upload is documented as a follow-up (notes field carries references today).
- Concurrency stress beyond the two-thread double-post scenario (e.g. 50-worker soak) is out of scope for the suite but the locking design (deterministic row-lock order + idempotency) is the Phase 2-proven mechanism.
