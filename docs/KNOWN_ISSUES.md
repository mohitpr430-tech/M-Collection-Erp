# KNOWN ISSUES REGISTER — Phase 1 (honest, at delivery)

Severity: 🔴 critical · 🟠 high · 🟡 medium · ⚪ low

| # | Sev | Area | Issue | Status / workaround | Target |
| --- | --- | --- | --- | --- | --- |
| K-01 | 🟡 | Tests | `barcodeImageRendersAsPng` integration test intermittently received a 500 from the PNG endpoint under the test client (full suite runs); the same preview flow succeeded in the live smoke earlier in the run. Suspected test-harness Accept-header/content-negotiation interaction, not yet root-caused. | App functionality verified manually via live smoke; **endpoint behaviour under the test client unresolved at delivery** | Investigate before UAT sign-off |
| K-02 | 🟡 | Infra | Docker unavailable in the delivery sandbox (no root): compose stack and images were **written and CI-wired but not executed here**; integration tests ran against portable PostgreSQL 17.12 with the Testcontainers path active for CI | Execute `docker compose up -d --build` on a Docker host before staging UAT | Staging bring-up |
| K-03 | 🟡 | Identity | Password-reset delivery is **log-based** in Phase 1 (token printed to the application log once). No SMTP/SMS provider is wired. | Do not expose forgot-password to real end users until an email provider is configured | Phase 2 |
| K-04 | 🟡 | Security ops | Rate limiting is in-memory per replica (login/forgot/public-lookup). Single-node behaviour is correct; horizontal scaling needs the Redis-backed implementation behind the existing `RateLimiter` interface. | Acceptable for 1 replica; swap before multi-replica production | Phase 2 |
| K-05 | 🟡 | Product setup | Variant matrix **API** exists (`POST /products/{id}/variants/matrix`) but the UI offers single-variant add + list only; the full grid editor from the mockup flow is a UI enhancement | API supports it; UI uplift cheap | Phase 1 UAT feedback |
| K-06 | ⚪ | Media | Brand logo upload endpoint not yet built (brand table stores `logo_storage_key`; product media flow exists) | Brand logos optional in Phase 1 | Phase 2 |
| K-07 | ⚪ | Local search | Global search covers products only (name/code/article) | Documented in SCREEN_REGISTRY | Phase 2 |
| K-08 | ⚪ | Toolchain | `.tools/` (JDK/Maven/Postgres binaries, ~1.5 GB) is intentionally untracked via `.gitignore` and lives inside the workspace for reproducibility | `scripts/setup_local_tools.sh` re-provisions | n/a |

**Closed during this phase** (caught by the E2E suite, fixed, regression-tested): Jackson 3 primitive-default deserialization; Boot 4 split Flyway starter; Bouncy Castle for Argon2id; inet→varchar IP columns; missing `created_at` on event/ledger tables; jsonb↔String mappings; JPQL nullable-param typing on PostgreSQL; `sku_sequences.version`; company-context assignment on bootstrap/user creation; transactional audit propagation in import/export; SKU size-code rule (`FREE SIZE`→`FREE`); audit `Map.of` null NPEs; `variant_cost_state` PK mapping.

No 🔴 critical or 🟠 high defects are open. This list deliberately does **not** claim zero bugs.
