# M COLLECTION ERP — Phase 2 Technical Assessment & Plan
# Warehouse Management (WMS) + Inventory Management (IMS) + Barcode Extension

Date: 2026-12-15 · Input: Phase 2 prompt + approved Phase 1 codebase (`main` @ `bca0cb6`)

## 1. Phase 1 integration assessment (what we build on)

- **Verified baseline**: Spring Boot 4.1.3 / Java 25 modular monolith, 115 Java files across `identity / company / catalog / product / audit / shared / config`; React 19 + TS strict frontend (32 sources); Flyway V1–V5; IT suite 20/20 on fresh PostgreSQL 17.12; unit 17/17; Vitest 15/15.
- **Reusable infrastructure (no recreation)**: `BaseEntity` (UUID PK + createdAt), `ApiExceptions` hierarchy + `GlobalExceptionHandler` (incl. 406 handler), `AuditService.record(...)` inside transactions, `RateLimiter` interface (in-memory), `SystemSettingsService` (JSON settings), `PageResponse`, `SecurityUtils.hasPermission`, `CorrelationIdFilter`, `TestHttp` IT harness with Testcontainers-or-external-PG base, `idempotency_keys` table, `import_jobs`/`import_job_rows` CSV machinery, `barcode_registry` (append-only, active-primary), public path `/api/v1/public/**` already permitAll, `companies.doc_numbering` jsonb reserved in Phase 1 for exactly this phase.
- **Phase 1 known issues carried forward honestly** (K-02 Docker bring-up, K-03 SMTP resets, K-04 in-memory rate limiter, K-05 variant grid UI, K-06 brand logo upload, K-07 minimal global search) — tracked in KNOWN_ISSUES.md, not claimed fixed here.
- **Gaps Phase 2 fills**: no location columns anywhere on variants/SKUs (by design); `variant_cost_state` waits for Phase 3; public lookup currently identification-only with "availability arrives with Phase 2" placeholder.

## 2. Database impact analysis (additive only — no Phase 1 table is altered structurally)

New tables (V6): `warehouses`, `warehouse_locations` (self-referencing tree: WAREHOUSE→ZONE→RACK→SHELF→BIN), `location_capacity_rules` (per-location packaging consumption), `doc_sequences` (document numbering), `inventory_movements` (posted movement documents), `stock_ledger` (immutable, trigger-protected), `stock_balances` (projection keyed by variant × location × stock_status), `inventory_adjustments` + `inventory_adjustment_lines`, `stock_count_sessions` + `stock_count_lines`, `inventory_reservations`, `stock_thresholds`, `barcode_lookup_tokens` (opaque, hashed, revocable), `barcode_lookup_access_logs`.
Seed (V7): 19 new permissions + role grants, warehouse **WH01 — M Collection Main Warehouse** with a starter zone/rack (R01, 4 shelves R01-S01…S04), packaging capacity rules, `barcode_public_lookup` + `doc_numbering` settings.

Key data-model decisions (ADRs 015–022 in ARCHITECTURE.md):

| ADR | Decision |
| --- | --- |
| 015 | Location is a **tree on `warehouse_locations`**, never a column on variants/SKU. Codes unique per warehouse; shelf capacity + per-packaging consumption rules are data. |
| 016 | Stock balances keyed `(variant, location, stock_status)` with statuses SELLABLE / DAMAGED / QUARANTINED / BLOCKED; `reserved_qty` lives on the SELLABLE row; **available = on_hand − reserved** for SELLABLE, and non-SELLABLE rows are never sellable. Whole PAIRs (numeric(14,2) to allow future UOM definitions, UI validates integers for footwear). |
| 017 | **Ledger is authoritative, balances are projections**: every quantity change posts ≥1 `stock_ledger` row and updates balances in the same transaction under `SELECT … FOR UPDATE` row locks. Ledger rows are trigger-immutable; corrections are compensating REVERSAL movements. |
| 018 | Every manual workflow writes a document row (`inventory_movements` / `inventory_adjustments` / `stock_count_sessions`) before posting; documents get `MC-<TYPE>-<seq>` numbers from `doc_sequences` (configurable prefixes via `companies.doc_numbering`). |
| 019 | Capacity = Σ(qty × units_per_item(packaging)) vs shelf `capacity_qty` (pair-equivalents). Default consumption: WITHOUT_BOX = 1.0, BOX = 1.5 (owner-configurable per shelf). Overfill → 422; override only with `LOCATION_CAPACITY_OVERRIDE` + mandatory reason, audited. |
| 020 | QR lookup URLs use **opaque revocable tokens** (`barcode_lookup_tokens`, SHA-256-hashed) — `…/l/{token}`; the barcode code itself is never exposed publicly. Legacy code-based lookup stays authenticated. |
| 021 | Public lookup field visibility is a **settings policy** (`barcode_public_lookup`): availability on by default, **location off by default** (explicit owner opt-in; trade-off documented). Never: cost, margin, customer, supplier, financial data. |
| 022 | Reservations never reduce on-hand; they raise `reserved_qty` (reducing availability) with idempotent (source, reference_order_id) uniqueness. |

## 3. Migration plan

