# WHOLESALE ARCHITECTURE (M COLLECTION ERP — Phase 5)

## 1. Position in the system

Phase 5 adds the B2B slice (`com.mcollection.erp.wholesale`) on the unchanged platform:

```
product_variants (Phase 1) ───► PriceResolver (lists → customer → category → default → master fallback)
ReservationService (Phase 2) ──► order reservations (source WHOLESALE, per item reference SO:{itemId})
StockPostingService (Phase 2) ─► ISSUE at fulfillment, RETURN_TO_STOCK at returns, REVERSAL (unused here)
DocNumberService ──────────────► MC-QUO / MC-SO / MC-FUL / MC-RCP / MC-CNT; invoices share the unified MC-INV series
IdempotencyService / AuditService / RBAC ──► unchanged contracts, every §20 event audited
TaxMath (Phase 4, pure) ───────► line tax on quotations, orders, invoices
```

## 2. Document graph & state machines

```
customers (status ACTIVE/INACTIVE/ON_HOLD/BLOCKED; credit_limit, credit_period_days, credit_status)
   │
wholesale_price_lists ── items (variant, min_qty, fixed_price | discount_percent)
   └── assignments (scope CUSTOMER | CATEGORY)          PriceResolver: customer → category → default → master
   │
wholesale_quotations (DRAFT→SENT→ACCEPTED/REJECTED/EXPIRED/CANCELLED→CONVERTED)
   └── convert (once; idempotent) ──► wholesale_sales_orders (quotation_id preserved)
wholesale_sales_orders (DRAFT→PENDING_APPROVAL→CONFIRMED⇄(reserve)⇄PARTIALLY_RESERVED/RESERVED
   →(fulfill)→PARTIALLY_FULFILLED/FULFILLED→(invoice)→PARTIALLY_INVOICED/INVOICED; →CANCELLED)
   ├── wholesale_order_reservations (ACTIVE→CONSUMED at fulfillment / RELEASED at cancel)
   ├── wholesale_fulfillments(+items) ── ISSUE movements (dispatch)
   └── wholesale_invoices(+items) (MC-INV-…; due_date = invoice date + credit period)
         ├── customer_receipts (PENDING→VERIFIED→PARTIALLY/FULLY_ALLOCATED; REVERSED) 
         │     └── customer_payment_allocations (receipt × invoice, ≤ both balances)
         └── wholesale_returns(+items) → wholesale_credit_notes (MC-CNT-…) reduce invoice balance
```

**Invariants**
1. Quotations and orders never move stock; only reservations (reserved_qty) and fulfillments (ISSUE) do.
2. A reservation is not a deduction — `reserved_qty` rises, on-hand unchanged, availability = on_hand − reserved everywhere (POS search, order screens).
3. Fulfillment consumes reservations atomically (CONSUMED + adjustReserved(−qty) + postRemove ISSUE) — no double availability accounting.
4. Invoice line snapshots (price/discount/tax) are immutable; corrections = credit notes or cancellations with reversal.
5. Receipts/allocations are immutable after posting; reversal restores invoice balances in the same transaction; no deletes.
6. Credit: confirmation and allocation run under a customer-row lock — concurrent orders cannot exceed exposure (re-read after lock).

## 3. Credit engine (CREDIT-MANAGEMENT.md has the full rules)

`Available Credit = approved limit − exposure`, exposure = Σ invoice outstanding (COMPLETED) + Σ confirmed-uninvoiced order totals. Checks at order confirmation: credit_status must be ACTIVE (others need CREDIT_OVERRIDE_APPROVE), no overdue beyond policy, exposure + order total ≤ limit (else exception approval recorded in `customer_credit_approvals` with actor/reason/amount). Blocked customers can never place credit orders.

## 4. Payments & receivables (RECEIVABLES-FLOW.md)

Receipts (MC-RCP-######) accept CASH/UPI/BANK_TRANSFER/CARD/CHEQUE/OTHER with reference; PENDING until verified (PAYMENT_VERIFY); allocation (PAYMENT_ALLOCATE) across one-or-many invoices, amount ≤ receipt unallocated and ≤ invoice outstanding per line; unallocated remainder stays as customer advance. Aging uses invoice due dates: Not Due / 1–30 / 31–60 / 61–90 / 90+. Statements assemble invoices, receipts, allocations, credit notes in order — with an explicit "opening balance not migrated" line instead of an invented number.

## 5. Frontend

Route tree under `/wholesale` reusing the design system: customer directory/profile, price lists + editor, quotations, orders (create/confirm/reserve/fulfill/invoice flow), invoice history, collection desk (receipt + allocation), outstanding dashboard + aging, statements, returns & credit notes, salesperson report. All data from real APIs; approval/confirmation dialogs throughout.
