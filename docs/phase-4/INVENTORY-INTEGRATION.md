# INVENTORY INTEGRATION (M COLLECTION ERP — Phase 4)

## 1. The single stock engine, unchanged

POS performs **zero direct stock manipulation**. Every quantity change goes through Phase 2's `StockPostingService` — the only writer of `stock_balances` and the immutable `stock_ledger` — which supplies non-negative-stock validation, reserved-stock protection, shelf-capacity checks in pair-equivalents, deterministic row-lock ordering and audit.

## 2. Movements by workflow

| Workflow | Movement type | Direction | Stock status | Location |
|---|---|---|---|---|
| Checkout (sale) | `ISSUE` | out | SELLABLE | per pick location (deterministic shelf order until qty fulfilled) |
| Return — resalable | `RETURN_TO_STOCK` | in | SELLABLE | the original pick location (from `sales.stock_allocations`) |
| Return — damaged | `RETURN_TO_STOCK` | in | DAMAGED | original pick location |
| Return — rejected | `RETURN_TO_STOCK` | in | QUARANTINED | original pick location |
| Sale cancellation | `REVERSAL` | in | SELLABLE | original pick locations, line by line |

Every movement carries the document reference (invoice number, return number, cancellation) + reason + actor; the ledger remains the single source of truth and reconciles with balances (asserted by the IT suite for all touched variants).

## 3. Checkout stock discipline

1. **Carts never touch stock** — adding, editing, holding, resuming and abandoning bills move nothing.
2. Availability is checked **three times**: when an item enters the cart (live query), at checkout re-validation, and inside `postRemove` under the balance row lock (the authoritative check).
3. Multi-shelf fulfilment: if no single shelf holds the quantity, the deduction splits across shelves in code order and the split is persisted on `sales.stock_allocations` so returns/cancellations restock where the goods came from.
4. **Overselling is impossible without an explicitly configured exception** (none is configured or implemented): the last unit can only be sold once — proven by the concurrent-checkout test (N racing carts for N units → exactly N succeed, stock lands at zero, ledger gains N ISSUE rows).
5. Failed checkouts (stock race, payment mismatch) roll back the entire transaction including any movements already posted.

## 4. Returns discipline

- Eligibility = sold − Σ(returned or queued across DRAFT/APPROVED/POSTED returns); enforced server-side.
- Original sale rows and ledger entries are never edited — returns are new documents with new movements; cancellation is a reversal document, not a deletion.
- Only RESALABLE goods re-enter available stock; damaged/rejected go to their non-sellable statuses (asserted by tests 16/17).
