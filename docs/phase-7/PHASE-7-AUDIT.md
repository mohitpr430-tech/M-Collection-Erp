# PHASE-7 AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Baseline: `main` @ `44cbd39` (Phases 1–6 committed, 160 backend tests green)

## 1. Verified reusable modules (inspected, not assumed)

| Module | Contract used by Phase 7 | Status |
|---|---|---|
| `identity` RBAC + `SecurityUtils` | 15 new ACCOUNTING permissions; `@PreAuthorize` on every endpoint; users/roles seeded via V-migrations | ✅ reused |
| `audit/AuditService.record` (`MANDATORY` propagation, system-actor fallback) | voucher create/submit/approve/post/reverse, period close/reopen, mapping edits, recon actions | ✅ reused |
| `inventory/IdempotencyService.claim(scope,key)` (`MANDATORY`) | voucher post, event processing, statement import | ✅ reused |
| `inventory/DocNumberService.next(docType)` (MC-<TYPE>-NNNN from `companies.doc_numbering` jsonb) | voucher series JV/PV/RV/CV/OB/EX/DEP — series appended to `doc_numbering` by V18 seed (pattern of V11/V13) | ✅ reused |
| `company/CompanyRepository.requirePrimary()` | single-legal-entity scope on every query | ✅ reused |
| `sales/CheckoutService.checkout` (POS finalize: payment validation → sale + items + payments → ISSUE movements) | enqueue `POS_SALE_COMPLETED` + `POS_SALE_COGS` in the same transaction | ✅ hook added |
| `sales/SalesService.verifyPayment` | enqueue `POS_PAYMENT_VERIFIED` (UPI/CARD → bank / gateway-clearing) | ✅ hook added |
| `sales/SalesService` return approval | enqueue `POS_RETURN_POSTED` (sale/tax/COGS reversal at recorded cost) | ✅ hook added |
| `wholesale/SalesOrderService.invoice` (due = date + credit period) | enqueue `WHOLESALE_INVOICE_COMPLETED` (AR / sales / output tax) | ✅ hook added |
| `wholesale/SalesOrderService.fulfill` (reservation consumption + `postRemove`) | enqueue `WHOLESALE_FULFILLMENT_COGS` (qty × current WAC) | ✅ hook added |
| `wholesale/ReceivableService` verify + allocate (verified-money discipline) | enqueue `CUSTOMER_RECEIPT_VERIFIED` (cash/advances) and `RECEIPT_ALLOCATED` (advances → AR) | ✅ hooks added |
| `wholesale/WholesaleReturnService.post` (MC-CNT applied once) | enqueue `WHOLESALE_CREDIT_NOTE_POSTED` (sales returns / AR / tax reversal) | ✅ hook added |
| `grn/GrnService.post` (accepted qty × unit cost, idempotent) | enqueue `GRN_POSTED` (inventory / GRN-clearing) | ✅ hook added |
| `payable/PayableService.createInvoice` (signed `supplier_balance_transactions` ledger) | enqueue `SUPPLIER_INVOICE_RECORDED` (GRN-clearing / AP); supplier payments added in Phase 7 as payment vouchers that append the same ledger | ✅ hook added |
| `landedcost/LandedCostService.post` | enqueue `LANDED_COST_POSTED` (inventory / GRN-clearing) | ✅ hook added |
| `costing` (perpetual moving weighted average, `VariantCostBalance.avg_cost`) | COGS amount source for POS + wholesale fulfillment | ✅ reused |
| `integrations` (Phase 6) | `external_orders` import deliberately posts NOTHING (no paid sale from import); verified marketplace settlement recorded via explicit API | ✅ coordinated |
| Schedulers | Phase 6 established the single-`@Scheduled`-poller decision; Phase 7 adds the accounting outbox poller with `FOR UPDATE SKIP LOCKED` claiming (same pattern, documented) | ✅ consistent |
| Redis / RabbitMQ | still unused at this scale (same documented decision as Phases 3–6) | documented |

## 2. Gaps and dispositions

| ID | Gap | Disposition |
|---|---|---|
| P7-01 | No accounting layer exists | Built fresh: COA, periods, voucher engine, immutable GL (DB trigger), outbox, subledger views — no duplication of operational modules |
| P7-02 | Supplier payments do not exist (Phase 3 payable foundation = invoices + signed balance ledger only) | Phase 7 payment vouchers append `supplier_balance_transactions` PAYMENT rows + GL posting; no second payable balance is maintained |
| P7-03 | Marketplace channels not live (Phase 6) | Settlement posting implemented + tested against explicit verified settlement data; no automatic postings from order import |
| P7-04 | Tax engine belongs to Phase 8 | Output/Input GST accounts seeded as placeholders; tax amounts posted as separate lines from preserved source breakdowns; no rates invented |
| P7-05 | Bank statement formats vary | CSV import with explicit column mapping + duplicate detection (file hash + line uniqueness); no auto-posting from statements |
| P7-06 | Playwright browser E2E absent (no toolchain) | API-level E2E + Vitest (same disposition as Phase 6) |

## 3. Architecture decisions (documented, no silent changes)

1. **Outbox, not synchronous posting**: business services enqueue `accounting_events` in the SAME transaction; a poller posts vouchers with `FOR UPDATE SKIP LOCKED`; unique `idempotency_key` = `source:event:sourceId` guarantees exactly-once; admin "process now" endpoint makes flows deterministic in tests.
2. **GL immutability is enforced in the database** (BEFORE UPDATE/DELETE trigger raises) — corrections are reversal vouchers only.
3. **Subledgers are views, never balances**: AR aggregates wholesale invoices/receipts/credit notes; AP aggregates supplier invoices + payments; both reconcile against GL control accounts (1030/2010) with a dedicated check endpoint — no second source of balance truth.
4. **GRN-clearing accrual** (2015): GRN posts Inventory/Dr + Clearing/Cr; supplier invoice record posts Clearing/Dr + AP/Cr — no double payables.
5. **Periods are lazily ensured** from `finance_settings.fy_start_month/day` (default April 1, Indian FY) — no hardcoded dates anywhere; close/reopen are permissioned + audited.
6. Spring Boot stays 4.1.3 (repo pin, documented since Phase 3).

## 4. Execution order compliance

Brief §26 deliverables tracked in todos; every figure in reports/dashboard computed from `general_ledger_entries` and source documents — no fabricated values.
