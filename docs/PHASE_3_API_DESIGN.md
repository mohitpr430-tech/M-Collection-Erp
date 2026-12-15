# PHASE 3 — PROCUREMENT API DESIGN (M COLLECTION ERP)

Conventions follow the existing codebase exactly: full paths under `/api/v1` (no context-path), controllers return DTOs directly (no envelope), lists return `PageResponse<T>{content,totalElements,page,size,totalPages}`, errors use `ApiError{status,code,message,path,correlationId,timestamp,fieldIssues[]}` (422 VALIDATION_FAILED with field issues, 409 CONFLICT/CONCURRENT_MODIFICATION, 403 FORBIDDEN), auth = `Authorization: Bearer <session-token>`, correlation via `X-Correlation-Id`, idempotency via `Idempotency-Key` header on posting endpoints.

Every endpoint is server-side permission-gated (`@PreAuthorize` + `Permissions.*` constants). `{id}` = UUID.

## Suppliers (`SUPPLIER_*`)
| Method & path | Permission | Notes |
|---|---|---|
| `GET /suppliers?q&type&origin&status&country&page&size` | SUPPLIER_VIEW | paged directory |
| `POST /suppliers` | SUPPLIER_CREATE | auto code (MC-SUP-xxxxxx); GSTIN/PAN format validated only when `country=INDIA` |
| `GET /suppliers/{id}` | SUPPLIER_VIEW | profile incl. contacts, addresses |
| `PUT /suppliers/{id}?v=` | SUPPLIER_EDIT | optimistic lock |
| `POST /suppliers/{id}/block` · `/unblock` | SUPPLIER_BLOCK | status control, audited |
| `POST /suppliers/{id}/archive` | SUPPLIER_EDIT | soft delete (`archived_at`) |
| `GET /suppliers/{id}/history?page&size` | SUPPLIER_VIEW | aggregated PO/GRN/return/credit-note timeline (real transactions) |
| `GET /suppliers/{id}/outstanding` | SUPPLIER_BALANCE_VIEW | opening + Σ balance transactions + open invoice refs |
| contacts/addresses/documents: `GET·POST /suppliers/{id}/contacts`, `/addresses`; documents `POST /suppliers/{id}/documents` (multipart), `GET /suppliers/{id}/documents`, `GET /supplier-documents/{id}/raw`, `DELETE` | per parent permission | reuse `StorageService` |

## Purchase requisitions (`PURCHASE_*`)
`GET /purchase-requisitions?status&q&page&size` (PURCHASE_VIEW) · `POST` (PURCHASE_CREATE) · `GET /{id}` · `PUT /{id}?v=` (DRAFT only) · `POST /{id}/submit` (PURCHASE_SUBMIT) · `POST /{id}/approve` / `/reject {reason}` (PURCHASE_APPROVE) · `POST /{id}/convert` (PURCHASE_CREATE; body: warehouseId; builds DRAFT PO from approved lines) · `POST /{id}/cancel`. Requisitions never change inventory — no stock calls anywhere in this controller.

## Purchase orders (`PURCHASE_*`)
`GET /purchase-orders?status&supplierId&q&page&size` · `POST` (PURCHASE_CREATE; DRAFT) · `GET /{id}` (lines + approvals + receiving progress) · `PUT /{id}?v=` (DRAFT/REJECTED only) · line ops `POST·PUT·DELETE /purchase-orders/{id}/lines...` (DRAFT only) · `POST /{id}/submit` (PURCHASE_SUBMIT → PENDING_APPROVAL) · `POST /{id}/approve` / `/reject {reason}` (PURCHASE_APPROVE) · `POST /{id}/send` (PURCHASE_EDIT; APPROVED→SENT_TO_SUPPLIER, records supplier ref no) · `POST /{id}/hold {reason}` / `/resume` (PURCHASE_APPROVE) · `POST /{id}/cancel {reason}` (PURCHASE_CANCEL; blocked when receiving started) · `GET /{id}/print` (PURCHASE_VIEW; print HTML, browser PDF). Editing after approval = 403; excess receiving = 422 with remaining qty in message.

