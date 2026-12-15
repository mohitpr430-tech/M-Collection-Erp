# GOODS RECEIVING WORKFLOW (GRN — M COLLECTION ERP — Phase 3)

## 1. The cardinal rule

**Creating a purchase order never changes inventory. Only a POSTED goods receipt does.** The purchase module contains no stock calls; `GrnService.post` is the single gateway through which purchased goods enter the warehouse, and it drives stock, valuation and the PO state machine inside one atomic transaction.

## 2. Flow (approved PO → sellable stock)

```
Approved PO
  → goods arrival → select PO (scaffold shows ordered / already-received / REMAINING per line)
  → scan product barcode (reuses Phase 2 lookup: GET /barcode/lookup/{code})
  → variant identified → enter received qty (per line, per shelf)
  → quality inspection (accepted / damaged / rejected + quarantine shelf + notes)
  → confirm GRN (DRAFT — no stock effect)
  → POST GRN  (Idempotency-Key required)
      ├─ stock posting per quality bucket via StockPostingService
      │    accepted  → SELLABLE   at the receipt shelf
      │    damaged   → DAMAGED    at the receipt shelf
      │    rejected  → QUARANTINED at the quarantine shelf (or receipt shelf if none)
      ├─ cost layer created + weighted-average cost updated (CostingService)
      ├─ PO line received_qty updated, PO → PARTIALLY_RECEIVED / FULLY_RECEIVED
      └─ audit: GRN_POSTED (+ per-movement STOCK_POSTED)
  → Stock Ledger + balances updated
```

## 3. Document anatomy

`MC-GRN-######`; PO reference (NOT NULL — receiving only against approved orders), supplier + warehouse inherited from the PO, receipt date, received-by, supplier delivery challan, transport reference, notes. Lines are per (PO line × destination shelf): ordered qty snapshot, received, accepted, damaged, rejected, quarantine location, notes — with `accepted + damaged + rejected = received` enforced by a DB CHECK and the service layer. The same PO line may be received onto multiple shelves (multiple lines in one GRN) and across multiple GRNs (partial receiving).

## 4. Quality inspection

- At create time the full received quantity defaults to **accepted** (no damaged/rejected) — inspection refines the split before posting.
- `POST /goods-receipts/{id}/inspect` (GRN_INSPECT) records a `goods_receipt_inspections` row (inspector, timestamps, quantities, quarantine shelf, notes) and updates the line split; the split must still equal the received quantity.
- **Only accepted goods enter sellable inventory.** Damaged stock is visible (DAMAGED status at the receipt shelf) and rejected stock is quarantined — neither is sellable, neither is valued (WAC absorbs accepted quantities only).
- Photographs/documents can be attached at supplier or PO level in Phase 3; per-line photo uploads are recorded as a follow-up in the completion report (the inspection notes field carries the reference in the interim).

## 5. Barcode receiving

The receiving screen (GRN-003 / mobile MOB-002) reuses the existing Phase 2 barcode registry — `GET /barcode/lookup/{code}` returns product name, article, SKU, variant, size and packaging for the scanned code. No new barcodes are created by receiving and existing SKUs are never modified; the scan simply identifies the matching scaffold line (highlighted) so staff can enter quantities. Duplicate barcode creation remains impossible by the Phase 2 registry constraints.

## 6. Warehouse allocation & capacity

- Destination must be an ACTIVE shelf/bin belonging to the PO's warehouse (validated at create and post).
- Capacity is enforced by the Phase 2 engine at post time: consumption in pair-equivalents via packaging rules (boxed shoes 1.5, without-box 1.0 per location_capacity_rules) against `capacity_qty`; exceeding capacity fails the whole posting unless an authorized override reason (LOCATION_CAPACITY_OVERRIDE) is supplied — the override is audited.
- All inventory movements use the existing stock ledger; no duplicate inventory engine exists.

## 7. Idempotency & concurrency

- Posting requires an `Idempotency-Key`; a repeated key → 409. Re-posting a POSTED GRN → 409 regardless of key.
- The GRN row is locked `PESSIMISTIC_WRITE`; two concurrent posts of the same GRN → exactly one 200, the other 409 (verified by a concurrent test).
- The PO line row lock re-validates remaining quantity → concurrent GRNs cannot over-receive.

## 8. After posting

The GRN becomes immutable (state POSTED). Corrections happen through the document flows that already exist: wrong stock → stock adjustment; return to supplier → purchase return (which reverses stock and valuation); movement reversal for the underlying inventory movement remains available to INVENTORY_MOVEMENT_REVERSE holders with full audit.
