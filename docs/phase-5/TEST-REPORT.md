# TEST REPORT (M COLLECTION ERP — Phase 5)

Final run 2026-12-16, fresh PostgreSQL 17.12 (portable binaries), JDK 25, `mvn verify` — log: `build_logs/verify_final5.log`. **All suites green.**

| Suite | Result |
|---|---|
| Unit tests (incl. CreditMathTest 7, TaxMath 10) | **56 / 56 passed** |
| Phase 1 E2E regression | **20 / 20 passed** |
| Phase 2 E2E regression | **19 / 19 passed** |
| Phase 3 E2E regression | **17 / 17 passed** |
| Phase 4 POS E2E regression | **16 / 16 passed** |
| Phase 5 Wholesale E2E | **14 / 14 passed** |
| Frontend production build (tsc + vite) | **green** |
| Frontend Vitest | **19 / 19 passed** |

## Phase 5 scenario status (brief §22, 30 scenarios)

All mandatory scenarios verified end-to-end on a fresh database: 1 create wholesale customer · 2 duplicate code 409 · 3 assign price list · 4 customer-specific pricing · 5 quantity tiers · 6 effective dates · 7 quotation lifecycle (send/accept/convert exactly once) · 8 single conversion · 9 order + MOQ · 10 price-override RBAC · 11/12 confirm + reserve (reserved_qty up, on-hand untouched) · 13 over-reservation 422 · 14 fulfillment consumes reservations + ISSUE once · 15 invoicing from fulfilled quantities (due date = invoice date + credit period; duplicate 422) · 16 credit limit enforced (422 with numbers) · 17 unauthorized credit exceptions 403 · 18 concurrent orders cannot exceed credit exposure (racing confirms → exactly one) · 19 partial payment PENDING (never counted as collected) · 20 verify is PAYMENT_VERIFY-only · 21 allocate across two invoices (no over-allocation) · 22 over-allocation 422 (receipt and invoice side) · 23 outstanding matches posted SQL · 24 aging buckets by due date (45-day invoice → 31_60) · 25 return posting (RESALABLE → SELLABLE, DAMAGED quarantined) · 26 credit note issued + applied (exactly one per return) · 27 over-return 422 · 28 salesperson report from real orders (from-date defaults `to` to today) · 29 customer statement = document ledger (invoices − verified receipts − applied credit notes) · 30 RBAC sweep on sensitive endpoints.

## Resolutions of the earlier 4 test-flow failures

1. `outstandingAndAging_matchPostedData` — green once the upstream collection flow was completed by its confirm-before-reserve fix.
2. `salespersonReport_customerStatement_rbac` — production fix: `WholesaleReportService` date-window default — an omitted `to` now defaults to today (Asia/Kolkata) instead of collapsing to `from`; the test also now calls the documented statement path `GET /receivables/customers/{id}/statement` and expects the closing balance of the document ledger (the over-allocation scenario leaves a verified, unallocated advance receipt that is part of the customer's real balance).
3. `wholesaleReturns_creditNotes_noDuplicates` — the return-create permission (`WHOLESALE_RETURN_CREATE`) was missing from the SALESPERSON seed; granted via migration `V16__phase5_salesperson_return_create.sql` (approval stays manager-only). Test also corrected to expect 403 for the salesperson on credit-note posting (the manager legitimately holds `CREDIT_NOTE_CREATE` per the seed and API documentation).
4. Follow-on assertions in the same flow — green after the above.

## Production fixes shipped with this rerun

- `WholesaleReportService`: `to` defaults to today (IST) for sales summary, customer/product sales, salesperson report and collections report when only `from` is supplied.
- Migration V16: SALESPERSON gains `WHOLESALE_RETURN_CREATE` (field sales initiate returns; manager approves).
- Test paths aligned with the documented API (`/wholesale/orders/invoices/{id}`, `/receivables/customers/{id}/statement`).
