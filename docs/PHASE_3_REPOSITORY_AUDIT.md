# PHASE 3 — REPOSITORY AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Auditor: Phase 3 implementation pass · Scope: full repository as of commit `44b95d8`

## 1. What exists (verified by direct inspection)

### Backend — Java 25 / Spring Boot 4.1.3 modular monolith (`com.mcollection.erp.*`)

| Module | Files | Delivered capability |
|---|---|---|
| `identity` (auth/role/security/session/user) | 25 | Argon2id passwords, opaque session tokens (SHA-256-hashed, TTL 12 h), RBAC with per-request permission reload (no cache), bootstrap admin |
| `company` | 5 | Company profile, `doc_numbering` JSONB on `companies` |
| `catalog` (attribute/brand/category) | 19 | Categories, brands, dynamic attribute definitions bound to categories |
| `product` (variant/sku/barcode/media/pricing/importexport/settings) | 48 | Products (`type`: SHOES/CLOTHING/GENERAL; `origin`: CHINA/INDIA), variant matrix, concurrency-safe SKU engine, barcode registry + QR tokens, media storage, CSV import/export |
| `warehouse` | 11 | Warehouse → zone → rack → shelf hierarchy, capacity engine (`CapacityCalculator`, pair-equivalents per packaging) |
| `inventory` | 33 | **The single stock engine**: `StockPostingService` (only writer of `stock_balances`/`stock_ledger`), movements doc table, opening stock, transfers, adjustments+approvals, counts, reservations, `DocNumberService` (atomic upsert sequences), `IdempotencyService` |
| `audit` | 7 | `AuditService.record(action, entityType, entityId, details)` — `Propagation.MANDATORY`; immutable `audit_logs`; separate `SecurityEventService` for auth lifecycle |
| `shared` (api/domain/ratelimit/storage) | 9 | `ApiExceptions` family + `GlobalExceptionHandler` (422 validation w/ `fieldIssues`), `PageResponse`, `BaseEntity`/`VersionedEntity`, in-memory `RateLimiter`, `StorageService` seam |

**Total: 162 main-source Java files. Migrations V1–V7 applied.**

### Frontend — React 19 + TypeScript 5.9 strict + Vite 7
- 35 routes registered in `App.tsx` behind `RequireAuth`/`RequirePermission` wrappers; 15 Phase 1/2 business screens.
- `api/client.ts`: fetch wrapper with bearer token from `sessionStorage`, `ApiError{status,code,fieldIssues}`, `get/post/put/del/download`, `Idempotency-Key` support via `post(..., extraHeaders)`.
- Design system: CSS-variable tokens (`--navy #17365d`, `--blue #2563eb`, workspace `#f8fafc`), `components/ui/index.tsx` (Button, Field, Input/Select/Textarea, Badge/StatusBadge, Modal, Drawer, TableWrap, Pagination, EmptyState, ErrorState, Spinner, PageHeader, DebouncedInput, imperative `toast()`).
- Data layer: TanStack Query v5 (`useQuery` keyed by filters, `useMutation` + `invalidateQueries`); forms are plain `useState` (react-hook-form is declared but unused); Vitest + Testing Library.

### Tests
- Unit: `SkuCodeTest`, `CapacityCalculatorTest`, `PasswordPolicyTest`, `RateLimiterTest`.
- IT: `Phase1EndToEndIntegrationTest` (20 tests), `Phase2EndToEndIntegrationTest` (39 tests) — real HTTP against a random port, PostgreSQL via Testcontainers **or** portable PG (`MC_IT_PG_URL`), ordered method flow, concurrent-worker scenarios, RBAC negative tests.

## 2. Integration points Phase 3 MUST use (contract)

