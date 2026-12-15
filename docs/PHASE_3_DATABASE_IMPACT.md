# PHASE 3 — DATABASE IMPACT (M COLLECTION ERP)

## 1. Principles

- **Additive only.** No V1–V7 migration is touched; no Phase 1/2 column is altered except a CHECK-constraint replacement on `inventory_movements.movement_type` that **only widens** the allowed set (adds `PURCHASE_RETURN`). Existing rows remain valid; the constraint is validated against current data.
- UUID PKs (`gen_random_uuid()`), `numeric(19,4)` money, `numeric(19,6)` unit costs, `numeric(14,2)` quantities (aligned with Phase 2), `timestamptz` timestamps, `version bigint` optimistic locking on user-editable aggregates.
- Posted transactional documents (GRN, returns, cost history) are **immutable** — enforced by DB triggers (same pattern as `stock_ledger_immutable`) and by service-layer state machines.
- Soft deletion only for master records: `suppliers.archived_at`.

## 2. New tables (V8__phase3_procurement.sql)

### SUPPLIERS
| Table | Key columns | Notes |
|---|---|---|
| `suppliers` | `company_id`, `code` UNIQUE per company (`uq_suppliers_code`), `name`, `supplier_type` (MANUFACTURER/WHOLESALER/DISTRIBUTOR/IMPORTER), `origin` (CHINA/INDIA/OTHER), contact fields, `gstin` NULL, `pan` NULL, `payment_terms`, `credit_limit`, `opening_balance`, `status` (ACTIVE/INACTIVE/BLOCKED), `archived_at` | GSTIN/PAN checks are **not** DB-enforced (foreign suppliers); format validation applied only when country = INDIA (service layer) |
| `supplier_contacts` | `supplier_id` FK, name/designation/mobile/whatsapp/email, `is_primary` | multiple contacts |
| `supplier_addresses` | `supplier_id` FK, `label` (BILLING/SHIPPING/OTHER), address/city/state/country/pincode, `is_default` | domestic + international |
| `supplier_documents` | `supplier_id` FK, `doc_type` (GST_CERT/PAN_CARD/AGREEMENT/MSME/OTHER), `storage_key`, sha256, mime, size, `uploaded_by` | mirrors `product_media` pattern |

### PURCHASE REQUISITION (never touches inventory)
`purchase_requisitions` (status DRAFT/SUBMITTED/APPROVED/REJECTED/CONVERTED/CANCELLED, priority, submit/approve audit columns, `converted_po_id`) · `purchase_requisition_lines` (variant, qty, preferred supplier, expected price).

### PURCHASE ORDERS
`purchase_orders` (11 statuses, supplier/warehouse FKs, currency, totals `subtotal/discount_total/tax_total/grand_total`, received/remaining aggregates, origin, terms) · `purchase_order_lines` (denormalized SKU/article/size snapshot, unit PAIRS/PIECES, ordered/received qty, unit price, discount %, tax metadata, line total) · `purchase_order_approvals` (action log per transition).

### GRN
`goods_receipts` (status DRAFT/POSTED, PO reference **NOT NULL** — receiving only against approved POs, challan/transport refs, posted_by/at) · `goods_receipt_lines` (one per (po_line × shelf): ordered/received/accepted/damaged/rejected qty, shelf location FK) · `goods_receipt_inspections` (per-line inspection records: inspector, quantities, quarantine location, notes).

### LANDED COST
`purchase_charges` (charge_type IN freight/domestic/customs/insurance/packaging/other, amount, `applies_to_po_id`, status PENDING/ALLOCATED/POSTED/CANCELLED) · `landed_cost_allocations` (charge × GRN line, allocated amount, method QUANTITY/VALUE/WEIGHT/MANUAL, manual override reason) · `inventory_valuation_adjustments` (posted value deltas per variant with reference to the charge — supports later freight invoices).

### RETURNS / CREDIT NOTES
`purchase_returns` (status DRAFT/APPROVED/POSTED/CANCELLED, original GRN FK NOT NULL, reason code) · `purchase_return_lines` (grn_line FK, qty, unit cost at reversal) · `supplier_credit_notes` (REFERENCE records, status ISSUED/APPLIED/VOID) · `supplier_credit_note_lines`.

### PAYABLE FOUNDATION
`supplier_invoice_references` (invoice no/date/due, PO+GRN refs, `invoice_amount`, `advance_amount`, `credit_note_amount`, `paid_amount` default 0, status OPEN/PART_PAID/CLOSED/VOID) · `supplier_balance_transactions` (signed amount ledger: OPENING_BALANCE/INVOICE/ADVANCE/CREDIT_NOTE/PAYMENT/ADJUSTMENT with reference type/id; outstanding = opening + Σ amounts).

### COSTING (WAC)
`variant_cost_balances` (UNIQUE `variant_id`: qty_on_hand, `avg_cost numeric(19,6)`, total_value, version) · `inventory_cost_layers` (per-GRN-line batch: unit cost, qty, qty_remaining, origin, status OPEN/EXHAUSTED/REVERSED — preserved batch costs, never rewritten) · `variant_cost_history` (immutable trigger: event GRN_POST/LAND_COST/PURCHASE_RETURN/COST_ADJ with before/after qty+cost+value) · `variant_origin_stock` (UNIQUE variant×origin: cumulative received/returned qty — origin-wise tracking for China/India).

## 3. Modified objects (V8, additive in effect)

| Object | Change | Risk |
|---|---|---|
| `inventory_movements.movement_type` CHECK | drop + re-add including `PURCHASE_RETURN` | none for existing data (widening) |
| `companies.doc_numbering` (V9 seed) | add keys SUP/REQ/PO/GRN/CHG/PRET/SCN/SINV (`jsonb \|\|` merge — preserves MV/OS/ADJ/CNT) | none |
| `permissions` (V9 seed) | 23 new procurement permissions | none |
| `role_permissions` (V9 seed) | grants per role matrix | none |

## 4. Indexes & constraints highlights

- Unique: supplier code per company; PO/GRN/REQ/RET/CHG/CN numbers per company; `variant_cost_balances(variant_id)`; `variant_origin_stock(variant_id, origin)`; `(grn_id, po_line_id, shelf_location_id)` on GRN lines; `(charge_id, grn_line_id)` on allocations (prevents duplicate allocation).
- Performance: status+date DESC composite indexes on every document table; supplier FK indexes on all transaction tables; `idx_cost_layers_variant` for valuation queries.
- Immutability triggers: `variant_cost_history_immutable`; posted-document guards implemented in service state machines (rows never UPDATEd after POSTED; corrections via reversal rows).
- FK integrity: every transaction references `suppliers`, `purchase_orders`, `goods_receipts` with real FK constraints; `ON DELETE RESTRICT` semantics (default) — no orphan documents.

## 5. Data volume / migration strategy

Single forward migration V8 (~24 tables) + V9 (seed). Flyway `validate-on-migrate: true` ensures checksum integrity. Rollback strategy: forward-only (project convention); V8 script is transactional per statement batch; tested against fresh PostgreSQL 17 in IT before merge.
