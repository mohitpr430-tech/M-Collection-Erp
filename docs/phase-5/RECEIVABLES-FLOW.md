# RECEIVABLES FLOW (M COLLECTION ERP — Phase 5)

## 1. Money states are honest

```
Receipt (MC-RCP-######)
  PENDING ──verify(approve)──► VERIFIED ──allocate──► PARTIALLY_ALLOCATED ──► FULLY_ALLOCATED
     └─verify(reject)──► FAILED                       any posted state ──reverse──► REVERSED
```

- **PENDING money is never collected money**: it does not reduce outstanding, does not count in collections reports (reported separately as pending), and cannot be allocated.
- Verification requires **PAYMENT_VERIFY** (finance/admin) — the recording collector cannot self-verify (tested 403).
- Non-cash methods require a transaction/reference at creation — a screenshot is not proof (mirrors the Phase 4 UPI rule).

## 2. Allocation rules (one transaction, customer-row locked)

- Receipt must be VERIFIED/PARTIALLY/FULLY_ALLOCATED.
- Σ allocation lines ≤ receipt `unallocated_amount` (amount − allocated_amount).
- Each line ≤ that invoice's outstanding (`grand − paid − credit_note`); invoices belong to the same customer; cancelled invoices reject.
- Effect: invoice `paid_total += amount`; receipt `allocated_amount += Σ`; status recomputed. Allocation rows are immutable — no edit/delete endpoints exist.
- Unallocated remainder stays as a **customer advance** (surfaces on the outstanding dashboard and credit view).

## 3. Reversal, never deletion

REVERSED (PAYMENT_REVERSE, reason mandatory) restores every allocated invoice's `paid_total` in the same transaction and marks the receipt; the audit row records what moved. Posted financial rows are never deleted anywhere in Phase 5.

## 4. Outstanding dashboard

Per customer: credit limit, status, total outstanding, current due (not-yet-due buckets), overdue amount, available credit (credit formula), unallocated advances, last payment date (verified receipts only), oldest outstanding invoice. Invoices list rows carry their own aging bucket. Figures recompute from live SQL — no cached balances.

## 5. Statement

Chronological real documents: INVOICE (debit), RECEIPT (credit, shows allocated portion), APPLIED CREDIT_NOTE (credit), with a running balance. **Opening balance is explicitly "not migrated — statement runs from ERP go-live records"**; the closing balance equals the live outstanding (verified by test). No invented values.

## 6. Wholesale returns & credit notes (reuse of the Phase 4 architecture)

Return eligibility = invoiced − returned(queued+posted) per line; conditions RESALABLE/DAMAGED/REJECTED restock via `RETURN_TO_STOCK` at the original fulfillment location (SELLABLE/DAMAGED/QUARANTINED respectively). Approval records refund method + reference (WHOLESALE_RETURN_APPROVE); posting (CREDIT_NOTE_CREATE) issues **exactly one** credit note per return (partial-unique index + service guard) whose application reduces the invoice outstanding, capped at that outstanding. Original invoices and ledger entries are never edited.
