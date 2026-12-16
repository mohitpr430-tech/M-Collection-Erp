# PHASE-5 AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Baseline: `main` @ `3957a79` (Phases 1–4 delivered, all suites green)

## 1. Verified reusable modules (inspected, not assumed)

| Module | Contract used by Phase 5 | Status |
|---|---|---|
| `product/variant` — `product_variants.selling_price`, SKU, size/colour, status | price-resolution fallback (rule 4) and order line snapshots | ✅ reused |
| `inventory/StockPostingService` — `postAdd`/`postRemove` (lock-safe, capacity-checked, ledger-backed), movement types `ISSUE`, `RETURN_TO_STOCK`, `REVERSAL` | wholesale fulfillment (dispatch) and returns restock | ✅ reused |
| `inventory/ReservationService` + `InventoryReservation` (source supports `WHOLESALE`, `referenceOrderId`, ACTIVE/RELEASED/EXPIRED/CONSUMED) + `posting.adjustReserved` | order reservation workflow; consumption = status CONSUMED + `adjustReserved(−qty)` + `postRemove` in one transaction | ✅ reused |
| `inventory/DocNumberService` + `companies.doc_numbering` | quotation `MC-QUO-######`, order `MC-SO-######`, fulfillment `MC-FUL-######`, receipt `MC-RCP-######`, credit note `MC-CNT-######`, **wholesale invoice reuses the unified `INV` series** (MC-INV-###### — one invoice register per company, documented decision) | ✅ reused |
| `inventory/IdempotencyService` | quotation convert, order confirm/fulfill, invoice create, receipt create/verify/allocate/reverse, return post, credit note post | ✅ reused |
| `audit/AuditService` | every §20 event | ✅ reused |
| `pos/` Phase 4 — `TaxMath` (pure), return architecture pattern (eligibility → approval → posting → condition restock), `PosQueryService.variantHead` | quotation/order/invoice line tax math; wholesale returns mirror the proven Phase 4 return flow against wholesale invoices | ✅ reused |
| `identity` RBAC + roles | 26 new permissions + 4 new roles seeded | ✅ extended |
| `shared/api` — PageResponse, ApiExceptions | unchanged conventions | ✅ reused |
| Frontend design system + `api/client.ts` | wholesale screens | ✅ reused |

## 2. Gaps identified and how Phase 5 closes them

| ID | Gap | Disposition |
|---|---|---|
| P5-01 | **No customer master exists anywhere** (verified: no `customers` table in V1–V11; Phase 4 audit P4-02 recorded this) | This phase builds the B2B customer master fresh — no duplicate-module risk |
| P5-02 | No price lists, quotations, sales orders, credit, receivables | This phase |
| P5-03 | Phase 4 `sales`/`sale_payments` are POS-cash-and-carry shaped (terminal, cashier, immediate collection) | Wholesale gets dedicated document tables (`wholesale_invoices`, receipts, allocations) reusing the same numbering series, `TaxMath`, and patterns — documented in WHOLESALE-ARCHITECTURE.md §2 |
| P5-04 | Reservation consumption path missing in Phase 2 (statuses include CONSUMED but no consume op) | Wholesale fulfillment implements consume atomically: reservation → CONSUMED + `adjustReserved(−qty)` + `postRemove(ISSUE)`; no Phase 2 code changed |
| P5-05 | Opening balances for statements have no approved data source | Statements show "opening balance: not migrated" limitation — never an invented value (brief §11) |
| P5-06 | Failsafe runs alphabetically | `Phase5WholesaleEndToEndIntegrationTest` runs after Phase 4 |
| P5-07 | Customer supporting-document upload | NOT IMPLEMENTED (recorded; media module exists but B2B KYC doc storage needs an approved retention policy) |

## 3. Architecture decisions (documented, no silent changes)

1. **No Redis/RabbitMQ introduction** — same decision as Phases 3/4 (audit K-32); nothing in Phase 5 requires them at this scale.
2. **Credit exposure formula** (CREDIT-MANAGEMENT.md): `Available Credit = credit_limit − Σ(wholesale invoice outstanding, COMPLETED) − Σ(confirmed uninvoiced order grand totals)`. Exposure is computed under a customer-row pessimistic lock inside order confirmation and receipt allocation → concurrent orders for the same customer serialize; the second confirm re-reads exposure after the first commits. Overdue checks use invoice `due_date` (never creation date).
3. **Reservation policy**: confirmation reserves (per item, reference `SO:{itemId}`, source WHOLESALE); cancellation releases ACTIVE reservations; fulfillment consumes them atomically. Reservation ≠ deduction — ledger moves only at fulfillment (`ISSUE`).
4. **Partial everything**: partial reservation (per-item reserve, status reflects progress), partial fulfillment (fulfilled_qty per line), partial invoicing (invoiced_qty per line, invoice from eligible fulfilled−invoiced qty), partial payments (receipts with unallocated remainder, allocations per invoice).
5. **Payments are immutable after posting**: corrections via REVERSED status (allocations rolled back in the same transaction) + audit; no deletes.
6. **Returns/credit notes**: new documents only; credit note posting reduces the invoice balance (capped at outstanding) — never edits the invoice or ledger.
7. **Money**: BigDecimal + `numeric(19,4)`; `PriceResolver` and credit math are pure, unit-tested classes.
8. Spring Boot stays 4.1.3 (repo pin; brief text says 4.2 — same documented decision as Phases 3/4).

## 4. Execution order compliance

Steps 1–23 of brief §25 are tracked in the todo list; no feature is marked complete without the corresponding green test (TEST-REPORT.md maps all 30 mandatory scenarios).
