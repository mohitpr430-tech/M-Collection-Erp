# M COLLECTION ERP — Data Dictionary (Phase 1)

Conventions: UUID PKs (`gen_random_uuid()`), `created_at/updated_at timestamptz`, `version bigint` optimistic locking on editable aggregates, `NUMERIC(19,4)` money, status columns are varchar + CHECK. Schema owner: Flyway (`backend/src/main/resources/db/migration/V1–V5`). Migrations are append-only; V3–V5 are evolutionary fixes (IP inet→varchar, added `created_at` on event/ledger tables, `sku_sequences.version`).

## Identity

| Table | Purpose | Key columns & constraints |
| --- | --- | --- |
| `companies` | Company config (single entity seeded: M Collection, INR, Asia/Kolkata, FY April) | `code` unique; `currency char(3)`; `timezone`; `fy_start_month 1–12`; `doc_numbering jsonb` (Phase 2 numbering); `legal_entity` growth via company rows |
| `users` | Login identities | lower(email) unique; `password_hash`+`password_algo` (argon2id); `is_active`, `is_super_admin`, `must_change_password`; `failed_login_attempts`, `locked_until`; `mfa_*` reserved; `company_id` |
| `roles` | RBAC roles (8 seeded, `is_system`) | `code` unique |
| `permissions` | Atomic grants (49 seeded, e.g. `PRODUCT_CREATE`, `COST_VIEW`) | `code` unique, `module` |
| `user_roles` / `role_permissions` | Grant maps | composite PKs |
| `user_sessions` | Server-side sessions | `token_hash` SHA-256 unique; `expires_at`; `revoked_at`; ip/UA |
| `password_reset_tokens` | Single-use reset tokens (2 h) | `token_hash` unique; `used_at`; `requested_ip` |

## Master data

| Table | Purpose | Notes |
| --- | --- | --- |
| `categories` | Hierarchy | `parent_id` self-FK; `path` materialized `/id/id`; `type SHOES/CLOTHING/GENERAL`; (company, lower(code)) unique |
| `brands` | Brand master | (company, lower(name)) unique; `logo_storage_key`; `code` feeds SKU |
| `attribute_definitions` | Dynamic engine | `data_type` CHECK (TEXT…SIZE); `level PRODUCT/VARIANT`; `is_variant_dimension` |
| `attribute_options` | Allowed values for SELECT/COLOR/SIZE | (attribute, lower(value)) unique; deactivation instead of delete |
| `category_attributes` | Bindings (required, order) | composite PK; effective set inherited down tree |

## Product

| Table | Purpose | Notes |
| --- | --- | --- |
| `products` | Catalogue item | (company, lower(code)) unique; `type`; `origin CHINA/INDIA`; `status DRAFT/ACTIVE/ARCHIVED`; `main_image_id` |
| `product_variants` | **Sellable identity** | `sku` unique (partial, not null); dimensions unique via `(product, coalesce(size_system), coalesce(size_value), coalesce(color), coalesce(packaging))`; `selling_price NUMERIC(19,4)`; no location columns (Phase 2) |
| `product_attribute_values` / `variant_attribute_values` | Dynamic values | exactly one value column (DB CHECK); unique per (entity, attribute) |
| `sku_sequences` | Concurrency-safe counters | PK `pattern_key`; `SELECT … FOR UPDATE`; `version` optimistic |
| `barcode_registry` | Append-only barcode history | `code` unique; one active primary per variant (partial unique); `symbology CODE128/QR` |
| `product_media` | Image metadata | binaries behind `StorageService`; one `is_main` per product (partial unique); `sha256`; size/mime validated |

## Pricing & cost (Phase 3-ready)

| Table | Purpose | Notes |
| --- | --- | --- |
| `variant_price_history` | Price changes | old/new + reason + actor; current price on variant |
| `variant_cost_state` | Moving weighted-average state | PK `variant_id`; avg/last cost, received qty/value — zero until Phase 3 postings |
| `cost_transactions` | Immutable cost ledger | `tx_type PURCHASE_RECEIPT/SALE_CONSUMPTION/COST_ADJUSTMENT`; **no FIFO**; no writers in Phase 1 |

## Audit & platform

| Table | Purpose | Notes |
| --- | --- | --- |
| `audit_logs` | Immutable trail | trigger blocks UPDATE/DELETE (test-verified); action/entity/correlation/ip/jsonb details; indexes on time/entity/actor/correlation |
| `security_events` | Auth/authz events | login success/failed/locked, resets, deactivations |
| `system_settings` | Admin config (JSON) | `sku_generation` template; `barcode_generation` (incl. `publicLookupBaseUrl`); `media_limits`; `import_limits` |
| `idempotency_keys` | Duplicate-submission guard | (scope, key) unique; 24 h expiry |
| `import_jobs` / `import_job_rows` | CSV batches + row errors | statuses incl. `AWAITING_REVIEW`, `COMMITTED`; per-row validation report |

## ERD (mermaid)

