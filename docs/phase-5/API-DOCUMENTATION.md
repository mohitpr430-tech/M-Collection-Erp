# API DOCUMENTATION (M COLLECTION ERP — Phase 5)

Conventions unchanged: `/api/v1`, DTOs only, `PageResponse{content,totalElements,page,size,totalPages}`, `ApiError{status,code,message,fieldIssues[]}`, bearer auth, `Idempotency-Key` on money-affecting posts (409 on reuse), `X-Correlation-Id` in every error. All authorization is `@PreAuthorize` server-side.

## Customers & credit

| Method & path | Permission | Notes |
|---|---|---|
| GET `/customers?status&categoryId&salespersonId&q&page&size` | WHOLESALE_ACCESS | paginated directory |
| POST `/customers` → 201 | CUSTOMER_CREATE | duplicate code/GSTIN → 409; invalid mobile/email → 422 |
| GET/PUT `/customers/{id}` | WHOLESALE_ACCESS / CUSTOMER_EDIT | status changes additionally need CUSTOMER_BLOCK |
| GET `/customer-categories` · POST | WHOLESALE_ACCESS / CUSTOMER_CREATE | configurable categories |
| GET `/customers/{id}/credit` | CREDIT_VIEW | limit, exposure (invoice + committed orders), available, overdue, advances, last payment, oldest invoice, approval trail |
| PUT `/customers/{id}/credit` | CREDIT_LIMIT_EDIT | audited + LIMIT_CHANGE approval row |
| POST `/customers/{id}/credit/approve?orderId=` | CREDIT_OVERRIDE_APPROVE | records an ORDER_EXCEPTION approval (reason mandatory) |

## Price lists

| Method & path | Permission | Notes |
|---|---|---|
| GET `/wholesale/price-lists` · `/{id}` | PRICE_LIST_VIEW | with items |
| POST `/wholesale/price-lists` | PRICE_LIST_CREATE | future/expired windows allowed to store; resolution filters |
| PUT `/wholesale/price-lists/{id}` | PRICE_LIST_EDIT | `isDefault` exclusive flag |
| POST `/wholesale/price-lists/{id}/items` | PRICE_LIST_EDIT | fixed_price XOR discount_percent; min_qty tier |
| POST + GET `/wholesale/price-lists/{id}/assignments` | PRICE_LIST_EDIT / VIEW | scope CUSTOMER or CATEGORY |
| GET `/wholesale/price-resolve?variantId&qty&customerId` | WHOLESALE_ACCESS | resolved unit price + applied source (list code / MASTER) |

## Quotations

| Method & path | Permission | Notes |
|---|---|---|
| POST `/wholesale/quotations` → 201 | QUOTATION_CREATE | prices resolved + frozen; only ACTIVE customers |
| GET list/detail | WHOLESALE_ACCESS | past-valid_until DRAFT/SENT lazily → EXPIRED |
| POST `/{id}/send` | QUOTATION_CREATE | DRAFT → SENT |
| POST `/{id}/accept` · `/{id}/reject` | QUOTATION_APPROVE | SENT → ACCEPTED/REJECTED |
| POST `/{id}/cancel` | QUOTATION_CREATE | open quotations only |
| POST `/{id}/convert?warehouseId=` (+Idempotency-Key) | QUOTATION_CREATE | ACCEPTED → **CONVERTED exactly once**; returns `{orderId}`; duplicate → 409 with the original order id |

## Sales orders & fulfillment & wholesale invoices

| Method & path | Permission | Notes |
|---|---|---|
| POST `/wholesale/orders?submit=` | SALES_ORDER_CREATE | MOQ validated; PRICE_OVERRIDE needed for non-master prices; ACTIVE customers only |
| POST `/{id}/submit` | SALES_ORDER_CREATE | DRAFT → PENDING_APPROVAL |
| POST `/{id}/confirm` (+Idempotency-Key) | SALES_ORDER_APPROVE | credit engine under customer-row lock; 422 lists failures; `overrideApproved+reason` needs CREDIT_OVERRIDE_APPROVE (403 otherwise) |
| POST `/{id}/reserve` (+Idem) | ORDER_FULFILL | per-line Phase 2 reservations (source WHOLESALE, ref SO:{itemId}); partial via `orderItemIds`; status PARTIALLY_RESERVED/RESERVED |
| POST `/{id}/cancel {reason}` | SALES_ORDER_CANCEL | releases ACTIVE reservations; blocked once fulfilled |
| POST `/{id}/fulfill` (+Idem) | ORDER_FULFILL | consumes reservations then ISSUE movements; ≤ qty−fulfilled; creates MC-FUL-###### |
| GET `/{id}/fulfillments` | WHOLESALE_ACCESS | dispatch history |
| POST `/{id}/invoice` (+Idem) | SALES_ORDER_APPROVE | invoices fulfilled−invoiced qty; due = date + credit period; duplicate → 422 nothing eligible |
| GET `/wholesale/orders/invoices?q&status&customerId` + `/{id}` | WHOLESALE_ACCESS | wholesale invoice register/detail |

