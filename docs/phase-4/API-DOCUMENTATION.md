# API DOCUMENTATION (M COLLECTION ERP — Phase 4)

Conventions unchanged from Phases 1–3: `/api/v1`, DTOs only (no entities), `PageResponse{content,totalElements,page,size,totalPages}`, `ApiError{status,code,message,fieldIssues[]}`, bearer session auth, `X-Correlation-Id`, `Idempotency-Key` on all money-affecting posts (409 on reuse). Every endpoint is server-enforced via `@PreAuthorize`; the frontend checks are cosmetic.

## POS

| Method & path | Permission | Notes |
|---|---|---|
| GET `/pos/products/search?warehouseId&q&categoryId&limit≤50` | POS_ACCESS | variant rows with SKU/name/size/colour/price/category + **live SELLABLE stock** for the warehouse |
| GET `/pos/barcodes/{code}?warehouseId=` | POS_ACCESS | exact variant + price + stock; 404 POS unknown; retired/inactive products → 422 |
| POST `/pos/carts` → 201 | POS_CREATE_SALE | body: warehouseId, terminalId?, shiftId?, customer fields, invoiceDiscountAmount?, items[{variantId, qty, unitPrice?, discountPercent?, taxRatePercent?, hsn?}] — validates stock, active product, price overrides (POS_APPLY_DISCOUNT) and discount limits (above limit needs POS_APPROVE_DISCOUNT, approver recorded) |
| GET `/pos/carts/{id}` · PUT `/pos/carts/{id}?v=` | POS_ACCESS / CREATE_SALE | optimistic lock; re-validates everything on update |
| POST `/pos/carts/{id}/hold` · `/resume` · `/cancel` | POS_HOLD_SALE / RESUME_SALE / CREATE_SALE | hold ⇄ resume; held bills never touch stock |
| GET `/pos/carts/held` | POS_ACCESS | cashier's held bills |
| GET `/pos/settings` · PUT | POS_ACCESS / POS_MANAGE_SETTINGS | typed config (GST on/off, inclusive pricing, default rate, seller state, discount + variance limits, invoice text) |
| GET `/pos/terminals` · POST | POS_ACCESS / POS_MANAGE_SETTINGS | registers; duplicate code → 409 |
| GET `/pos/sessions` | POS_ACCESS | terminal registry (sessions = open shifts, see shifts) |

## Checkout & sales

| Method & path | Permission | Notes |
|---|---|---|
| POST `/pos/checkout` (+ `Idempotency-Key`) → 201 | POS_CREATE_SALE | `{cartId, payments[{method, amount, tenderedAmount?, referenceNo?, txnId?}], notes?}`. **One transaction**: cart lock → server re-pricing → tax → payment validation (Σ applied == grand total; CASH collected, UPI/CARD PENDING) → stock validation → ISSUE movements per pick location → invoice `MC-INV-######` → cart CONVERTED. Duplicate key → 409; cart re-checkout → 409 |
| GET `/sales?status&paymentStatus&cashierId&mobile&q&page&size` | POS_ACCESS | paginated history with methods + paid/balance |
| GET `/sales/{id}` | POS_ACCESS | full detail (items, payments, totals) |
| GET `/sales/{id}/invoice?reprint=true` | POS_ACCESS; reprint needs POS_REPRINT_INVOICE + audit | read-only — never a new sale or deduction |
| POST `/sales/{id}/cancel {reason}` | POS_CANCEL_SALE | stock returned via REVERSAL to pick locations; payments → CANCELLED; blocked when returns exist; 403 without permission |
| GET/POST `/sales/{id}/payments` · POST `/sales/{id}/payments/{paymentId}/verify {approve}` | POS_ACCESS / POS_VERIFY_UPI | PENDING → PAID or FAILED; sale payment status recomputed (PAID only when collected ≥ total) |

## Returns

| Method & path | Permission | Notes |
|---|---|---|
| GET `/sales/{id}/return-eligibility` | POS_CREATE_RETURN | per line: sold / returned / **eligible** / unit price |
| POST `/sales/{id}/returns` → 201 | POS_CREATE_RETURN | lines[{saleItemId, qty ≤ eligible, condition RESALABLE/DAMAGED/REJECTED, reasonCode?}] + reason + refundMethod/reference (POS_PROCESS_REFUND to record) + exchangeNote |
| GET `/sales/{id}/returns` · GET `/returns?status` · GET `/returns/{id}` | POS_ACCESS | lists + detail |
| POST `/returns/{id}/approve` | POS_APPROVE_RETURN | DRAFT → APPROVED |
| POST `/returns/{id}/post` (+ `Idempotency-Key`) | POS_PROCESS_REFUND | APPROVED → POSTED: RETURN_TO_STOCK movements per condition at the original pick location; electronic payments → REFUND_PROCESSING; duplicate → 409 |

## Cash register

| Method & path | Permission | Notes |
|---|---|---|
| POST `/pos/shifts/open {terminalId, openingCash, openingNotes?}` → 201 | POS_OPEN_SHIFT | one OPEN shift per register (409 otherwise) |
| POST `/pos/shifts/{id}/cash-movements {type: CASH_IN|CASH_OUT|EXPENSE, amount, reason}` | POS_OPEN_SHIFT | audited |
| POST `/pos/shifts/{id}/close {countedCash, closingNotes?}` (+ `Idempotency-Key`) | POS_CLOSE_SHIFT | computes expected = opening + cash sales − cash refunds + in − out − expenses; variance; over the configured limit → manager approval enforced (403 otherwise) |
| GET `/pos/shifts/{id}` · `/pos/shifts?status&terminalId&cashierId` · `/pos/shifts/open` | POS_ACCESS | immutable closed history |

## Reports

| Method & path | Permission | Notes |
|---|---|---|
| GET `/reports/sales/daily?from&to?` | POS_VIEW_SALES_REPORT | invoices, gross, discounts, tax, net, collected, outstanding, refunds, cancelled; cash/UPI/card collections (verified payments only) — Asia/Kolkata business days |
| GET `/reports/sales/products?from&to?` | POS_VIEW_SALES_REPORT | per SKU: sold, value, returned, net |
| GET `/reports/sales/cashiers?from&to?` | POS_VIEW_CASHIER_REPORT | per cashier: invoices, value, discounts, collections, method split, refunds |
| GET `/reports/sales/payments?from&to?` | POS_VIEW_SALES_REPORT | payment breakdown (daily summary shape) |

## Error codes introduced

`VALIDATION_FAILED` (422): stock insufficient (available qty in message), discount above limit, payment mismatch, over-return, refund method missing, GST rate range. `CONFLICT` (409): duplicate idempotency key, cart already converted, payment already verified, return already posted, register already open, shift already closed, duplicate terminal code. `NOT_FOUND` (404): unknown barcode, sale/cart/return/shift not found (cross-company lookups also 404).