## Goods receipts (`GRN_*`)
`GET /goods-receipts?status&supplierId&poId&q&page&size` · `GET /goods-receipts/next?poId={id}` (GRN_CREATE; draft scaffold from PO: ordered/already-received/remaining per line + suggested shelf) · `POST /goods-receipts {poId, lines:[{poLineId, variantId, shelfLocationId, receivedQty, damagedQty, rejectedQty, quarantineLocationId?}], supplierChallanNo, transportRef, receiptDate, notes}` (GRN_CREATE; DRAFT — no stock effect) · `GET /{id}` · `POST /{id}/inspect {lineId, acceptedQty, damagedQty, rejectedQty, quarantineLocationId?, notes}` (GRN_INSPECT; writes inspection record, adjusted quantities) · `POST /{id}/post` (GRN_POST, **Idempotency-Key required**): validates PO approved/over-receipt, then in ONE transaction posts `STOCK_RECEIPT` movements per line/status bucket (accepted→SELLABLE, damaged→DAMAGED, rejected→QUARANTINED), creates cost layers, applies WAC update, updates PO received qty + status, supplier activity. Barcode identify: existing Phase 2 barcode endpoint (`GET /barcodes/{code}`) reused by the GRN UI; no new duplicate-barcode path.

## Landed cost (`LANDED_COST_*` / `PURCHASE_COST_*`)
`GET /landed-costs?status&poId&page&size` (LANDED_COST_VIEW) · `POST /landed-costs {poId, chargeType, amount, chargeDate, invoiceRef, notes}` (LANDED_COST_CREATE; PENDING) · `POST /{id}/allocate {method: QUANTITY|VALUE|WEIGHT|MANUAL, manual: [{grnLineId, amount}], overrideReason?}` (LANDED_COST_CREATE; preview persisted as ALLOCATED; MANUAL requires LANDED_COST_APPROVE) · `POST /{id}/post` (LANDED_COST_APPROVE, Idempotency-Key): writes `inventory_valuation_adjustments` + applies value-only WAC update per variant + charge → POSTED. Later freight invoices = new charge against same PO; duplicate posting prevented by status + idempotency + unique (charge, grn_line) allocations.

## Purchase returns (`PURCHASE_RETURN_*`)
`GET /purchase-returns?status&supplierId&page&size` · `POST /purchase-returns {grnId, lines:[{grnLineId, qty, reasonCode, reasonNote}]}` (PURCHASE_RETURN_CREATE; eligible qty = received − already returned) · `GET /{id}` · `POST /{id}/approve` (PURCHASE_RETURN_APPROVE) · `POST /{id}/post` (PURCHASE_RETURN_POST, Idempotency-Key): one transaction — `PURCHASE_RETURN` movements out of SELLABLE stock at the receipt shelf (status-checked), valuation reversal at current WAC (policy doc), layer `qty_remaining` reduction, `variant_origin_stock` decrement, supplier credit-note reference auto-created, balance transaction CREDIT_NOTE. Posted returns are immutable; corrections via a new return/reversal.

## Payable foundation (`SUPPLIER_BALANCE_VIEW`, `SUPPLIER_EDIT`)
`GET /supplier-invoices?supplierId&status&page&size` · `POST /supplier-invoices {supplierId, invoiceNo, invoiceDate, dueDate, poId?, grnId?, invoiceAmount, advanceAmount, creditNoteAmount?, paymentTerms}` · `GET /{id}` · `POST /{id}/void` — **reference records only**; remaining = invoice − advance − credit notes − paid (read-only computation). Payment settlement is Phase 7 (documented, not built).

## Costing queries (`PURCHASE_COST_*`)
`GET /costing/variants/{variantId}` (PURCHASE_COST_VIEW: balance qty, avg cost, total value, origin split) · `GET /costing/variants/{variantId}/history?page&size` (immutable event list) · `GET /costing/valuation?warehouseId?` (aggregate portfolio valuation).

## Standard requirements per endpoint
Authentication (session token) → server-side authorization (authority check) → bean validation (`jakarta.validation`, 422 field issues) → `PageResponse` pagination on all lists → `GlobalExceptionHandler` error contract → `@Transactional` service boundaries (posting = single transaction, row locks via `StockPostingService`/`FOR UPDATE`) → `AuditService.record` on every state change → `Idempotency-Key` claim on post/approve money-affecting operations.
