# PHASE 7 TEST REPORT (Finance & Accounting)

Date: 2026-12-16 · Toolchain: Temurin JDK 25 · Maven 3.9.9 · PostgreSQL 17.12 (local, port 55432) · fresh database, all Flyway migrations V1–V18

## Result

| Suite | Tests | Failures | Errors |
|---|---|---|---|
| Surefire (unit) | 56 | 0 | 0 |
| Failsafe E2E — Phase 1 (catalog/identity) | 20 | 0 | 0 |
| Phase 2 (warehouse/inventory) | 19 | 0 | 0 |
| Phase 3 (procurement/costing) | 17 | 0 | 0 |
| Phase 4 (retail POS) | 16 | 0 | 0 |
| Phase 5 (wholesale/receivables) | 14 | 0 | 0 |
| Phase 6 (integrations) | 18 | 0 | 0 |
| **Phase 7 (finance)** | **14** | **0** | **0** |
| **Total** | **174** | **0** | **0** |

`mvn verify` exit code **0**. Frontend: `npm run build` ✓ · Vitest **19/19** ✓.

## Phase 7 E2E scenarios verified (real PostgreSQL, real HTTP)

1. RBAC login + ACCOUNTANT / FINANCE_VIEWER users via seeded roles.
2. Chart of accounts: seeded chart (60+ accounts), create/duplicate 409/invalid parent 422, account ledger from GL.
3. Journal lifecycle: OB voucher posted; unbalanced draft rejected at submit; **creator cannot approve own voucher (403)**; posted vouchers immutable (422); duplicate posting 409; GL immutability enforced by the DB trigger (UPDATE/DELETE raise).
4. Reversal: linked reversal voucher posted, original REVERSED, re-reversal 422, trial balance stays balanced.
5. Purchase accounting: GRN post → outbox → Dr inventory / Cr GRN-clearing; supplier invoice → clearing → AP; supplier payment → Dr AP / Cr bank + signed `supplier_balance_transactions` row.
6. POS accounting: cash checkout → outbox → sale voucher (cash/AR/discount vs sales + output tax) + COGS voucher at current WAC; GL inventory mirrors the WAC projection; exactly-once (re-drain posts nothing).
7. UPI payment verification → bank / receivable settlement voucher.
8. Wholesale: confirm → fulfill COGS at WAC → invoice (AR/sales/tax) → receipt verify (advances) → allocate (advances → AR) → return credit note (sales returns/tax/AR + inventory restock at WAC).
9. Expense lifecycle: draft → submit → creator-cannot-approve 403 → approve → post (Dr expense / Cr AP) → duplicate post 409 → pay (Dr AP / Cr bank, PAID).
10. Bank: masked account numbers (full number never returned), cash→bank contra transfer, bank charge voucher, statement CSV import (file-hash duplicate 409), suggestions, match + reconcile, ignore-with-reason (blank reason 422).
11. Periods: prior-FY lazy ensure, close, backdated posting 422 with CLOSED in message, reopen permission (accountant 403), blank reason 422, reopen → post OK.
12. Financial statements: trial balance Σ Dr = Σ Cr over ALL suites' postings; balance sheet `balanced=true` (incl. prior-period retained earnings); cash-flow closing = registered cash/bank GL sum; inventory valuation GL ↔ WAC projection reconciled.
13. RBAC sweep: viewer 403 on journal/expense/events/settings writes, 200 on reads; audit trail rows verified for JOURNAL_POSTED, EXPENSE_POSTED, ACCOUNTING_PERIOD_CLOSED/REOPENED, BANK_STATEMENT_IMPORTED, GRN_POSTED, SALE_COMPLETED, WHOLESALE_INVOICE_CREATED.
14. Dashboard + outbox visibility; zero unprocessed events.

## Honest notes

- The suite runs **last** among IT suites against a shared database: all GL assertions use deltas, so Phase 1–6 leftovers cannot mask regressions (this was the source of several fixed failures during development).
- COGS for variants stocked without a costing history (opening stock) posts at zero with a WARN — the known cost is not invented.
- Playwright browser E2E remains out (no browser toolchain in this environment) — API-level E2E + Vitest only.
