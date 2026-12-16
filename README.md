# M COLLECTION ERP — Phase 1–8

Enterprise ERP for **M Collection** (footwear & clothing business): identity/RBAC, company, catalog, product master, variant engine, SKU generation, barcode/QR registry, media, CSV import/export, immutable audit — plus **Phase 2 warehouse & inventory**: WMS location tree with capacity engine, immutable stock ledger with balance projections, opening stock (manual + CSV), transfers with reversals, adjustments with approvals, stock counts, reservations and QR lookup tokens. **Phase 4 (delivered)**: retail POS — keyboard-first barcode billing with server-side carts (hold/resume), discount limits with manager approval, GST calculation foundation (on/off, inclusive/exclusive, CGST/SGST/IGST by state), cash/UPI/card/split payments with verification workflow, invoice generation + A4/thermal reprint, sales returns/exchanges, cash register shifts with variance approval, and real-data daily/product/cashier reports — all deducting stock exclusively through the Phase 2 ledger.

**Phase 3 (delivered)**: suppliers (domestic + China/international), purchase requisitions, purchase orders with approval workflow, goods receipt notes with barcode receiving and quality inspection, landed-cost allocation, perpetual moving weighted-average costing with preserved cost layers, purchase returns with supplier credit notes and the supplier payable foundation — all on the Phase 2 stock ledger. Built to be extended with purchases, POS, wholesale, GST and accounting in later phases **without schema redesign**.

**Phase 5 (delivered)**: wholesale management — B2B customers with credit limits/period and blocking, price lists (customer/category/default fallback, quantity tiers, effective dates, price-override RBAC), quotation lifecycle converting exactly once, sales orders with MOQ + credit validation (limits, exposure, concurrent orders), fulfillment consuming reservations once, invoicing only from fulfilled quantities with the unified MC-INV series, receipts with verification and multi-invoice allocation (no over-allocation), outstanding + aging buckets, customer statements (document ledger), wholesale returns with conditions and credit notes applied exactly once, and salesperson/aging/exposure/collections reports — all on the shared stock ledger and shared customer/price infrastructure.

**Phase 6 (delivered)**: production-grade omnichannel integration platform — the ERP stays the single source of truth for products, stock and orders. Sales-channel registry with connection lifecycle, AES-GCM credential vault (write-only, master key), a connector SPI with the WEBSITE webhook connector COMPLETED (HMAC-SHA256 signatures, timestamp replay window, exactly-once events), variant mappings, channel price rules with min-price guard, inventory allocations (ALL_AVAILABLE + safety / FIXED), honest inventory-sync attempts (SKIPPED_UNSUPPORTED recorded, never faked), order import with duplicate protection (409) and unmapped-SKU SYNC_ERROR, payment/cancel/return webhooks preserving external statuses verbatim, scheduled sync jobs with backoff + dead-letter + manual requeue, and a monitoring dashboard with a notes-required error-resolution flow. Marketplace connectors (SHOPIFY/WOOCOMMERCE/AMAZON/FLIPKART/MEESHO) remain NEEDS CREDENTIALS / NEEDS PLATFORM APPROVAL by policy — no simulated integrations.

**Phase 7 (delivered)**: double-entry finance & accounting — chart of accounts (system-protected, non-posting groups), flexible financial-year periods (lazy, April-1 default, close/reopen with audit), journal vouchers (draft → approve → post with separation of duties, unbalanced rejection, idempotent posting), an **immutable general ledger** (database trigger — corrections are linked reversal vouchers only), a transactional **accounting outbox** (source events from POS checkout/returns/cancellations, wholesale invoicing/fulfillment-COGS, receipts verify/allocate/reverse, GRN, landed cost, supplier invoices/payments, purchase returns, credit notes, marketplace settlements — posted exactly once via unique idempotency keys with retry → dead-letter → operator requeue), cash & bank management with CSV statement import (file+line duplicate detection) and amount-validated reconciliation (never auto-posting), expenses with RBAC approval, straight-line fixed-asset depreciation, subledger views that reconcile against GL control accounts, and reports (trial balance, P&L, balance sheet, direct cash flow, registers, AR/AP ageing, inventory-valuation + COGS reconciliation, dashboard) — every figure computed from the posted GL.

