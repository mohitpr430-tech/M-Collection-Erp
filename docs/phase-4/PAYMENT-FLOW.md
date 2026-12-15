# PAYMENT FLOW (M COLLECTION ERP — Phase 4)

## 1. Approved policy (stated once, enforced everywhere)

The counter invoice is issued and stock moves **exactly once** at checkout. Payment state is tracked independently and honestly:

- **CASH** = collected immediately at the counter (`status: PAID`). `tendered_amount` is recorded; `change_due = tendered − applied` on the sale.
- **UPI / CARD** = recorded with a transaction/reference id and status **PENDING**. A screenshot or a customer's word is never success — an authorized staff member (POS_VERIFY_UPI) must verify each payment (→ PAID, or → FAILED).
- The sale's `payment_status` = **PAID** only when collected (cash + verified electronic) ≥ grand total; otherwise **PARTIALLY_PAID** with `balance_due` visible on the invoice.
- **No silent credit**: checkout rejects any payment set whose applied total ≠ the payable amount. Unpaid/credit sales would require an explicitly authorized workflow that Phase 4 deliberately does not ship.
- Failed checkout → full rollback (no stock, no sale, no invoice number consumed beyond the rolled-back sequence row).
- Cancelled sale (manager) → payments CANCELLED, stock returned via REVERSAL.

## 2. Lifecycle diagram

```
CART (ACTIVE) ──checkout──► SALE (COMPLETED, payment_status PENDING/PARTIALLY_PAID/PAID)
   payments[]:
     CASH ────────────────► PAID (collected)
     UPI/CARD ──► PENDING ──verify(approve=true)──► PAID
                     └──verify(approve=false)──► FAILED
     any ──sale cancelled──► CANCELLED
     UPI/CARD ──refundable return posted──► REFUND_PROCESSING (→ REFUNDED when refund settlement completes, Phase 7+)
```

## 3. Split payments

Up to three entries in one checkout (any combination of CASH/UPI/CARD). Validation: every amount > 0; Σ applied == payable; CASH may carry a tendered amount ≥ applied (change due is computed on the sale, not lost between methods); UPI/CARD require a reference. The integration test covers CASH+UPI with a pending remainder and correct balance-due arithmetic.

## 4. Verification & reconciliation foundation

- `GET /sales?paymentStatus=PENDING` and the sale detail screen list unverified payments; verification writes `verified_by/verified_at` + audit (`PAYMENT_VERIFIED` / `PAYMENT_MARKED_FAILED`).
- Shift closing aggregates verified cash + pending/verified UPI/card per shift (real payment rows, not counters) so the drawer can be reconciled at end of day.
- Duplicate-payment protection: idempotency key on checkout; cart status transition; per-payment status guards (only PENDING can be verified).

## 5. What is intentionally NOT here

- **No live payment gateway** — no credentials, no approved integration. The payment record shape (`method/status/reference/txn_id`) is gateway-ready; a future integration only adds a callback that transitions PENDING → PAID/FAILED with audit.
- **No refund settlement engine** — posting an approved return flips the affected electronic payment to REFUND_PROCESSING; actually moving money is a finance workflow (Phase 7 per the approved roadmap). CASH refunds are recorded on the return and counted in the shift's expected-cash math.
- **No offline billing** — requires an explicitly designed sync mechanism; recorded as future work in KNOWN-ISSUES.md.
