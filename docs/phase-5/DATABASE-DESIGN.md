# DATABASE DESIGN (M COLLECTION ERP — Phase 5)

## 1. Principles

Additive only (V12 schema + V13 seed); no V1–V11 table altered. UUID PKs, `numeric(19,4)` money, `numeric(14,2)` quantities, `timestamptz` timestamps, `version` optimistic locking on editable aggregates, FK constraints, CHECK-constrained status enums, indexes for list/report queries.

## 2. New tables (V12)

| Table | Purpose | Key constraints / notes |
|---|---|---|
| `customer_categories` | Configurable categories | UNIQUE (company, upper(code)); 7 seeded |
| `customers` | B2B master | UNIQUE (company, upper(code)); **UNIQUE (company, upper(gstin)) partial** — duplicate GSTIN rejected; credit fields + credit_status enum; status enum |
| `wholesale_price_lists` | Price lists | UNIQUE code; type CHECK; effective window; one `is_default` per company (service-enforced) |
| `wholesale_price_list_items` | Variant price tiers | UNIQUE (list, variant, min_qty); **exactly one of fixed_price / discount_percent** (CHECK); non-negative prices |
| `wholesale_price_list_assignments` | CUSTOMER or CATEGORY scope | CHECK-exactly-one-of; UNIQUE per (list, customer) and (list, category) |
| `wholesale_quotations(+items)` | MC-QUO documents | status enum DRAFT→…→CONVERTED; line price/tax snapshots + `price_source`; converted_order_id preserves the link |
| `wholesale_sales_orders(+items)` | MC-SO bulk orders | status enum (10 states); `warehouse_id` for reservation/fulfillment; **per-line reserved/fulfilled/invoiced progress with CHECKs (invoiced ≤ fulfilled ≤ qty)**; credit_exception flag |
| `wholesale_fulfillments(+items)` | MC-FUL dispatch docs | per-line qty + location; ISSUE movements reference fulfillment_no |
| `wholesale_invoices(+items)` | MC-INV (unified series) | outstanding = grand − paid − credit_note_total (computed, never stored-negative); due_date = invoice date + credit period; customer/GSTIN/address snapshot |
| `customer_receipts` | MC-RCP receipts | method enum incl. BANK_TRANSFER/CHEQUE; status enum PENDING→…→REVERSED; allocated_amount ≤ amount CHECK |
| `customer_payment_allocations` | Receipt×Invoice | UNIQUE (receipt, invoice); amount > 0; immutable after posting |
| `wholesale_returns(+items)` | Returns against invoices | eligibility enforced in service (returned/queued sums); UNIQUE (return, invoice_item, condition); condition enum |
| `wholesale_credit_notes` | MC-CNT | **UNIQUE (return_id) WHERE status ≠ CANCELLED** — duplicate credit notes impossible |
| `customer_credit_approvals` | Finance trail | ORDER_EXCEPTION / LIMIT_CHANGE / STATUS_CHANGE with actor + reason + amount |
| `salesperson_assignments` | History | open row (assigned_to IS NULL) = current; mirrored on customers.salesperson_id |

## 3. Reused, not duplicated

- **Reservations**: Phase 2 `inventory_reservations` with `source='WHOLESALE'` and `reference_order_id='SO:{orderItemId}'` — no `wholesale_order_reservations` copy (the brief's suggested names are not permission to duplicate).
- **Stock**: all movements through Phase 2 `stock_balances`/`stock_ledger` via `StockPostingService`.
- **Invoice numbering**: wholesale invoices share the company's unified `INV` sequence (MC-INV-######) with POS — one invoice register per legal entity (documented decision).
- **Tax math**: Phase 4 `TaxMath` (pure) drives all line tax; GST settings come from `pos_settings`.

## 4. Concurrency design

Pessimistic row locks (JPA `@Lock(PESSIMISTIC_WRITE)`) on: customer (confirm + allocate + credit math), order (confirm/reserve/cancel/fulfill/invoice), quotation (convert), invoice (allocate/return post), receipt (verify/allocate/reverse). Idempotency keys (existing service) scope: QUOTATION_CONVERT, WHOLESALE_ORDER_CONFIRM/RESERVE/FULFILL/INVOICE, RECEIPT_CREATE/ALLOCATE, WHOLESALE_RETURN_POST, SHIFT-style keys on all money-affecting posts.

## 5. Migration safety

V12/V13 forward-only, additive, verified on fresh PostgreSQL 17.12 (Zonky-compatible; note the Debian .deb binary hard-codes `/usr/share/postgresql/17` and cannot run unprivileged — recorded in DEPLOYMENT-GUIDE.md).
