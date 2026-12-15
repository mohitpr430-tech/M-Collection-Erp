# M COLLECTION ERP — Phase 1 Technical Assessment (Stage 1 Output)

Date: 2026-12-15
Author: Principal Engineering (automated agent run)
Scope: repository inspection, environment assessment, implementation plan.

## 1. Repository inspection

| Item | Finding |
| --- | --- |
| Git history | Single commit `f7c6e8b "Initial commit"` (no prior development) |
| Existing applications | None — no backend, frontend, or database code exists |
| Existing dependencies | None — no `pom.xml`, `package.json`, or lockfiles |
| Existing database schema | None — `.env` contains a template placeholder (`DATABASE_URL=file:…/custom.db`) unrelated to this ERP; it is a sandbox artifact and is **not** used by the ERP |
| Working modules | None to preserve; nothing to overwrite or delete |
| `.gitignore` | Contained only `skills/` and `node_modules/`; extended in this phase (see ADR-013) |
| `skills/`, `download/`, `upload/` | Sandbox workspace folders, not application code; excluded from the build |

**Conclusion: greenfield build.** The repository is initialized per the Phase‑1 architecture below. No pre-existing implementation conflicts exist.

## 2. Uploaded design references

Two owner-supplied images were reviewed and registered in `SCREEN_REGISTRY.md`:

1. `upload/06a66372-….png` (1536×1024) — **M COLLECTION ERP mockup collage**: navy sidebar with the M mark, top search bar, KPI cards, sales-overview chart, product card grid with SKU/price chips, filter panel, POS billing screen, QR “Product Found” mobile card, and a product-details drawer.
   - Mapped to: `CORE-001` (dashboard layout), `PROD-001` (product listing grid/filters), `PROD-003` (product details drawer), `PROD-010` (barcode/QR preview + public lookup card). POS/warehouse panels are Phase‑2+ references only.
   - **Data policy note:** the mockup shows sales KPIs (₹2,48,750 etc.). Per §21 (Dashboard Data Policy), Phase 1 adopts the *visual language and layout* but renders only real Phase‑1 data (catalog counts, user counts) and professional empty states for future modules. No fabricated KPIs.
2. `upload/l_4_….jpg` (1448×1086) — generic ERP dashboard (KPI row, trend chart, donut breakdown, activity feed, quick actions). Used as a **secondary layout-density reference** for `CORE-001`.

Both are treated as approved visual references; the design tokens in §19 (navy `#17365D`, blue `#2563EB`, workspace `#F8FAFC`) match reference 1 and are adopted in `DESIGN_SYSTEM.md`.

## 3. Environment assessment (this sandbox)

| Capability | Status | Consequence |
| --- | --- | --- |
| Java 21.0.13 | Installed | Available fallback runtime |
| Java 25 (apt) | Available in apt **but no sudo/root** | JDK 25 is installed user-space from a Temurin tarball (ADR-001) |
| Maven | Not installed | Apache Maven 3.9.9 installed user-space (`.tools/`) |
| Docker | Not available, no root | Testcontainers-based integration tests are wired for CI/dev-with-Docker; in this sandbox the same suite runs against portable PostgreSQL 17.12 binaries (ADR-010) |
| PostgreSQL | Not installed system-wide | Portable PG 17.12 (Zonky binaries) runs unprivileged for local verification |
| Node 24 / npm 11 | Installed, npm registry reachable | Vite + React + TS toolchain usable |
| Network | Maven Central + npm reachable | Dependency resolution works |

## 4. Identified risks / constraints

- **R1 — Toolchain pinning:** Java 25 + Spring Boot 4.1.3 must be verified by actual compilation (done in this phase; see ADR-001).
- **R2 — No Docker in sandbox:** staging deployment is *configured* (compose + Dockerfiles) but could not be *executed* here; documented honestly in the completion report.
- **R3 — Scope discipline:** Phase 1 implements the foundation modules only (identity, company, catalog, product/variant/SKU/barcode, media, import/export, pricing *schema*, audit). Inventory, POS, wholesale, GST, accounting are deliberately out of scope and architecturally prepared for.
- **R4 — Sandbox recycling:** all artifacts (code, docs, scripts, local DB) are persisted under `/home/z/my-project/`; long-running processes do not survive between turns, so verification runs are scripted and repeatable (`scripts/`).

## 5. Implementation plan (Stages 2–12)

1. **Stage 2** — finalize schema (`V1__phase1_schema.sql`, `V2__phase1_seed.sql`) + data dictionary + ERD.
2. **Stage 3** — backend skeleton (Spring Boot 4.1.3, Java 25, OpenAPI, error model, correlation IDs) + frontend skeleton (Vite, TS strict, design tokens).
3. **Stage 4** — authentication & RBAC (sessions, Argon2id, lockout, rate limiting, password reset, permission enforcement).
4. **Stage 5** — company, categories, brands, dynamic attribute engine.
5. **Stage 6** — product master, variant engine, variant matrix.
6. **Stage 7** — SKU generation engine (concurrency-safe), barcode/QR registry + public lookup.
7. **Stage 8** — media management, CSV import/export with preview & row errors, pricing/cost schema hooks.
8. **Stage 9** — audit logging (immutable), security event log.
9. **Stage 10** — full responsive UI per SCREEN_REGISTRY.
10. **Stage 11** — unit + integration + frontend tests executed; results reported honestly.
11. **Stage 12** — Docker/compose/CI artifacts, deployment guide, UAT checklist, completion report.
