# POS ARCHITECTURE (M COLLECTION ERP — Phase 4)

## 1. Position in the system

Phase 4 adds the retail sales slice (`com.mcollection.erp.pos`, `sales`, `cashreg`, `report`) on top of the unchanged platform:

```
barcode_registry (Phase 2)  ──►  POS barcode identify
product_variants.selling_price ─►  pricing (read-only; POS never mutates master prices)
StockPostingService (Phase 2) ──►  ISSUE (sale), RETURN_TO_STOCK (return), REVERSAL (cancel)
DocNumberService              ──►  MC-INV-###### / MC-RET-######
IdempotencyService            ──►  checkout, verify, return post, shift close
AuditService                  ──►  every §19 action
RBAC (Permissions + V11 seed) ──►  18 POS permissions, CASHIER / STORE_MANAGER roles
```

## 2. Document graph & state machines

```
pos_carts (ACTIVE ⇄ HELD, → CONVERTED at checkout, → CANCELLED)
   │  checkout (Idempotency-Key, one transaction)
   ▼
sales (COMPLETED ──cancel──► CANCELLED)   payment_status: PENDING / PARTIALLY_PAID / PAID
   ├─ sale_items   (price/discount/tax snapshot — invoice stays historically accurate)
   ├─ sale_payments (CASH=collected; UPI/CARD=PENDING → verify → PAID/FAILED)
   │                    └─ refund via sales_returns (REFUND_PROCESSING/REFUND_APPLIED on return)
   └─ sales_returns (DRAFT → APPROVED → POSTED; immutable original sale)
cash_register_shifts (OPEN → CLOSED; variance > limit requires manager approval)
   └─ cash_movements (CASH_IN / CASH_OUT / EXPENSE)
```

**Invariants**
1. Cart operations never touch stock.
2. Stock is deducted exactly once per sale, inside the checkout transaction (`ISSUE` movements per pick location, invoice number as reference).
3. Invoice reprint (`GET /sales/{id}/invoice?reprint=true`) is read-only + audited — never a new sale, never a second deduction.
4. Failed checkout (validation, stock, payment mismatch) rolls back everything; duplicate checkout with the same key returns the original invoice.
5. Returns never edit the original sale or ledger — new documents, new movements.
6. Completed sales are immutable except payment-status progress (verify/refund transitions) and explicit manager cancellation (which returns stock via `REVERSAL`).

## 3. Checkout transaction (the money-critical path)

```
IdempotencyService.claim("POS_CHECKOUT", cartId|key)
├─ load + lock cart (PESSIMISTIC_WRITE), status must be ACTIVE
├─ re-price every line server-side from master prices (client prices are never trusted)
├─ validate discounts: item % ≤ cashier limit, else requires approvedBy manager + POS_APPROVE_DISCOUNT
├─ validate stock: Σ available (SELLABLE, on_hand − reserved) per variant ≥ qty  → else 422 STOCK_INSUFFICIENT
├─ tax: TaxMath per line (GST on/off, inclusive/exclusive, CGST+SGST vs IGST by seller/customer state)
├─ payments: Σ applied == grand_total (no silent credit); CASH collected now, UPI/CARD PENDING
├─ doc number MC-INV-######; persist sale + items + payments (+ stock_allocations JSONB)
├─ stock deduction: per variant, pick locations in deterministic code order until qty fulfilled
│    (StockPostingService.postRemove, movement ISSUE, reference = invoice number)
├─ cart → CONVERTED; shift link recorded when a shift is open
└─ audit SALE_COMPLETED (+ payments, discounts, totals)
```

Concurrency: cart row lock + posting-engine balance row locks (deterministic order) → concurrent checkouts of the same last unit: exactly one succeeds (verified by test 23).

## 4. Tax engine (foundation for Phase 8)

- `pos_settings.gst_enabled` (default OFF — M Collection GST is disabled by design in Phase 1 company settings) and `prices_tax_inclusive`.
- Seller state = `pos_settings.seller_state` (falls back to `companies.state`; NULL ⇒ intra-state). Customer state from the cart; different non-null states ⇒ IGST, else CGST+SGST (half each).
- Rate: `pos_settings.default_gst_rate_percent` with optional per-line override supplied by the cart (validated 0–28, audited when non-default). No per-product hardcoded rates.
- Inclusive pricing: taxable = gross / (1 + rate); exclusive: tax added on top. Rounding HALF_UP scale 2 per component; invoice-level discount is a post-tax reduction of the payable amount (documented policy — per-line discounts do affect taxable values).

## 5. Performance design

- Barcode identify: unique index on `barcode_registry.code` — O(1).
- Product search: single SQL join (variant × product × aggregated SELLABLE stock) with trigram-less prefix/ILIKE filters + pagination; fast at counter scale.
- Sales history: status+date DESC composite index, supplier/customer/cashier filters indexed, paginated responses everywhere.
- Idempotent, transactional checkout; duplicate payment protection via cart-status transition + idempotency claim.

## 6. Frontend

One POS route tree under `/pos` reusing the approved design system; keyboard-first billing (barcode input focused, Enter adds, quantity editable inline), hold/resume, payment modal with change-due and split entries, invoice preview with A4 + 80 mm/58 mm thermal print styles. All screens consume real APIs; loading/empty/error/confirm states throughout.
