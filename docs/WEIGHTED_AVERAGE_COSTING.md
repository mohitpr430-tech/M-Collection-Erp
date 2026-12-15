# WEIGHTED AVERAGE COSTING (M COLLECTION ERP — Phase 3)

## 1. Approved policy

**Perpetual Moving Weighted Average**, maintained per sellable variant, company-wide (single legal entity, INR):

```
New Average Cost = ((Existing Qty × Existing Avg Cost) + (New Accepted Qty × New Landed Unit Cost))
                   / (Existing Qty + New Accepted Qty)
```

Worked example from the approved brief — existing 20 pairs × ₹500 = ₹10,000, new purchase 30 pairs × ₹600 = ₹18,000 → 50 pairs = ₹28,000 → **₹560/pair**. This exact example is asserted in `WacMathTest` and the integration suite verifies the same arithmetic end-to-end through real GRN postings.

## 2. Implementation

| Element | Design |
|---|---|
| `WacMath` | Pure static BigDecimal functions (scale 6 HALF_UP for unit cost, scale 4 for value). **No float/double anywhere.** |
| `variant_cost_balances` | One row per variant: qty_on_hand, avg_cost(19,6), total_value(19,4), version. Row-locked (`FOR UPDATE`) per update → concurrent receipts serialize. |
| `inventory_cost_layers` | **Preserved batch costs** per GRN line (unit cost, qty, qty_remaining, origin, status OPEN/EXHAUSTED/REVERSED). Never rewritten — valuation uses the WAC balance; layers exist for traceability, credit-note rate references and audit. |
| `variant_cost_history` | Immutable event trail (DB trigger blocks UPDATE/DELETE): GRN_POST / LAND_COST / PURCHASE_RETURN / COST_ADJ with qty/cost/value before→after and value delta. |
| `variant_origin_stock` | Origin-wise (CHINA / INDIA / OTHER) cumulative received/returned quantities per variant — origin tracking without splitting valuation. |
| `CostingService` | `Propagation.MANDATORY` — executes inside the caller's posting transaction (GRN post, landed-cost post, return post), so stock + value + document state commit atomically or not at all. |

## 3. Event handling

- **GRN post** (`applyGrnReceipt`): accepted quantity × PO net unit price (unit price × (1 − discount%), tax NOT capitalized) enters the average. First receipt adopts the unit cost exactly.
- **Landed cost post** (`applyValueAdjustment`): value-only delta spread over qty on hand — `newAvg = (qty × avg + Δvalue) / qty`. Requires stock on hand (else 422: the charge stays ALLOCATED for review — no silent value on zero stock). Event LAND_COST; the valuation-adjustment row preserves the charge reference.
- **Purchase return** (`applyReturn`): reverses at the **current average cost** (approved policy — under perpetual moving average there is no per-batch carrying value in the balance); layers are reduced FIFO by received date for traceability without rewriting batch unit costs. qty must not exceed the balance (negative valuation prohibited). Value returned to the caller becomes the credit-note reference rate.

## 4. Rules enforced

1. Never silently rewrite historical costs — every change is a new history event; layers preserved.
2. Consistent rounding: unit cost scale 6, values scale 4, HALF_UP everywhere.
3. Concurrency: cost-balance row lock + posting-engine balance locks; duplicate posting prevented by idempotency keys + status guards.
4. Negative inventory prohibited (`StockPostingService.validateSufficient` + cost-balance guard).
5. Origin records preserved: per-origin quantities tracked; origin-specific batch costs live in layers; valuation stays variant-level WAC (documented decision — IMPLEMENTATION_PLAN.md §design 2).
6. Returns/valuation reversals supported with full audit.

## 5. Verification (real runs, fresh PostgreSQL)

- `WacMathTest` (10 tests): brief example, first-receipt adoption, scale/rounding, zero-qty guards, value-delta brief example (₹15,000 over 100 pairs @ ₹500 → ₹650), negative-value rejection, multi-origin roll-up.
- `Phase3EndToEndIntegrationTest`: WAC across three partial receipts (60@500 + 40@500 + 20@600 → 516.666667, value 62,000), landed cost 500→650, returns at current WAC without changing the average, history event assertions, origin split assertions, ledger reconciliation (Σ ledger deltas == balances).
