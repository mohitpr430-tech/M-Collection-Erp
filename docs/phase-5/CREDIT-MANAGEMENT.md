# CREDIT MANAGEMENT (M COLLECTION ERP — Phase 5)

## 1. The approved formula

```
Available Credit = Approved Credit Limit − Current Credit Exposure
Current Credit Exposure = Σ outstanding(COMPLETED wholesale invoices: grand − paid − credit_note)
                        + Σ (CONFIRMED-and-later orders' grand_total − invoiced portions)
```
Settled or cancelled transactions are excluded. Committed (confirmed but not yet invoiced) order value counts — placing five orders just under the limit cannot hide exposure.

## 2. Validation at order confirmation (the only gate that matters)

`confirm` runs in ONE transaction: the **customer row is locked pessimistically**, then exposure is recomputed (so concurrent confirmations serialize — the loser reads the winner's committed order and fails; verified by the race test). Checks, in order:

1. Customer status must be ACTIVE.
2. Credit status should be ACTIVE (ON_HOLD/SUSPENDED/BLOCKED/NOT_ENABLED → exception required).
3. Any overdue outstanding (invoice past due_date with balance > 0) → exception required. (Policy: any overdue blocks — the brief's "maximum overdue amount" is realized as the strict rule, documented; a per-customer threshold column was deliberately not added.)
4. `exposure + order grand_total ≤ credit_limit`, else exception required.

A failing check produces a 422 listing the numbers (available credit, projected exposure, limit, overdue, credit status) — never a silent pass.

## 3. Exceptions are authorized, recorded and auditable

- Only **CREDIT_OVERRIDE_APPROVE** holders (FINANCE_MANAGER, ADMINISTRATOR) may pass `overrideApproved=true` with a mandatory reason. Wholesale managers and salespersons are rejected 403 (verified by test).
- Every exception writes `customer_credit_approvals` (type ORDER_EXCEPTION, amount = order total, actor, reason, order reference) + audit `CREDIT_EXCEPTION_APPROVED` with before/after exposure figures. The order is flagged `credit_exception=true` for reporting.
- Limit/status changes (CREDIT_LIMIT_EDIT) write audit + a LIMIT_CHANGE approval row.
- BLOCKED customers: their orders are rejected outright at creation AND confirmation; the exception path exists only through explicit finance action (brief's "without authorized approval").

## 4. Concurrency guarantees

- Customer-row lock during confirm and during receipt allocation → serialized per customer.
- Order-row lock during confirm/cancel/fulfill/invoice (idempotency keys additionally guard duplicates).
- Exposure SQL is the single source of truth (no cached balances to drift); reports recompute the same formula.

## 5. Outstanding & aging

Invoice outstanding = `grand_total − paid_total − credit_note_total`. Aging uses the **due date** (invoice date + customer credit period), never the creation date: NOT_DUE / 1–30 / 31–60 / 61–90 / ABOVE_90 (pure function, unit-tested; SETTLED invoices do not age).