## Receivables

| Method & path | Permission | Notes |
|---|---|---|
| POST `/receivables/collections` (+Idem) | PAYMENT_COLLECTION_CREATE | non-CASH requires reference; status PENDING |
| GET `/receivables/collections` · `/{id}` | WHOLESALE_ACCESS | register with allocations |
| POST `/collections/{id}/verify {approve}` | PAYMENT_VERIFY | PENDING → VERIFIED/FAILED |
| POST `/collections/{id}/allocate {lines:[{invoiceId, amount}]}` (+Idem) | PAYMENT_ALLOCATE | customer-row locked; Σ ≤ unallocated; per line ≤ invoice outstanding |
| POST `/collections/{id}/reverse {reason}` | PAYMENT_REVERSE | restores invoice balances atomically |
| GET `/receivables/customers/{id}/outstanding` | CREDIT_VIEW | dashboard + per-invoice aging |
| GET `/receivables/customers/{id}/statement` | CUSTOMER_STATEMENT_VIEW | invoices/receipts/credit notes, opening-balance note, closing balance |

## Returns & credit notes

| Method & path | Permission | Notes |
|---|---|---|
| GET `/wholesale/returns/eligibility?invoiceId=` | WHOLESALE_RETURN_CREATE | invoiced / returned / eligible / unit price |
| POST `/wholesale/returns?invoiceId=` → 201 | WHOLESALE_RETURN_CREATE | condition RESALABLE/DAMAGED/REJECTED; over-return → 422 |
| POST `/returns/{id}/approve {refundMethod, refundReference?}` | WHOLESALE_RETURN_APPROVE | DRAFT → APPROVED |
| POST `/returns/{id}/post` (+Idem) | CREDIT_NOTE_CREATE | RETURN_TO_STOCK per condition + one MC-CNT applied to the invoice (capped); duplicate → 409 |
| GET `/wholesale/returns` · `/{id}` · `/wholesale/credit-notes` | WHOLESALE_ACCESS | registers |

## Reports

| Method & path | Permission | Notes |
|---|---|---|
| GET `/reports/wholesale/sales?from&to` | WHOLESALE_REPORT_VIEW | invoiced gross/discount/tax/net + confirmed orders + verified/pending collections |
| GET `/reports/wholesale/customers` · `/products` | WHOLESALE_REPORT_VIEW | customer-wise, product/variant/category-wise invoiced sales |
| GET `/reports/wholesale/salespersons` | WHOLESALE_REPORT_VIEW | orders, value, quotation conversion, assigned customers |
| GET `/reports/wholesale/quotations` · `/fulfillment` · `/pricelist-sales` | WHOLESALE_REPORT_VIEW | conversion funnel; ordered/fulfilled/invoiced per order; price-source distribution |
| GET `/reports/receivables/aging` · `/credit-exposure` · `/collections` | WHOLESALE_REPORT_VIEW / CREDIT_VIEW | aging by due date; exposure = outstanding + committed; collection performance |
| GET `/reports/wholesale/credit/overdue` · `/exposure` | CREDIT_VIEW | overdue invoice list; exposure alias |

## Error codes

422 VALIDATION_FAILED (credit failure with numbers, MOQ, over-return, over-allocation, price mismatch rules, expired quotation, nothing eligible to invoice) · 403 FORBIDDEN (permission) · 409 CONFLICT (duplicate conversion/allocation-then-idempotent-replay, receipt state, register/numbering) · 404 NOT_FOUND.
