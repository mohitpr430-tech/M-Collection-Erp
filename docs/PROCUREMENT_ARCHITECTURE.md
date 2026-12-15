# PROCUREMENT ARCHITECTURE (M COLLECTION ERP — Phase 3)

## 1. Position in the system

Procurement is a **new modular monolith slice** (`com.mcollection.erp.supplier|purchase|grn|costing|landedcost|returns|payable`) that reuses every Phase 1/2 platform service unchanged:

| Platform service | Role in procurement |
|---|---|
| `StockPostingService` (Phase 2) | The ONLY writer of stock balances + immutable ledger. GRN posting calls `postAdd` per quality bucket; returns call `postRemove`. Capacity, non-negative stock and reserved-stock protection come for free. |
| `CostingService` (new, Phase 3) | Perpetual moving weighted-average valuation. Runs in the SAME transaction as stock posting (Propagation.MANDATORY) so stock + value commit atomically. |
| `DocNumberService` | Atomic document numbers: MC-SUP/REQ/PO/GRN/CHG/PRET/SCN. |
| `IdempotencyService` | Duplicate-posting protection on every money-affecting post. |
| `AuditService` | MANDATORY-propagation audit for every workflow transition. |
| RBAC (`Permissions` + `permissions` table) | 23 new procurement permissions enforced by `@PreAuthorize` + in-service `SecurityUtils.requirePermission`. |
| `StorageService` | Supplier document attachments. |

## 2. Workflow graph (documents and their state machines)

```
Supplier (ACTIVE/BLOCKED) ──► PurchaseRequisition ──► (convert) ──► PurchaseOrder ──► GoodsReceipt ──► POST
  DRAFT→SUBMITTED→APPROVED→CONVERTED      DRAFT→PENDING_APPROVAL→APPROVED→SENT→
                                                       PARTIALLY/FULLY_RECEIVED→CLOSED      DRAFT→POSTED
                                                                  │                          │
                                                     (cancel / hold / resume guards)   stock ledger +
                                                                                       WAC update
PurchaseCharge ──allocate──► LandedCostAllocations ──► POST ──► value-only WAC adjustment
PurchaseReturn ──approve──► POST ──► stock out + valuation reversal + SupplierCreditNote + balance txn
SupplierInvoiceReference + SupplierBalanceTransaction (append-only) ──► outstanding
```

**Invariants enforced by design**
1. Creating/approving a PO never touches inventory — the purchase module has no stock calls.
2. Only `GRN post` increases inventory; it is a single DB transaction: PO-line lock → over-receipt validation → stock movements per quality bucket → cost layers + WAC → PO status advance → audit.
3. Only `return post` decreases purchased inventory; same single-transaction pattern with a credit-note reference and a signed balance entry.
4. `variant_cost_history` and `supplier_balance_transactions` are append-only (DB triggers, mirroring `stock_ledger`).
5. Landed cost posts are value-only WAC adjustments with per-line allocation breakdown preserved; the charge cannot be posted twice (status + idempotency + unique `(charge, grn_line)`).

## 3. Concurrency model

- **GRN post**: `GoodsReceipt` row `PESSIMISTIC_WRITE` + `Idempotency-Key` claim + PO line row lock inside `recordReceipt`. Two concurrent posts of the same GRN → one commits, the other gets 409 CONFLICT.
- **WAC updates**: `variant_cost_balances` row locked (`lockByVariant`) → serialized per variant; multiple variants post in line order.
- **PO receiving**: PO line row lock re-validates remaining quantity inside the transaction → concurrent GRNs for the same PO cannot over-receive.
- **Shelf capacity**: inherited from the posting engine (deterministic balance-row lock order + location row lock).
- **Returns**: return row lock + `postRemove`'s `validateSufficient` (SELLABLE, reserved-protected).

## 4. Transaction boundaries

Every controller action maps to exactly one service `@Transactional` method. `StockPostingService`/`CostingService`/`DocNumberService`/`IdempotencyService`/`AuditService` all use `REQUIRED`/`MANDATORY` propagation — they join the caller's transaction. A failure anywhere (over-receipt, capacity, negative stock, missing inspection split) rolls back stock, costing, document state and audit atomically.

## 5. Data model summary

24 new tables in V8 (suppliers×4, requisitions×2, POs×3, GRN×3, landed cost×3, returns/credit notes×4, payable×2, costing×4) + widening of `inventory_movements.movement_type` (`PURCHASE_RETURN`). V9 seeds 23 permissions, role grants and doc-number prefixes. Full detail: `PHASE_3_DATABASE_IMPACT.md`.

## 6. Deliberate non-goals (recorded)

- No Redis/RabbitMQ introduction (nothing requires them at this scale; recorded in audit K-32).
- `SUBMITTED` PO status retained as an enum alias for API compatibility with the approved status list; the engine's canonical "awaiting approval" state is `PENDING_APPROVAL`.
- Weight-based landed-cost allocation requires per-line weights (products carry no weight data); supplied per line via the API, defaulting to 1.
- Full payment settlement, GST filing, POS and sales channels remain future phases per the brief.