1. **Stock changes** — exclusively through `StockPostingService.postAdd / postRemove / postTransfer / postStatusChange`. It locks balance rows in deterministic order, validates non-negative stock + reserved-stock protection + shelf capacity (pair-equivalents), writes movement doc + immutable ledger + audit. GRN posting = `postAdd(..., movementType "STOCK_RECEIPT", referenceNo = grnNumber)`; purchase returns = `postRemove(..., movementType "PURCHASE_RETURN")`.
2. **Movement type CHECK constraint** (V6) permits `STOCK_RECEIPT` today; `PURCHASE_RETURN` must be added by a new migration (constraint replace — additive, no history touched).
3. **Document numbers** — `DocNumberService.next(docType)` inside the caller's transaction; `doc_numbering` JSONB on `companies` must gain keys (V9 seed).
4. **Permissions** — constant in `identity/Permissions.java` + row in `permissions` table + role grants in the seed migration; enforcement via `@PreAuthorize` on controllers **and** `SecurityUtils.requirePermission` for in-service overrides.
5. **Audit** — `AuditService.record` (MANDATORY propagation → call inside transaction).
6. **Idempotency** — `IdempotencyService.claim(scope, key)` + `Idempotency-Key` header for all posting endpoints.
7. **Media/documents** — `StorageService.store/open/delete` + metadata entity pattern (`product_media` is the template for supplier documents).
8. **Quantities** — `numeric(14,2)`, positive, ≤2 dp. Money `numeric(19,4)`; Phase 3 unit costs use `numeric(19,6)` for rounding headroom.

## 3. Reusable facts discovered

- `products.type` ∈ {SHOES, CLOTHING, GENERAL} → **unit derivation: SHOES→PAIRS, CLOTHING→PIECES, GENERAL→PIECES (fallback)**; incompatible-unit PO lines are rejected server-side.
- `products.origin` ∈ {CHINA, INDIA} → origin-wise stock/cost tracking joins products directly.
- Variants carry `packaging` (DEFAULT/BOX/WITHOUT_BOX) consumed by the capacity engine.
- `sku_sequences` + `doc_sequences` both exist; Phase 3 uses `doc_sequences` exclusively.
- Roles seeded: SUPER_ADMIN, ADMINISTRATOR, PRODUCT_MANAGER, INVENTORY_MANAGER, SALES_USER, WAREHOUSE_USER, FINANCE_USER, READ_ONLY_USER.

## 4. Incomplete features / defects identified (pre-Phase-3)

| ID | Finding | Severity | Phase 3 disposition |
|---|---|---|---|
| K-31 | `purchase order` concerns are referenced by `stock_thresholds` comment ("Actual purchase orders are Phase 3") — thresholds classify alerts only | info | Phase 3 delivers the real PO engine; no change needed |
| K-32 | README/pin says Spring Boot 4.1.3 while the Phase 0 brief later mentions 4.2 | info | **No upgrade mid-phase** — upgrading the framework inside Phase 3 would risk breaking Phase 1/2 behaviour; recorded as a Phase 4 candidate with dedicated regression |
| K-33 | No procurement domain exists at all (suppliers/PO/GRN/costing) — `products.origin` exists but nothing consumes it financially | expected | This phase |
| K-34 | Costing gap: stock has quantities but no valuation — `variant_cost_balances` absent | expected | This phase (WAC engine) |
| K-35 | `inventory_movements` has no purchase-specific movement types | minor | V8 constraint replacement adds `PURCHASE_RETURN` (uses existing `STOCK_RECEIPT` for GRN) |
| K-36 | No `SUBMITTED`/`PENDING_APPROVAL` distinction anywhere; adjustment flow uses DRAFT→SUBMITTED→APPROVED | info | Phase 3 PO state machine maps `submit→PENDING_APPROVAL`; `SUBMITTED` retained as a valid enum value for API compatibility with the approved status list (documented in PURCHASE_ORDER_WORKFLOW.md) |
| K-37 | Frontend react-hook-form/zod declared but unused (dead dependency weight) | low | Not in Phase 3 scope; forms follow the existing useState pattern for consistency |

## 5. Non-goals respected in the audit

No previously applied migration (V1–V7) is modified. No Phase 1/2 service signature changes. No new framework (Redis/RabbitMQ stay out — Phase 0 lists them for later scaling phases; nothing in Phase 3 needs a broker/cache: permission reload-per-request and DB transactions suffice and match the existing architecture).
