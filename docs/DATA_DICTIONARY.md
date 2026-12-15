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
