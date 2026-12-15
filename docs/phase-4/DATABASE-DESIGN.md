# DATABASE DESIGN (M COLLECTION ERP — Phase 4)

## 1. Principles

Additive only: V10 creates the POS schema; no V1–V9 table is altered. UUID PKs, `numeric(19,4)` money, `numeric(14,2)` quantities, `timestamptz` timestamps, `version` optimistic locking on editable aggregates, FK constraints everywhere, indexes for counter-speed queries.

## 2. Tables (V10)

| Table | Purpose | Key columns / constraints |
|---|---|---|
| `pos_terminals` | Physical registers | `uq_pos_terminals_code(company_id, upper(code))`, warehouse FK, ACTIVE/INACTIVE |
| `pos_settings` | Typed POS configuration (one row per company, UNIQUE) | `gst_enabled`, `prices_tax_inclusive`, `default_gst_rate_percent` (0–28), `seller_state`, `cashier_discount_percent_limit`, `shift_variance_approval_limit`, `return_policy_text`, `invoice_footer` |
| `pos_carts` | Server-side carts; HELD = held bills | status ACTIVE/HELD/CONVERTED/CANCELLED, `items` JSONB (`{variantId, qty, unitPrice?, discountPercent?, discountApprovedBy?, taxRatePercent?, hsn?}`), cashier/warehouse/terminal/shift FKs, customer fields, invoice discount |
| `sales` | Completed retail invoices | `uq_sales_invoice_no(company_id, invoice_no)`; status COMPLETED/CANCELLED; payment_status PENDING/PARTIALLY_PAID/PAID; totals (subtotal, item_discount_total, invoice_discount, tax_total, cgst/sgst/igst totals, grand_total, paid_total, balance_due, change_due); `stock_allocations` JSONB records the per-location pick breakdown; cancellation columns |
| `sale_items` | Invoice line snapshots | UNIQUE(sale_id, variant_id); sku/product/size/colour snapshot, `hsn`, qty, unit_price, price_overridden, discount % + amount + `discount_approved_by` (manager approval on item), tax_rate_percent, taxable_value, cgst, sgst, igst, line_total |
| `sale_payments` | Payments per sale | method CASH/UPI/CARD; status PENDING/PAID/FAILED/CANCELLED/REFUND_PROCESSING/REFUNDED; `tendered_amount` (cash change), `reference_no`, `txn_id`, verified_by/at. **No card numbers or CVV — references only** |
| `sales_returns` | Return documents | `uq_sales_return_no`; status DRAFT/APPROVED/POSTED/CANCELLED; refund_method CASH/UPI/CARD/CREDIT_NOTE + reference + amount; `related_new_sale_id` (exchange link); approval/posting columns |
| `sales_return_items` | Return lines | UNIQUE(return_id, sale_item_id); condition RESALABLE/DAMAGED/REJECTED; qty; unit_rate (effective sale price); reason_code |
| `cash_register_shifts` | Cashier shifts | status OPEN/CLOSED; opening_cash/notes/opened_at; expected/counted cash + variance; cash/upi/card/refund totals; `approval_required` + approved_by/at; closed_at. Closed shifts are immutable history (service-enforced) |
| `cash_movements` | CASH_IN / CASH_OUT / EXPENSE | shift FK, amount > 0, reason NOT NULL, created_by/at |

## 3. Reused instead of recreated (no duplicates)

- **Invoice + return numbering**: `companies.doc_numbering` keys `INV` (MC-INV-######) and `SRET` (MC-SRET-######) via the existing atomic `doc_sequences` (V11 seed). No `invoice_sequences` table — the brief's suggested names are "not permission to create duplicate tables".
- **Stock**: `stock_balances` / `stock_ledger` / `inventory_movements` via `StockPostingService` — no POS inventory tables.
- **Discount approvals**: recorded on `sale_items.discount_approved_by` + immutable `audit_logs` entries (a separate `discount_approvals` table would duplicate the audit trail without adding query value — documented decision).
- **Product/barcode data**: `product_variants`, `barcode_registry`, `product_media.main_image_id` — read-only.

## 4. Indexes for counter performance

`uq_barcode_registry_code` (Phase 2) serves barcode identify; sales: status+date DESC, cashier+date, customer mobile partial index; carts: cashier+status and status+updated_at; sale_items variant index; shift status/cashier indexes. Product search runs one JOIN with an aggregated stock subquery + LIMIT.

## 5. Migration safety

V10/V11 are forward-only, additive, transactional per statement batch, and were verified against fresh PostgreSQL 17.11 in the IT suites; rollback = drop the new tables (documented in DEPLOYMENT-GUIDE.md).
