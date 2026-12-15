# PURCHASE ORDER WORKFLOW (M COLLECTION ERP — Phase 3)

## 1. Document anatomy

**Header**: `MC-PO-######`, supplier (must exist, not BLOCKED, not archived), receiving warehouse, order date, expected delivery, supplier reference number, origin (derived from lines when uniform), currency (INR), payment/delivery terms (defaulted from supplier master), notes, snapshot totals.

**Lines** (one per variant, `uq_purchase_order_lines(po_id, variant_id)`): SKU/article/size snapshot at order time, origin (variant override → product default), packaging, **unit derived from product type — SHOES → PAIRS, CLOTHING/GENERAL → PIECES** (no incompatible unit can be entered; the field is computed, not user-supplied), ordered qty (≤ 2 dp), unit price, discount %, tax metadata (%). Line totals and header totals (subtotal, discount, tax, grand total) are computed server-side with BigDecimal (scale 4, HALF_UP). Recoverable input tax is **not** capitalized into inventory cost (see LANDED_COST_POLICY.md) — it is metadata on the line.

## 2. State machine (canonical)

```
DRAFT ──submit──► PENDING_APPROVAL ──approve──► APPROVED ──send──► SENT_TO_SUPPLIER
  ▲                    │ reject (reason)              │                    │
  │                    ▼                              │ hold               │
  └──────────────── REJECTED ◄─────────────────────────┼──── hold ──────────┤
                (submit again)                         ▼                    ▼
                                                     ON_HOLD ──resume──► APPROVED*
                       APPROVED/SENT/PARTIALLY_RECEIVED ──receiving──► PARTIALLY_RECEIVED
                                        all lines fully received ────► FULLY_RECEIVED ──close──► CLOSED
                       any pre-receiving state ──cancel (reason)──► CANCELLED
```
`*` resume returns to APPROVED when an approver had acted, else PENDING_APPROVAL (documented simplification — SENT_TO_SUPPLIER is not re-derived after a hold).

**`SUBMITTED`** exists in the approved status enum for API compatibility; the UI and tests use `PENDING_APPROVAL` as the awaiting-approval state (see PHASE_3_REPOSITORY_AUDIT.md K-36).

## 3. Permission gates (all enforced server-side, twice)

| Transition | Permission |
|---|---|
| Create / edit DRAFT+REJECTED / replace lines / send | `PURCHASE_CREATE` / `PURCHASE_EDIT` |
| Submit | `PURCHASE_SUBMIT` |
| Approve / reject / hold / resume / close | `PURCHASE_APPROVE` |
| Cancel | `PURCHASE_CANCEL` |

## 4. Edit protection

- Lines and header are editable **only** in DRAFT or REJECTED — attempts in any other state return 422 with guidance (cancel + recreate, or a future amendment workflow).
- Optimistic locking (`?v=`) → 409 CONCURRENT_MODIFICATION on stale edits.
- Every workflow action appends an immutable `purchase_order_approvals` row (action, actor name, comment, timestamp) and an audit record.

## 5. Receiving integration

- Receiving is only possible against APPROVED / SENT_TO_SUPPLIER / PARTIALLY_RECEIVED orders.
- `GET /goods-receipts/next?poId=` returns the per-line ordered/received/**remaining** scaffold — partial receiving (e.g. 100 → 60 → 40) is first-class; PO status flips to PARTIALLY_RECEIVED then FULLY_RECEIVED automatically inside the GRN posting transaction.
- **Over-receipt is rejected** by `recordReceipt` inside the posting transaction under a PO-line row lock — concurrent GRNs for the same PO cannot collectively exceed ordered quantities. Excess receiving requires an authorized PO amendment (deliberately not implemented as a silent override).
- Cancellation is blocked once any quantity has been received; fully/partially received orders are closed explicitly.

## 6. Printing / PDF

`/purchase/orders/:id/print` renders a print-optimized document (header, line table, totals, terms note); the browser's print-to-PDF produces the supplier copy. Server-side PDF generation was deliberately not added in Phase 3 (no new dependencies mid-phase; recorded in the completion report).

## 7. Requisition conversion

`POST /purchase-orders/from-requisition/{id}` (PURCHASE_CREATE) converts an APPROVED requisition: all lines must carry the **same preferred supplier** (else 422 — one PO per supplier), quantities/prices flow from the requisition, the requisition becomes CONVERTED with `converted_po_id` set. Requisitions never change inventory at any stage.
