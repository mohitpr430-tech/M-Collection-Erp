# PHASE-4 AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Baseline: `main` @ `8f10753` (Phases 1–3 delivered, all suites green)

## 1. Verified reusable modules (inspected, not assumed)

| Module | Contract used by Phase 4 | Status |
|---|---|---|
| `product/barcode` — `barcode_registry` (unique `code`, `variant_id`, `is_active`, append-only history) | POS barcode identify = `findByCode` + active check. **No duplicate barcode records are created by POS.** | ✅ reused |
| `product/variant` — `product_variants.selling_price`, `sku`, `size_value`, `color_name`, `status` | POS pricing source; master prices never modified by POS | ✅ reused |
| `inventory/StockPostingService` — the ONLY writer of balances + immutable ledger; movement types `ISSUE`, `RETURN_TO_STOCK`, `REVERSAL` already exist in the V6 CHECK; `postRemove` enforces non-negative stock + reserved protection | Sale deduction, return restock, cancellation reversal | ✅ reused |
| `inventory/DocNumberService` + `companies.doc_numbering` (atomic `doc_sequences`) | Invoice `MC-INV-######`, return `MC-RET-######` numbers. **No separate `invoice_sequences` table** — the existing atomic sequence infra is reused (documented decision). | ✅ reused |
| `inventory/IdempotencyService` (MANDATORY propagation) | Checkout idempotency, payment verification, return posting, shift close | ✅ reused |
| `audit/AuditService` (MANDATORY) | Every Phase 4 action in §19 | ✅ reused |
| `identity` RBAC — `Permissions` constants + `permissions`/`roles`/`role_permissions` tables, `@PreAuthorize` + `SecurityUtils` | 18 POS permissions + CASHIER / STORE_MANAGER roles seeded | ✅ extended |
| `company` — `companies.state` | Seller state for CGST/SGST vs IGST decision | ✅ reused |
| `system_settings` | generic runtime config (NOT used for typed POS settings — see decision below) | referenced |
| `shared/api` — `PageResponse`, `ApiExceptions` (422/409/404), `GlobalExceptionHandler` | unchanged conventions | ✅ reused |
| Frontend — `api/client.ts`, `components/ui`, `RequireAuth/RequirePermission`, TanStack Query, `lib/format` | POS screens follow the identical patterns | ✅ reused |

## 2. Gaps identified and how Phase 4 closes them

| ID | Gap | Disposition |
|---|---|---|
| P4-01 | No sales domain at all (sales/payments/returns/shifts) | This phase |
| P4-02 | No customer master (Phase 1 delivered none) | POS captures walk-in customer fields on the sale (name, mobile, GSTIN, state) — **no CRM duplication**; a customer master remains a future phase (recorded, not silently skipped) |
| P4-03 | No per-product tax category/HSN | Tax engine is settings-driven (global default rate + optional per-line rate from cart, validated ≤ 28%); HSN column exists on `sale_items` for future population. **No hardcoded per-product GST rates** |
| P4-04 | Product images exist via `product_media`; POS search returns `mainImageId` | reused for the POS result grid |
| P4-05 | No `ISSUE`-linked sales reporting | Phase 4 reports aggregate real sales/sale_items/sale_payments/sales_returns |
| P4-06 | Phase 3 set failsafe `runOrder=alphabetical` | `Phase4PosEndToEndIntegrationTest` runs after Phase 1–3 suites — global SKU-count assertion in Phase 1 stays deterministic |

## 3. Architecture decisions (documented, no silent changes)

1. **No Redis/RabbitMQ introduction.** Nothing in Phase 4 requires a cache or broker at this scale; permission reload-per-request and PostgreSQL transactions suffice (same decision as Phase 3, K-32). The architecture stays integration-ready.
2. **POS settings** are a dedicated typed table (`pos_settings`, one row per company) instead of a JSONB blob in `system_settings`: typed numeric limits (discount caps, variance threshold) need validation and are security-relevant.
3. **Cart is server-side** (`pos_carts` with status ACTIVE/HELD/CONVERTED/CANCELLED + items JSONB). Held bills = HELD carts; resume flips status. Stock is never touched by cart operations.
4. **Sale finalization policy** (documented in PAYMENT-FLOW.md): checkout generates the invoice and deducts stock **once**; cash counts as collected immediately, UPI/card are recorded as PENDING and must be verified by authorized staff; sale `payment_status` = PAID only when collected ≥ grand total; unpaid balances show as PARTIALLY_PAID with `balance_due`. No silent credit sales — checkout enforces Σ(applied payments) == grand total.
5. **Exchange** = controlled return + a new sale the cashier completes in the normal POS flow, linked via `sales_returns.related_new_sale_id`; difference = refund vs new total (computed, displayed).
6. **Return restock location** = the location the goods were originally picked from, recorded in `sales.stock_allocations` JSONB at checkout; damaged/rejected go to DAMAGED/QUARANTINED status at the same location.
7. **Money**: BigDecimal + `numeric(19,4)` everywhere; tax math scale 2 HALF_UP per component (CGST/SGST/IGST). Pure math extracted to `TaxMath` (unit-tested without Spring).
8. **Offline billing**: NOT implemented (brief requires an explicitly designed sync mechanism — recorded as future work; server remains the single source of truth).

## 4. Execution order compliance

Steps 1–20 of the brief are tracked in the todo list; tests (step 17–18) gate the completion report — no feature is marked complete without the corresponding green test.