**Phase 8 (delivered)**: GST & tax management — company GST profile with registrations (GSTIN mod-36 checksum validation; statuses never conflated: FORMAT_VALIDATED ≠ VERIFIED), HSN master + product tax classification with effective dating (no name-based guessing), a GST rate master (draft → approval → active lifecycle, effective windows, IGST ≠ CGST+SGST validation), a centralized tax engine (place-of-supply determination — B2B uses the registered recipient state, not the shipping address; UTGST; cess; HALF-UP scale-4 rounding), immutable per-line **tax snapshots** on every posted sale/purchase (future rate changes never rewrite history), input-tax-credit ledger classified PENDING_VERIFICATION by default (never auto-eligible), GSTR-1/3B preparation aggregated from posted snapshots (approve → export; **FILED only with an operator-attested official confirmation reference**), GSTR-2B import + reconciliation (MATCHED / MISSING_IN_BOOKS / value-tax mismatches, notes-required resolution), compliance-issue dashboard, 18 reports, and honest e-invoice/e-way-bill frameworks (no IRP/GSP credentials exist in this deployment → connectors report NOT_CONFIGURED; no IRN, e-way bill or verification is ever fabricated).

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
  src/main/resources/db/migration/   V1–V20 Flyway migrations
frontend/   Vite + React SPA (src/pages per SCREEN_REGISTRY)
docs/       Architecture, data dictionary, screen registry, UAT, reports (docs/phase-5, docs/phase-6)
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

## Scope (Phase 1–8)

Phase 1: authentication/sessions/RBAC, company config, categories/brands, dynamic attribute engine, products, variants, SKU engine, barcode/QR registry + **secure public lookup** (Google-Lens compatible), media, CSV import/export with preview, audit + security events, responsive UI (screen registry `SCREEN_REGISTRY.md`).

Phase 2: warehouse & inventory — WMS location tree + capacity rules, opening stock (manual + CSV), stock transfers with reversals, adjustments with approval flow, stock counts, reservations with expiry, low-stock alerts, immutable stock ledger + balance projections, QR lookup tokens with public-exposure policy.

Phase 3: procurement — suppliers, requisitions, PO approvals, GRN + quality inspection, landed cost, weighted-average costing, purchase returns + credit notes, payables.

Phase 4: retail POS — carts (hold/resume), discount approvals, GST foundation, cash/UPI/card/split payments, invoices + reprints, returns/exchanges, cash shifts, real-data reports.

Phase 5: wholesale — B2B customers + credit, price lists, quotations, sales orders with credit validation, reservations, fulfillment, invoicing, receipts + allocation, outstanding/aging, statements, returns + credit notes, salesperson reports.

Phase 6: omnichannel — channels, credential vault, connector SPI, variant mappings, channel pricing, inventory allocations + honest sync, order import + signed webhooks (exactly-once), payment/cancel/return sync, sync jobs (backoff/dead-letter), monitoring dashboard, 17 integration permissions.

Phase 7: finance & accounting — chart of accounts, FY periods, journal vouchers with separation of duties, immutable GL (DB trigger), accounting outbox (exactly-once source postings from purchase/POS/wholesale/e-commerce), cash & bank + statement reconciliation, expenses, fixed assets + depreciation, subledger-vs-GL reconciliation, financial statements, 15 accounting permissions.

Phase 8: GST & tax — GST profile + registrations (checksum-validated, verification-honest), HSN master + effective-dated classifications, rate master with approval lifecycle, place-of-supply tax engine, immutable tax snapshots, ITC ledger (pending-verification default), GSTR-1/3B preparation + 2B reconciliation, compliance issues, 18 reports, honest e-invoice/e-way frameworks, 16 GST permissions.

Out (prepared for): dispatch/logistics (Phase 9), advanced BI (Phase 10), marketplace connectors once credentials and platform approvals exist; GST portal filing once an authorized GSP/IRP integration is configured.

## Key documents

`docs/ARCHITECTURE.md` · `docs/DATA_DICTIONARY.md` · `docs/SCREEN_REGISTRY.md` · `docs/DESIGN_SYSTEM.md` · `docs/DEPLOYMENT.md` · `docs/UAT_CHECKLIST.md` · `docs/KNOWN_ISSUES.md` · `docs/PHASE1_COMPLETION_REPORT.md` · `docs/PHASE2_ASSESSMENT.md` · `docs/PHASE2_COMPLETION_REPORT.md` · `docs/phase-5/` (wholesale architecture, API docs, test report) · `docs/phase-6/` (integration architecture, connector contract, webhook security, deployment guide, test report) · `docs/phase-7/` (accounting audit, architecture, chart of accounts, API, deployment, test report, known issues) · `docs/phase-8/` (GST audit, architecture, API, test report, known issues)
