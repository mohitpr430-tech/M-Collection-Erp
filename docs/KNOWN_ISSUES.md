# KNOWN ISSUES REGISTER — Phase 1 (honest, at delivery)

Severity: 🔴 critical · 🟠 high · 🟡 medium · ⚪ low

| # | Sev | Area | Issue | Status / workaround | Target |
| --- | --- | --- | --- | --- | --- |
| K-01 | ✅ closed | Tests | `barcodeImageRendersAsPng` received a 500 under the test client. **Root-caused and fixed after delivery:** the test client sent `Accept: application/json` to the `image/png`-only endpoint → `HttpMediaTypeNotAcceptableException` fell through to the generic 500 handler; it then read the PNG as a UTF-8 string, breaking the length heuristic. Fixes: dedicated **406 `NOT_ACCEPTABLE` handler** added to `GlobalExceptionHandler` (correct semantics for any client with an incompatible Accept header); the IT client now fetches binary with a browser-like Accept header and asserts the 8-byte PNG signature + non-trivial size. | Fixed and verified — full suite rerun on a fresh DB: **20/20** (`mvn verify`, 2026-12-15) | Closed |
| K-02 | 🟡 | Infra | Docker unavailable in the delivery sandbox (no root): compose stack and images were **written and CI-wired but not executed here**; integration tests ran against portable PostgreSQL 17.12 with the Testcontainers path active for CI | Execute `docker compose up -d --build` on a Docker host before staging UAT | Staging bring-up |
| K-03 | 🟡 | Identity | Password-reset delivery is **log-based** in Phase 1 (token printed to the application log once). No SMTP/SMS provider is wired. | Do not expose forgot-password to real end users until an email provider is configured | Phase 2 |
| K-04 | 🟡 | Security ops | Rate limiting is in-memory per replica (login/forgot/public-lookup). Single-node behaviour is correct; horizontal scaling needs the Redis-backed implementation behind the existing `RateLimiter` interface. | Acceptable for 1 replica; swap before multi-replica production | Phase 2 |
| K-05 | 🟡 | Product setup | Variant matrix **API** exists (`POST /products/{id}/variants/matrix`) but the UI offers single-variant add + list only; the full grid editor from the mockup flow is a UI enhancement | API supports it; UI uplift cheap | Phase 1 UAT feedback |
| K-06 | ⚪ | Media | Brand logo upload endpoint not yet built (brand table stores `logo_storage_key`; product media flow exists) | Brand logos optional in Phase 1 | Phase 2 |
| K-07 | ⚪ | Local search | Global search covers products only (name/code/article) | Documented in SCREEN_REGISTRY | Phase 2 |
| K-08 | ⚪ | Toolchain | `.tools/` (JDK/Maven/Postgres binaries, ~1.5 GB) is intentionally untracked via `.gitignore` and lives inside the workspace for reproducibility | `scripts/setup_local_tools.sh` re-provisions | n/a |

**Closed during this phase** (caught by the E2E suite, fixed, regression-tested): Jackson 3 primitive-default deserialization; Boot 4 split Flyway starter; Bouncy Castle for Argon2id; inet→varchar IP columns; missing `created_at` on event/ledger tables; jsonb↔String mappings; JPQL nullable-param typing on PostgreSQL; `sku_sequences.version`; company-context assignment on bootstrap/user creation; transactional audit propagation in import/export; SKU size-code rule (`FREE SIZE`→`FREE`); audit `Map.of` null NPEs; `variant_cost_state` PK mapping; test-harness concurrent-SKU array-binding check (replaced with platform-independent SQL duplicate check, verified under 6-thread race); PNG-endpoint Accept negotiation (406 handler + binary test client, K-01).

No 🔴 critical or 🟠 high defects are open. This list deliberately does **not** claim zero bugs.

---

# Phase 2 additions (at delivery)

| # | Sev | Area | Issue | Status / workaround | Target |
| --- | --- | --- | --- | --- | --- |
| K-09 | 🟡 | Mobile | Google Lens QR workflow not verified on physical devices in the delivery sandbox (no camera). Server side fully integration-tested (token URLs, policy, revocation). | Execute the Lens device steps in `docs/UAT_CHECKLIST.md` §L on Android Chrome / iOS Safari | UAT sign-off |
| K-10 | 🟡 | Scanner | In-app camera scanner relies on the native `BarcodeDetector` API (Chrome/Android ok; iOS Safari support varies) | Manual barcode entry + search fallback always available; no third-party decoder added | Phase 3 (optional dependency decision) |
| K-11 | ⚪ | Ops | `barcode_lookup_access_logs` retention is manual SQL (90-day suggestion in DEPLOYMENT.md); reservation expiry sweep exists but is not scheduled | Ops cron or Phase 3 scheduler | Phase 3 |
| K-12 | 🟡 | Infra | Docker bring-up still pending (K-02 carried forward) — Phase 2 migrations V6/V7 verified via Flyway on portable PG 17.12 and in CI-shaped Testcontainers path | `docker compose up -d --build` on a Docker host before staging UAT | Staging |

**Closed during Phase 2** (caught by the new E2E suite, fixed, regression-tested): see `PHASE2_COMPLETION_REPORT.md` §2 — 11 items including the ledger sign-attribution model, idempotency-claim transaction placement, reservation schema mismatch, and search/ledger/alerts query defects.
