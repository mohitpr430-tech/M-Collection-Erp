# PROCUREMENT API (M COLLECTION ERP — Phase 3)

Conventions (unchanged from Phase 1/2): full paths under `/api/v1`; DTOs returned directly; lists → `PageResponse{content,totalElements,page,size,totalPages}`; errors → `ApiError{status,code,message,path,correlationId,timestamp,fieldIssues[]}`; bearer session token; `X-Correlation-Id`; `Idempotency-Key` on posting endpoints (409 on reuse). Every route is `@PreAuthorize`-gated server-side; `{id}` is a UUID. The authoritative machine-readable contract is OpenAPI at `/swagger-ui.html` (springdoc).

## Suppliers
| Method & path | Permission | Notes |
|---|---|---|
| GET `/suppliers?q&type&origin&status&country&page&size` | SUPPLIER_VIEW | paged directory |
| POST `/suppliers` → **201** | SUPPLIER_CREATE | auto `MC-SUP-#####`; Indian GSTIN/PAN formats validated only for country=INDIA |
| GET `/suppliers/{id}` | SUPPLIER_VIEW | master + contacts + addresses |
| PUT `/suppliers/{id}?v=` | SUPPLIER_EDIT | optimistic lock (409 on stale) |
| POST `/suppliers/{id}/block` `{reason}` · `/unblock` | SUPPLIER_BLOCK | audited; blocked → PO creation 422 |
| POST `/suppliers/{id}/archive` | SUPPLIER_EDIT | soft delete; refused with open documents |
| GET `/suppliers/{id}/history?page&size` | SUPPLIER_VIEW | PO/GRN/return/credit-note/invoice timeline |
| GET `/suppliers/{id}/outstanding` | SUPPLIER_BALANCE_VIEW | opening + ledger Σ + open invoice refs |
| POST `/suppliers/{id}/documents` (multipart `file`,`docType`) · GET `.../documents` · GET `/suppliers/documents/{docId}/raw` · DELETE | SUPPLIER_EDIT / VIEW | ≤10 MB, no executables, SHA-256 stored |

## Purchase requisitions (never touch inventory)
GET `/purchase-requisitions?status&q&page&size` (PURCHASE_VIEW) · POST → 201 (PURCHASE_CREATE) · GET `/{id}` · PUT `/{id}?v=` (DRAFT) · POST `/{id}/submit` (PURCHASE_SUBMIT) · `/{id}/approve` · `/{id}/reject {reason}` (PURCHASE_APPROVE) · `/{id}/cancel` (PURCHASE_CANCEL). Convert: POST `/purchase-orders/from-requisition/{id}` `{warehouseId}` (PURCHASE_CREATE; requires one uniform preferred supplier; requisition → CONVERTED; new PO is DRAFT).

## Purchase orders
GET `/purchase-orders?status&supplierId&q&page&size` (PURCHASE_VIEW) · POST → 201 · GET `/{id}` (lines + approvals + totals) · PUT `/{id}?v=` · PUT `/{id}/lines?v=` (DRAFT/REJECTED only; 422 otherwise) · POST `/{id}/submit` → PENDING_APPROVAL · `/{id}/approve` · `/{id}/reject {reason}` · `/{id}/send {supplierRefNo?}` · `/{id}/hold {reason}` · `/{id}/resume` · `/{id}/cancel {reason}` (422 if goods received) · `/{id}/close`. Over-receipt during GRN post → 422 with remaining quantity in the message. Print: `/purchase/orders/{id}/print` (print-optimized HTML).

## Goods receipts
GET `/goods-receipts/next?poId=` (GRN_CREATE; scaffold: ordered/already-received/**remaining** per line, net unit price) · GET `/goods-receipts?status&supplierId&poId&q&page&size` (GRN_VIEW) · POST `/goods-receipts` → 201 (GRN_CREATE; DRAFT, **no stock effect**; per line: poLineId, variantId, shelfLocationId, receivedQty, damagedQty?, rejectedQty?, quarantineLocationId?) · GET `/{id}` · POST `/{id}/inspect {lineId, acceptedQty, damagedQty, rejectedQty, quarantineLocationId?, notes}` (GRN_INSPECT; split must equal received) · **POST `/{id}/post` + `Idempotency-Key`** (GRN_POST) — single transaction: stock per quality bucket + cost layers + WAC + PO progress; re-post → 409. Barcode identify reuses `GET /barcode/lookup/{code}` (BARCODE_SCAN).

## Landed cost
GET `/landed-costs?status&poId&page&size` (LANDED_COST_VIEW) · POST → 201 (LANDED_COST_CREATE; poId, chargeType, amount, chargeDate?, invoiceRef?, notes?) · GET `/{id}` · POST `/{id}/allocate {method: QUANTITY|VALUE|WEIGHT|MANUAL, weights?, manual?, overrideReason?}` (LANDED_COST_CREATE; MANUAL requires LANDED_COST_APPROVE; re-allocate allowed until posted) · **POST `/{id}/post` + `Idempotency-Key`** (LANDED_COST_APPROVE) — value-only WAC adjustments per variant; variant without stock on hand → 422 (charge stays ALLOCATED).

## Purchase returns & credit notes
GET `/purchase-returns?status&supplierId&page&size` (PURCHASE_RETURN_VIEW) · POST → 201 `{grnId, reasonCode, reasonNote?, lines:[{grnLineId, qty, reasonCode?}]}` (PURCHASE_RETURN_CREATE; eligibility enforced) · GET `/{id}` · POST `/{id}/approve` (PURCHASE_RETURN_APPROVE) · **POST `/{id}/post` + `Idempotency-Key`** (PURCHASE_RETURN_POST; DRAFT→422, posted→409) — stock out + valuation reversal + credit note + balance entry. GET `/supplier-credit-notes?status&supplierId&page&size` (PURCHASE_RETURN_VIEW).

## Payable foundation
GET `/supplier-invoices?supplierId&status&page&size` (SUPPLIER_BALANCE_VIEW) · POST → 201 `{supplierId, invoiceNo, invoiceDate, dueDate?, poId?, grnId?, invoiceAmount, advanceAmount?, creditNoteAmount?, paymentTerms?, notes?}` (SUPPLIER_EDIT) · GET `/{id}` (remaining computed, never stored) · POST `/{id}/void {reason}` (SUPPLIER_EDIT; balance compensating row) · GET `/supplier-invoices/supplier/{id}/transactions?limit` (append-only signed ledger). **Payment settlement is Phase 7 — `paid_amount` stays 0 and no payment endpoints exist.**

## Costing
GET `/costing/variants/{variantId}` (PURCHASE_COST_VIEW) — qty, avgCost, totalValue, originSplit, layers · GET `/costing/variants/{variantId}/history?page&size` — immutable event trail · GET `/costing/valuation` — portfolio aggregate + top-500 variant rows.
