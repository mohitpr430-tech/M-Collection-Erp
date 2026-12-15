# PURCHASE RETURN POLICY (M COLLECTION ERP — Phase 3)

## 1. Scope

Returns of received goods back to the supplier, against an original POSTED goods receipt (`purchase_returns.grn_id` NOT NULL). Reasons (fixed set, line-level override): DAMAGED_PRODUCT, WRONG_PRODUCT, WRONG_SIZE, INCORRECT_QUANTITY, QUALITY_ISSUE, SUPPLIER_AGREEMENT, OTHER.

## 2. Workflow & permissions

```
Select supplier → select original GRN → select lines → qty + reason
  → DRAFT (PURCHASE_RETURN_CREATE)
  → APPROVED (PURCHASE_RETURN_APPROVE)
  → POSTED  (PURCHASE_RETURN_POST, Idempotency-Key) — one transaction:
      stock out (SELLABLE at the receipt shelf) → valuation reversal at current WAC
      → cost layers reduced (FIFO) → origin qty_returned updated
      → SupplierCreditNote reference + lines (rate = reversal rate)
      → signed supplier_balance_transactions entry (CREDIT_NOTE, negative)
      → audit PURCHASE_RETURN_POSTED
```

Posting a DRAFT return → 422; re-posting a POSTED return → 409 (duplicate guard + idempotency).

## 3. Eligibility & guards

- **Eligible qty per GRN line = accepted − Σ(returned or queued across DRAFT+APPROVED+POSTED returns)** — enforced in `PurchaseReturnService.create`; exceeding it is a 422.
- Stock is removed from the **receipt shelf, SELLABLE status only** — reserved stock is protected and insufficient stock fails the posting (negative inventory prohibited).
- Posted returns are immutable; corrections are new returns (supplier may re-ship) or stock adjustments by INVENTORY_ADJUSTMENT_APPROVE holders. Direct edits/deletes do not exist.
- Duplicate return posting prevented by the status machine + idempotency key.
- Original GRN and PO references are preserved on the return and its credit note.

## 4. Valuation

- Reversal is at the **current weighted-average cost** (approved policy — see WEIGHTED_AVERAGE_COSTING.md §3). The average cost itself is unchanged by a return at current cost (qty and value move together); when stock reaches zero the value goes to zero and the last average cost is retained on the balance for the next receipt.
- `inventory_cost_layers.qty_remaining` is reduced FIFO by received date — batch costs are never rewritten.
- `variant_origin_stock.qty_returned` increments for the origin of the returned PO line (China/India/Other).

## 5. Supplier credit notes

Posting auto-creates a credit-note REFERENCE (`MC-SCN-######`, amount = Σ qty × reversal rate, status ISSUED) with per-variant lines. Credit notes are reference records: application against invoices is visible via invoice `credit_note_amount` and the supplier outstanding computation, but the settlement engine (payments, aging, auto-application) is Phase 7 per the approved scope. The credit note also feeds the supplier balance ledger immediately, so outstanding reflects the expected recovery.

## 6. Verification

`Phase3EndToEndIntegrationTest.purchaseReturn_...`: over-return beyond received → 422; post-before-approve → 422; posting → SELLABLE reduced, WAC unchanged (return at current avg), credit note at 10 × ₹650 = ₹6,500 listed for the supplier; 91-qty second return vs 90 eligible → 422; re-post → 409; ledger reconciliation includes the PURCHASE_RETURN movement.
