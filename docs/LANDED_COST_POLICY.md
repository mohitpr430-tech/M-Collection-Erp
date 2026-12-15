# LANDED COST POLICY (M COLLECTION ERP — Phase 3)

## 1. What lands in inventory cost

| Component | Treatment |
|---|---|
| Base purchase price | PO line unit price — capitalized on GRN post (accepted qty × net unit cost) |
| Supplier discount | PO line discount % — reduces the capitalized unit cost at receipt |
| International freight | `purchase_charges` — allocated + posted as a value-only WAC adjustment |
| Domestic transportation | `purchase_charges` — same |
| Customs duty | `purchase_charges` — same |
| Insurance | `purchase_charges` — same |
| Packaging | `purchase_charges` — same |
| Other approved expenses | `purchase_charges` (type OTHER) — same |
| **Recoverable input tax (GST)** | **NOT capitalized** — tax metadata stays on the PO line; it is an input-credit, not a cost (standard Indian practice). Policy may be revisited per-document in a later phase. |

Worked example from the approved brief: purchase ₹50,000 + international freight ₹5,000 + customs ₹8,000 + local transport ₹2,000 = **₹65,000 for 100 pairs → ₹650/pair landed cost**. The integration suite reproduces exactly this: a 100-pair PO @ ₹500 posted, a ₹15,000 charge allocated and posted, then the variant WAC asserted at ₹650.000000 with total value ₹65,000.

## 2. Allocation methods

Allocations are computed over the PO's **POSTED GRN lines, accepted quantities only** (damaged/rejected goods never entered sellable inventory or valuation).

| Method | Basis | Notes |
|---|---|---|
| `QUANTITY` | accepted pairs/pieces | e.g. 100 pairs → uniform per-pair charge |
| `VALUE` | accepted qty × net unit price | recommended when lines mix price points |
| `WEIGHT` | per-line weights supplied in the request | products carry no weight master in Phase 3; weights default to 1 when omitted |
| `MANUAL` | user-supplied amounts per GRN line | Σ must equal the charge exactly (validated); requires `LANDED_COST_APPROVE` + override reason (audited) |

Rounding: shares scale 4 HALF_UP; the rounding residual is pushed onto the last line so Σallocations == charge amount exactly (`LandedCostAllocator`, unit-tested).

## 3. Lifecycle & controls

```
PENDING ──allocate──► ALLOCATED ──post──► POSTED
   │                     │ re-allocate allowed until posted
   └─cancel──────────────┘ (status CANCELLED)
```

- Allocation is persisted per (charge × GRN line) — **the original breakdown is preserved forever**; unique constraint prevents duplicate allocations of the same line to one charge.
- Posting requires `LANDED_COST_APPROVE` and an `Idempotency-Key`; posting twice → 409.
- Posting writes one `inventory_valuation_adjustments` row per allocation (charge reference, reason) and applies the value-only WAC delta per variant (`LAND_COST` history event). If a variant has no stock on hand (fully sold before the charge arrives), the posting is rejected 422 — the charge stays ALLOCATED for manual review rather than losing the cost silently.
- **Later freight invoices** are simply additional charges against the same PO (new charge rows) — they post as further adjustments without rewriting receipt costs or history.

## 4. Duplication guards

Status machine + idempotency key + unique `(charge_id, grn_line_id)` allocation + per-variant row lock during posting. The integration suite verifies duplicate posting → 409 and allocation totals → exact charge amount.