```mermaid
erDiagram
    companies ||--o{ users : "company_id"
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : grants
    roles ||--o{ role_permissions : grants
    permissions ||--o{ role_permissions : in
    users ||--o{ user_sessions : "sessions (hash)"
    users ||--o{ password_reset_tokens : "resets"
    companies ||--o{ categories : owns
    categories ||--o{ categories : parent
    companies ||--o{ brands : owns
    companies ||--o{ attribute_definitions : owns
    attribute_definitions ||--o{ attribute_options : has
    categories ||--o{ category_attributes : binds
    attribute_definitions ||--o{ category_attributes : bound
    companies ||--o{ products : owns
    categories |o--o{ products : classifies
    brands |o--o{ products : brands
    products ||--o{ product_variants : "sellable units"
    products ||--o{ product_attribute_values : attributes
    product_variants ||--o{ variant_attribute_values : attributes
    product_variants ||--o| variant_cost_state : "WAC state"
    product_variants ||--o{ variant_price_history : price
    product_variants ||--o{ cost_transactions : "cost ledger (Phase 3)"
    product_variants ||--o{ barcode_registry : barcodes
    products ||--o{ product_media : images
    users ||--o{ audit_logs : "actor (append-only)"
```

---

# Phase 2 — Warehouse & Inventory (V6–V7)

Conventions unchanged: UUID PKs, `TIMESTAMPTZ`, numeric quantities `numeric(14,2)` (footwear sold in whole PAIRs — UI validates integers; fractional units reserved for future UOM definitions), optimistic `version` on editable aggregates.

## Warehouse

| Table | Purpose | Key columns & constraints |
| --- | --- | --- |
| `warehouses` | Physical warehouses (seeded WH01) | (company, upper(code)) unique; `status ACTIVE/INACTIVE` |
| `warehouse_locations` | Hierarchy WAREHOUSE→ZONE→RACK→SHELF→BIN | (warehouse, upper(code)) unique; `location_type` CHECK; `capacity_qty` only on SHELF/BIN (`ck_loc_capacity_by_type`); parent-type consistency `ck_loc_type_parent`; **location is never a property of variants/SKU** |
| `location_capacity_rules` | Pair-equivalents consumed per unit | (location, packaging) unique; FALLBACK: explicit BOX/WITHOUT_BOX → DEFAULT → 1.0; seeded BOX=1.5, WITHOUT_BOX=1.0 |
| `doc_sequences` | Document numbers | PK pattern_key; atomic `INSERT … ON CONFLICT DO UPDATE … RETURNING` |

## Inventory engine

| Table | Purpose | Key columns & constraints |
| --- | --- | --- |
| `stock_balances` | Balance projection per (variant, location, stock_status) | unique (variant, location, status); `on_hand_qty ≥ 0`, `reserved_qty ≥ 0` and ≤ on_hand (DB CHECK); SELLABLE rows only carry reservations; **written only by StockPostingService** |
| `stock_ledger` | Authoritative immutable movement history | `quantity_delta ≠ 0`; **trigger blocks UPDATE/DELETE** (same discipline as audit_logs); Σ(delta) per (variant, location, status) must equal the balance (reconcile endpoint) |
| `inventory_movements` | Posted movement documents | (company, movement_no) unique (`MC-MV-`/`MC-OS-` prefixes); `reversal_of` self-reference; import_job link for bulk opening stock |
| `inventory_adjustments` (+lines) | Approval workflow corrections | status DRAFT→SUBMITTED→APPROVED→POSTED/REJECTED; lines keep before/after/delta (CHECK delta = new − current); self-approval policy from settings |
| `stock_count_sessions` (+lines) | Physical counts | system-qty snapshot at creation; saving a count never touches inventory; posting an APPROVED session creates STOCK_COUNT_VARIANCE movements |
| `inventory_reservations` | Reservation foundation | active-unique (company, source, reference_order_id) — idempotency; `location_id` records where the hold sits; never reduces on-hand |
| `stock_thresholds` | Low-stock/reorder config | variant unique; min/reorder quantities; alerts only (POs = Phase 3) |
| `barcode_lookup_tokens` | Opaque revocable QR lookup tokens | token_hash (SHA-256) unique; token_raw stored for label re-rendering; ACTIVE/REVOKED |
| `barcode_lookup_access_logs` | Public-lookup abuse trail | token hash + outcome (FOUND/NOT_FOUND/REVOKED/RATE_LIMITED) + IP/UA; ops retention (recommended 90 days) |

## Phase 2 ERD additions (mermaid)

```mermaid
erDiagram
    warehouses ||--o{ warehouse_locations : "tree root"
    warehouse_locations ||--o{ warehouse_locations : parent
    warehouse_locations ||--o{ location_capacity_rules : "consumption"
    warehouses ||--o{ stock_balances : "per-warehouse"
    warehouse_locations ||--o{ stock_balances : "per-location"
    product_variants ||--o{ stock_balances : "per-variant+status"
    product_variants ||--o{ stock_ledger : "every movement"
    inventory_movements ||--o{ stock_ledger : "documents"
    inventory_movements ||--o{ inventory_adjustments : "posted by"
    stock_count_sessions ||--o{ stock_count_lines : lines
    product_variants ||--o{ inventory_reservations : "availability holds"
    product_variants ||--o{ stock_thresholds : thresholds
    barcode_registry ||--o{ barcode_lookup_tokens : "QR tokens"
```
