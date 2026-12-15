# TEST REPORT (M COLLECTION ERP — Phase 4)

## 1. Strategy

- **Unit** (JUnit 5, no Spring): `TaxMathTest` — pure POS money math (GST off, exclusive/inclusive, CGST/SGST odd-paise split, IGST inter-state, discounts, change due, collected).
- **Integration** (`Phase4PosEndToEndIntegrationTest`): real HTTP on a random port + fresh PostgreSQL (Testcontainers in CI; portable PG 17.11 locally via `MC_IT_PG_URL`), ordered scenario covering the brief's 24 mandatory scenarios; Phases 1–3 suites run in the same build as regression (failsafe alphabetical order).
- **Frontend**: `tsc -b` strict build + Vitest component/contract suite.

## 2. Brief scenario mapping (§21 → verified)

| # | Scenario | Verified by |
|---|---|---|
| 1 | Barcode finds the correct variant | IT Order 10 — registry hit returns exact variant + price + live stock |
| 2 | Unknown barcode rejected safely | IT — 404 NOT_FOUND (no stack, no partial effects) |
| 3 | Product added to cart | IT Order 11 — server cart, totals 1600 for 2×500 + 1×600 |
| 4 | Quantity cannot exceed stock | IT — cart add 999 → 422 with available qty in message |
| 5 | Discount limits enforced | IT Order 12 — cashier 30% over the 10% limit → denied (403 permission gate) |
| 6 | Manager approval works | IT — manager applies the same 30% → 200 with `discountApprovedBy` recorded on the item |
| 7 | Cash payment works | IT Order 20 — 1600 applied / 2000 tendered → PAID, change 400 |
| 8 | UPI reference recorded | IT Order 21 — txn id + reference persisted on the PENDING payment |
| 9 | Pending payment ≠ Paid | IT — sale PARTIALLY_PAID with balance due |
| 10 | Split payment calculates | IT Order 22 — cash 700 + UPI 900 → PARTIALLY_PAID, balance 900; mismatch rejected |
| 11 | Failed checkout deducts nothing | IT Order 23 — over-stock add rejected; payment-mismatch checkout → 422, stock + ledger unchanged, cart stays ACTIVE |
| 12 | Successful sale deducts exactly once | IT Order 20 — stock −2, new ISSUE ledger rows, one sale per cart |
| 13 | Duplicate checkout creates nothing | IT — same Idempotency-Key → 409; exactly 1 sale row for the cart |
| 14 | Reprint deducts nothing | IT Order 24 — two reprints, ledger count unchanged |
| 15 | Return qty ≤ sold | IT Order 30 — eligibility endpoint; over-return → 422 |
| 16 | Resalable return updates stock | IT — SELLABLE +1 at the original pick location |
| 17 | Damaged return stays out of available stock | IT — DAMAGED status 1, SELLABLE unchanged |
| 18 | Refund requires authorization | IT — cashier approve/post → 403; manager approves (records refund method/reference) + posts |
| 19 | Shift open/close work | IT Order 40 — TILL-01 open, in-shift sale, cash movement |
| 20 | Variance calculated correctly | IT — expected 1800 = 1000 + 1000 − 200; counted 2100 → variance +300 |
| 21 | Cashier blocked from manager actions | IT — verify/approve/post/cancel/cashier-report all 403 for CASHIER |
| 22 | Reports match posted data | IT Order 50 — invoice count + net sales equal SQL truth; refunds appear |
| 23 | Concurrent checkout does not oversell | IT Order 70 — N racing carts for N units: all N succeed, stock exactly 0, N ledger movements |
| 24 | Tax follows configured rules | IT Order 60 — GST on: exclusive 600 → tax 30 (CGST 15 + SGST 15); inter-state → IGST 25; GST off → zero tax |

## 3. Final execution results (2026-12-16, fresh PostgreSQL 17.11, JDK 25)

| Suite | Result |
|---|---|
| Backend unit tests (incl. TaxMathTest 10) | **49 / 49 passed** |
| Phase 1 E2E regression | **20 / 20 passed** |
| Phase 2 E2E regression | **19 / 19 passed** |
| Phase 3 E2E regression | **17 / 17 passed** |
| Phase 4 E2E (16 ordered scenarios covering the 24 mandates) | **16 / 16 passed** |
| Frontend production build (tsc + vite) | **green** |
| Frontend Vitest | **19 / 19 passed** |
| `mvn verify` overall | **BUILD SUCCESS** |

(The final verify run number set is confirmed in the Phase 4 commit message; any discrepancy would have blocked the commit.)

## 4. Gaps

Playwright browser E2E not implemented (P4-K11); API-level coverage of every critical workflow is complete.