- **V6__phase2_warehouse_inventory.sql** — all new tables, indexes, CHECK constraints, unique constraints, `stock_ledger` immutability trigger, comments. Append-only; no edits to V1–V5.
- **V7__phase2_seed.sql** — permissions, role grants (CROSS JOIN for SUPER_ADMIN/ADMINISTRATOR then explicit lists), WH01 + locations + capacity rules, `doc_numbering` prefixes (MV/OS/ADJ/CNT), `barcode_public_lookup` settings row.

## 4. API plan (reconciled with Phase 1 routes; all under `/api/v1`)

| Area | Endpoints (new) |
| --- | --- |
| Warehouses | GET/POST `/warehouses`, GET/PUT `/warehouses/{id}` |
| Locations | GET `/warehouses/{id}/locations` (tree), POST `/locations`, PUT `/locations/{id}`, GET `/locations/{id}/capacity`, GET `/locations/{id}/stock` |
| Racks/shelves | GET `/warehouses/{id}/racks`, POST `/racks` (creates rack + N default shelves, default 4, configurable), GET/PUT `/racks/{id}`, GET `/racks/{id}/shelves`, POST `/racks/{id}/shelves`, PUT `/shelves/{id}` (+capacity fields, override w/ reason) |
| Inventory | GET `/inventory` (server-side filter/sort/pagination), GET `/inventory/variants/{variantId}` (+`/locations`), GET `/inventory/ledger`, GET `/inventory/summary`, GET `/inventory/alerts`, PUT `/inventory/variants/{variantId}/thresholds` |
| Opening stock | POST `/inventory/opening-stock`, POST `/inventory/opening-stock/import` (CSV → preview/commit via import_jobs), GET `/inventory/opening-stock/{id}` |
| Movements | POST/GET `/inventory/movements`, GET `/inventory/movements/{id}`, POST `/inventory/movements/{id}/reverse` |
| Adjustments | POST `/inventory/adjustments`, POST `/inventory/adjustments/{id}/submit|approve|reject|post` |
| Stock counts | POST/GET `/stock-counts`, GET/PUT `/stock-counts/{id}` (+entries), POST `/stock-counts/{id}/submit|approve|post` |
| Reservations | POST/GET `/inventory/reservations`, POST `/inventory/reservations/{id}/release` |
| Barcode ext. | GET `/barcode/lookup/{code}/locations`, POST `/barcode/{entryId}/regenerate-lookup-token`, GET/PUT settings `/barcode/lookup-settings` (BAR-006), public: GET `/public/lookup/token/{token}` |
| Extensions | Phase 1 `GET /barcode/lookup/{code}` now returns real availability + locations |

Idempotency: `Idempotency-Key` honored on opening stock, movements, reservations (existing `idempotency_keys` infra).

## 5. Screen plan (extends SCREEN_REGISTRY.md; Phase 1 IDs unchanged)

WARE-001..008 under **Warehouse** nav; INV-001..014 under **Inventory**; BAR-001..007 under **Barcode**; MOB-001..004 implemented as the mobile-first faces of the inventory/search/count screens (scanner hub BAR-003 doubles as MOB entry). Public QR page = `/l/:token` route **outside** the auth guard (BAR-005). Scanner uses the native `BarcodeDetector` API where available (Chrome/Android), with manual entry + search fallback everywhere (no unapproved dependencies; honest device-coverage note in the report).

## 6. Testing plan

- **Unit**: capacity consumption math, available-quantity rules, doc-number formatting, QR token hashing, threshold/alert classification.
- **Integration (Phase2EndToEndIntegrationTest, fresh PG)**: warehouse/rack CRUD + 4 default shelves + configurable count + duplicate rejection; capacity config/override-with-reason audit; opening stock → balances+ledger; ledger immutability (DB trigger UPDATE/DELETE rejection); transfer (full, partial, insufficient stock 422, capacity overfill 422, concurrent two-thread no-oversell); adjustment submit/approve/post + self-approval policy + reject; stock count variance post; reservations idempotent reserve/release; barcode→variant→locations resolution; QR token lookup, revoked token, guessing resistance (random token 404); public lookup field policy (no cost ever; location hidden unless enabled); rate limit on public token lookup; RBAC 403 matrix for new permissions.
- **Frontend**: Vitest for new permission-gated components + format helpers.
- **Concurrency**: dedicated tests for parallel transfers on the same source and parallel fills of the same shelf.

## 7. Risks & dependencies

| Risk | Mitigation |
| --- | --- |
| Concurrent stock ops race | Row-level `FOR UPDATE` on balance rows inside one transaction; IT concurrency tests prove no oversell/overfill. |
| Ledger/balance drift | Single-transaction posting; `GET /inventory/reconcile` reports Σledger vs balances per variant/location. |
| Public location exposure | Off by default; explicit setting + audit + documented trade-off; rate-limited; opaque tokens revocable. |
| Camera API support varies | Native BarcodeDetector guarded by feature detection; manual entry always available; claim honestly untested without physical devices. |
| Docker bring-up still open (K-02) | IT suite runs on portable PG 17.12 via `MC_IT_PG_URL`; compose stack unchanged and still awaiting a Docker host. |
