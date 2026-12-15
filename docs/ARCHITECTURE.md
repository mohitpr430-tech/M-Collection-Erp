# M COLLECTION ERP — Architecture (Phase 1)

## 1. Style

**Modular monolith**, domain-driven packages inside a single Spring Boot deployable. Each module owns its entities, services, DTOs and controllers; cross-module access happens through services only. No microservices — the operational scale (single company, one warehouse) does not justify them, and module boundaries keep a later extraction possible.

```
com.mcollection.erp
├── config/          Security, OpenAPI, properties, first-run bootstrap
├── shared/          api (error model, correlation filter), domain, storage, ratelimit
├── audit/           AuditLog/SecurityEvent + services + read APIs
├── identity/        auth, user, role, session, security (Permissions, filters)
├── company/         Company configuration
├── catalog/         category (tree), brand, attribute (dynamic engine)
└── product/         product, variant(+matrix), sku, barcode, media,
                     pricing (price history / cost state), importexport, settings
```

Rules enforced in review: controllers hold no business logic; JPA entities never leave services (DTO records at the boundary); every mutating service action is audited inside its transaction; every protected endpoint declares its permission via `@PreAuthorize`.

## 2. Request pipeline

`CorrelationIdFilter` (X-Correlation-Id in/out, MDC for logs) → `TokenAuthenticationFilter` (opaque Bearer token → SHA-256 → `user_sessions` → principal with roles + permissions) → method security → service `@Transactional` → JSON errors via `GlobalExceptionHandler` (no stack traces to clients; correlation ID returned).

## 3. Authentication & authorization

- **Argon2id** password hashing (Spring Security v5.8 params: 16 MiB / 2 iterations), never plaintext.
- Server-side sessions in `user_sessions` (only token hashes stored); logout revokes; deactivation revokes all sessions immediately.
- Failed-login lockout (5 attempts → 15 min), fixed-window rate limiting on login / forgot-password / public lookup (in-memory, single-node; interface ready for Redis).
- **RBAC is data**: permissions seeded in `permissions`, mapped to roles in `role_permissions`, enforced only server-side via `@PreAuthorize("hasAuthority('…')")`. Frontend hiding is cosmetic.
- Cost data (`/variants/{id}/cost`, cost fields) requires `COST_VIEW`; selling price requires `PRODUCT_VIEW`; public QR lookup exposes **identification only**.
- Password reset: single-use hashed tokens (2 h), identical responses regardless of account existence (no enumeration). MFA: `users.mfa_*` columns reserved; engine deferred (documented ADR-009).

## 4. Data architecture

PostgreSQL 17, UUID PKs (`gen_random_uuid()`), `NUMERIC(19,4)` money, `TIMESTAMPTZ`, optimistic locking (`version`) on editable aggregates, partial unique indexes where semantics require them. Flyway owns the schema (`ddl-auto: none`); migrations are append-only (V1–V5 show the discipline — later fixes were new migrations, never edits).

Entity highlights:
- `products` (catalogue item) **≠** `product_variants` (sellable identity: SKU, barcode, size, price, cost state). Warehouse/rack location is Phase 2 and is deliberately absent.
- Dynamic attributes: `attribute_definitions` + `attribute_options` + `category_attributes` (bindings inherited down the tree) → `product_attribute_values` / `variant_attribute_values`. Adding a category or product type never changes the schema.
- `sku_sequences`: per-pattern counter locked `FOR UPDATE` inside the generation transaction — concurrency-safe, DB-owned; uniqueness enforced by partial unique index.
- `barcode_registry`: append-only history, exactly one active primary per variant (partial unique index); QR payload = configurable HTTPS lookup URL + code.
- Pricing/cost foundation for Phase 3: `variant_price_history`, `variant_cost_state` (moving weighted average), `cost_transactions` (immutable ledger — no writers yet).
- `audit_logs` is append-only (DB trigger blocks UPDATE/DELETE — verified by tests); `security_events` records auth/authz events; passwords/secrets are never logged.

## 5. Architecture decision records (condensed)

| ADR | Decision | Rationale |
| --- | --- | --- |
| 001 | Java 25 LTS + Spring Boot 4.1.3 (latest patch of the 4.1 line) | Prompt prefers Java 25; .0/4.2 lines avoided for maturity. Verified by full compile + tests on Temurin 25.0.5. |
| 002 | Modular monolith, single deployable | Scale + extensibility; module boundaries as seams. |
| 003 | DB-backed opaque sessions over JWT | Instant revocation (deactivation/logout), no client token secrets; Phase 2 POS can reuse the same check. |
| 004 | Argon2id via Spring Security + explicit Bouncy Castle | OWASP-aligned; Boot 4 requires the BC dependency. |
| 005 | SKU = configurable template + DB sequence fallback | Owner-controlled format (settings), stable (never contains location), uniqueness at DB level. |
| 006 | Barcode registry append-only with active-primary | Regeneration keeps history; duplicate prevention at DB. |
| 007 | QR = HTTPS lookup URL, public endpoint returns identification only | Google Lens compatibility; no cost/customer/stock exposure. |
| 008 | Dynamic attributes as data | New product types/categories without DDL. |
| 009 | MFA columns reserved, engine deferred | Architecture-ready; enrolment flows need email/SMS delivery decisions (Phase 2). |
| 010 | Tests target Testcontainers; portable PG fallback via `MC_IT_PG_URL` | CI parity; enables verification in Docker-less sandboxes. |
| 011 | Jackson 3 (`tools.jackson`) everywhere | Boot 4 default; request records use nullable primitives + compact constructors (Jackson 3 no longer defaults missing primitives). |
| 012 | Company scoping: `company_id` on business masters, users assigned to the seeded company | Multi-entity growth without redesign; single entity seeded. |
| 013 | Media = storage abstraction + local filesystem now | S3-compatible backend drops in behind `StorageService`. |
| 014 | Required-attribute enforcement level-aware | Product creation enforces PRODUCT-level required attributes; size/colour belong to variants. |

## 6. Testing strategy

- **Unit** (surefire): SKU code transforms, password policy, rate limiter, permission helpers (frontend).
- **Integration** (failsafe, `*IntegrationTest`): boots the full context against PostgreSQL 17 — bootstrap, login/lockout, RBAC denials, catalog CRUD + duplicate rejection, variant dimension uniqueness, activation gating, **concurrent SKU generation (6 threads → 6 distinct SKUs)**, barcode registry + public-lookup safety, CSV import preview/commit/export, price history, audit immutability (DB trigger), deactivation revocation, OpenAPI exposure.
- **Live smoke**: `scripts/smoke_test.sh` against a running server (used in this environment; kept for UAT).
- Frontend: Vitest + Testing Library (formatting, permission helpers, design-system primitives); build enforces `tsc` strict.

## 7. Extension seams (for later phases)

- `StorageService` → S3; `RateLimiter` → Redis; settings rows drive SKU/barcode/media/import behaviour.
- `cost_transactions` + `variant_cost_state` ready for Phase 3 WAC postings (no FIFO anywhere).
- `companies.doc_numbering` + `system_settings` ready for document numbering (Phase 2).
- `user_sessions`/device metadata already captured for POS multi-terminal use.
