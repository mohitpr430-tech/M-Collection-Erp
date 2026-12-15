# M COLLECTION ERP — Phase 1, 2, 3 & 4

Enterprise ERP for **M Collection** (footwear & clothing business): identity/RBAC, company, catalog, product master, variant engine, SKU generation, barcode/QR registry, media, CSV import/export, immutable audit — plus **Phase 2 warehouse & inventory**: WMS location tree with capacity engine, immutable stock ledger with balance projections, opening stock (manual + CSV), transfers with reversals, adjustments with approvals, stock counts, reservations and QR lookup tokens. **Phase 4 (delivered)**: retail POS — keyboard-first barcode billing with server-side carts (hold/resume), discount limits with manager approval, GST calculation foundation (on/off, inclusive/exclusive, CGST/SGST/IGST by state), cash/UPI/card/split payments with verification workflow, invoice generation + A4/thermal reprint, sales returns/exchanges, cash register shifts with variance approval, and real-data daily/product/cashier reports — all deducting stock exclusively through the Phase 2 ledger.

**Phase 3 (delivered)**: suppliers (domestic + China/international), purchase requisitions, purchase orders with approval workflow, goods receipt notes with barcode receiving and quality inspection, landed-cost allocation, perpetual moving weighted-average costing with preserved cost layers, purchase returns with supplier credit notes and the supplier payable foundation — all on the Phase 2 stock ledger. Built to be extended with purchases, POS, wholesale, GST and accounting in later phases **without schema redesign**.

## Stack (pinned)

| Layer | Technology |
| --- | --- |
| Backend | Java 25 LTS (Temurin) · Spring Boot **4.1.3** · Spring Security (Argon2id) · Spring Data JPA (Hibernate 7.4) · Flyway 12.4 · springdoc-openapi 3.3 · ZXing 3.5.3 · Commons-CSV 1.14 |
| Database | PostgreSQL 17 · UUID PKs · NUMERIC(19,4) money · TIMESTAMPTZ |
| Frontend | React 19 · TypeScript 5.9 (strict) · Vite 7 · React Router 7 · TanStack Query 5 · React Hook Form + Zod · lucide-react · Vitest |
| Infra | Docker multi-stage images · docker-compose (postgres + backend + nginx SPA) · GitHub Actions CI |
| Tests | JUnit 5 + Testcontainers 2.0.5 (CI) / portable PostgreSQL (Docker-less envs) · Vitest + Testing Library |

## Repository layout

```
backend/    Spring Boot modular monolith (com.mcollection.erp.*)
  src/main/resources/db/migration/   V1–V11 Flyway migrations
frontend/   Vite + React SPA (src/pages per SCREEN_REGISTRY)
docs/       Architecture, data dictionary, screen registry, UAT, reports
scripts/    Rebuildable toolchain + verification scripts
docker-compose.yml  Local/staging stack
.github/workflows/ci.yml  Build + tests + images
```

## Quick start (Docker)

```bash
docker compose up -d --build
# frontend: http://localhost:5173   backend API: http://localhost:8080/api/v1
# OpenAPI:  http://localhost:8080/api/v1/api-docs  UI: /api-docs
```

First start creates the Super Admin account from `MC_INITIAL_ADMIN_EMAIL`; if `MC_INITIAL_ADMIN_PASSWORD` is unset a random password is logged **once**.

## Quick start (this sandbox, no Docker)

```bash
scripts/setup_local_tools.sh       # JDK25 + Maven + portable PostgreSQL (idempotent)
bash scripts/build_backend.sh compile
MC_DB_URL=jdbc:postgresql://127.0.0.1:55432/mcollection_erp \
MC_INITIAL_ADMIN_PASSWORD='ChangeMe!2026' \
  .tools/jdk25/bin/java -jar backend/target/erp-backend-1.0.0-SNAPSHOT.jar
cd frontend && npm install && npm run dev
```

Verified end-to-end in this environment by `scripts/smoke_test.sh` (login → RBAC → catalog → product/variants → SKU → barcode → public lookup → CSV import commit → audit) and `Phase1EndToEndIntegrationTest`.

## Scope (Phase 1, 2, 3 & 4)

Phase 1: authentication/sessions/RBAC, company config, categories/brands, dynamic attribute engine, products, variants, SKU engine, barcode/QR registry + **secure public lookup** (Google-Lens compatible), media, CSV import/export with preview, audit + security events, responsive UI (screen registry `SCREEN_REGISTRY.md`).

Phase 2: warehouse & inventory — WMS location tree + capacity rules, opening stock (manual + CSV), stock transfers with reversals, adjustments with approval flow, stock counts, reservations with expiry, low-stock alerts, immutable stock ledger + balance projections, QR lookup tokens with public-exposure policy.

Out (prepared for): purchases + moving-weighted-average cost postings (Phase 3 — schema ready), POS, wholesale credit, GST, accounting.

## Key documents

`docs/ARCHITECTURE.md` · `docs/DATA_DICTIONARY.md` · `docs/SCREEN_REGISTRY.md` · `docs/DESIGN_SYSTEM.md` · `docs/DEPLOYMENT.md` · `docs/UAT_CHECKLIST.md` · `docs/KNOWN_ISSUES.md` · `docs/PHASE1_COMPLETION_REPORT.md` · `docs/PHASE2_ASSESSMENT.md` · `docs/PHASE2_COMPLETION_REPORT.md`
