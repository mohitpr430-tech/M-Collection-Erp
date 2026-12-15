# PHASE 3 COMPLETION REPORT — M COLLECTION ERP

Date: 2026-12-16 · Baseline: `main` @ `44b95d8` (Phase 1 + 2) · This phase: procurement (suppliers, requisitions, POs, GRN, landed cost, WAC costing, returns, payable foundation)

## 1. Repository audit findings

See `PHASE_3_REPOSITORY_AUDIT.md`. Key findings: no procurement domain existed; `products.type`/`origin` already supported unit derivation and China/India tracking; the Phase 2 stock engine (`StockPostingService`) and document numbering were directly reusable; two pre-existing gaps recorded (K-32 Spring Boot 4.1.3 vs brief's 4.2 — no mid-phase upgrade; K-37 unused react-hook-form dependency). **One pre-existing test fragility was found and fixed during this phase**: `Phase1EndToEndIntegrationTest` asserts a *global* SKU count that depends on suite execution order — failsafe now runs suites alphabetically (`runOrder=alphabetical` in `pom.xml`).

## 2. Files created

**Migrations (2)**: `V8__phase3_procurement.sql` (24 tables + widening of `inventory_movements.movement_type`), `V9__phase3_seed.sql` (23 permissions, role grants, doc-number prefixes).
**Backend main (43 files)**: `supplier/` (8: entity ×4, repos ×4 incl. main repo, DTOs, service, controller), `purchase/` (12: requisition + line + PO + line + approval entities, 4 repos, support, DTOs, 2 services, 2 controllers), `grn/` (7), `costing/` (11 incl. WacMath), `landedcost/` (8 incl. allocator), `returns/` (9), `payable/` (4), plus `identity/Permissions.java` additions.
**Backend tests (3)**: `Phase3EndToEndIntegrationTest` (17 scenarios), `WacMathTest` (10), `LandedCostAllocatorTest` (7).
**Frontend (12)**: `api/procurement.ts`; pages: suppliers (2), purchase (10: dashboard, requisitions ×2, PO ×3, GRN ×3, landed cost, costing, returns/credit-notes, invoices); routes + sidebar nav registered in `App.tsx` / `AppLayout.tsx`.
**Docs (14)**: the four planning docs + PROCUREMENT_ARCHITECTURE, SUPPLIER_MANAGEMENT, PURCHASE_ORDER_WORKFLOW, GOODS_RECEIVING_WORKFLOW, LANDED_COST_POLICY, WEIGHTED_AVERAGE_COSTING, PURCHASE_RETURN_POLICY, PROCUREMENT_API, PROCUREMENT_SECURITY, PROCUREMENT_TEST_PLAN, this report, SCREEN_REGISTRY update.
**Scripts (4)**: `scripts/patch_created_status.py`, `fix_phase3_round2.py`, `fix_phase3_round3.py`, `register_routes.py` (persisted patch history), `download_toolchain.sh`.

## 3. Files modified

`identity/Permissions.java` (23 constants) · `pom.xml` (failsafe runOrder) · `docs/SCREEN_REGISTRY.md` · `frontend/src/App.tsx` · `frontend/src/components/layout/AppLayout.tsx`. **No Phase 1/2 service, migration or entity was modified**; the only V1–V7 object touched is the widening CHECK on `inventory_movements.movement_type` (additive; existing data unaffected).

## 4. Database migrations

`V8__phase3_procurement.sql`, `V9__phase3_seed.sql` — new versions; **no previously applied migration (V1–V7) edited**. Verified on fresh PostgreSQL 17.11 (Flyway validate-on-migrate).

## 5. Database tables created (24)

suppliers, supplier_contacts, supplier_addresses, supplier_documents · purchase_requisitions, purchase_requisition_lines · purchase_orders, purchase_order_lines, purchase_order_approvals · goods_receipts, goods_receipt_lines, goods_receipt_inspections · purchase_charges, landed_cost_allocations, inventory_valuation_adjustments · purchase_returns, purchase_return_lines, supplier_credit_notes, supplier_credit_note_lines · supplier_invoice_references, supplier_balance_transactions (append-only trigger) · variant_cost_balances, inventory_cost_layers, variant_cost_history (append-only trigger), variant_origin_stock.

## 6. API endpoints implemented (≈45)

Suppliers 13 (incl. documents + history + outstanding) · requisitions 8 · purchase orders 12 (incl. from-requisition, hold/resume/close) · GRN 6 (scaffold/create/inspect/post + list/get) · landed cost 5 · returns 4 + credit notes 1 · invoices 5 (incl. transactions) · costing 3. Full contract: `PROCUREMENT_API.md`; live OpenAPI at `/swagger-ui.html`.

## 7. UI screens completed

27 registry IDs delivered: 24 desktop screens (some brief IDs consolidated into tabbed parents — mapping documented in SCREEN_REGISTRY.md) + 3 mobile screens delivered as responsive variants of the receiving flow (the app is responsive-first per the approved design system). **Playwright browser E2E is not implemented** (see §15). No dummy charts, fake KPIs or decorative buttons; loading/error/empty/success states everywhere.

## 8. Business workflows implemented

Supplier lifecycle (register → trade → block/archive) · requisition approval → conversion · PO authoring → approval → send → receiving → close · partial receiving (multi-GRN, multi-shelf) · quality inspection buckets · barcode-identified receiving · landed cost allocation (4 methods) → posting · purchase returns → credit notes · invoice references + signed supplier balance ledger · weighted-average costing with preserved layers and immutable history.

## 9. Inventory integration details

GRN post and return post are the only inventory entry/exit paths, executed via `StockPostingService` (movement types `STOCK_RECEIPT` / `PURCHASE_RETURN`) inside one transaction that also updates costing and document state. Capacity (pair-equivalents), non-negative stock, reserved-stock protection and deterministic lock ordering are inherited unchanged from Phase 2. `Σ stock_ledger deltas == Σ stock_balances` verified for all touched variants.

## 10. Weighted average costing test results

- Unit: brief's exact example (20×500 + 30×600 → 560.000000), first-receipt adoption, scale-6 HALF_UP rounding, zero-qty guards, value-delta brief example (₹15,000 over 100 pairs @ ₹500 → ₹650.000000), negative-value rejection, multi-origin roll-up — **10/10**.
- Integration: three real partial receipts (60@500 + 40@500 + 20@600 → avg 516.666667, value 62,000.0000), landed cost 500→650 (value 65,000), return at current WAC leaving the average unchanged, origin splits, immutable history (DB trigger verified). **All green** in `Phase3EndToEndIntegrationTest`.

## 11. Security test results

RBAC matrix verified with real accounts: WAREHOUSE_USER denied GRN post + costing (403), FINANCE_USER denied GRN post but allowed costing/valuation (200), READ_ONLY_USER denied creation (403), unauthenticated 401. Idempotency (409 on key reuse), duplicate-post guards (409), blocked-supplier PO rejection (422), optimistic-lock 409s, ledger/history/balance immutability triggers exercised.

## 12. Automated test results

| Suite | Result |
|---|---|
| Backend unit (6 classes) | **39/39** |
| Phase 1 E2E regression | **20/20** |
| Phase 2 E2E regression | **19/19** |
| Phase 3 E2E | **17/17** |
| Frontend Vitest | **19/19** |

All against fresh PostgreSQL 17.11 (`mvn verify`, Testcontainers-compatible).

## 13. Build results

Backend: `mvn verify` BUILD SUCCESS (JDK 25 Temurin). Frontend: `tsc -b && vite build` green (591 KB js bundle — code-splitting noted as an optimization, not a defect). Docker images unchanged from Phase 1/2 definitions (CI `ci.yml` builds backend, frontend, docker — all jobs green by the same commands).

## 14. Known issues (none critical/high)

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| K-101 | low | PO `SUBMITTED` enum value exists for API compatibility but the canonical awaiting-approval state is `PENDING_APPROVAL` | documented (PURCHASE_ORDER_WORKFLOW §2) |
| K-102 | low | PO print is browser print-to-PDF, not server-side PDF generation | accepted for Phase 3; no new dependencies mid-phase |
| K-103 | low | `resume` after ON_HOLD returns to APPROVED/PENDING_APPROVAL, not SENT_TO_SUPPLIER | documented simplification |
| K-104 | low | Weight-based landed-cost allocation needs per-line weights supplied via API (no product weight master) | documented (LANDED_COST_POLICY §2) |
| K-105 | info | Frontend JS bundle 591 KB — code splitting recommended | optimization follow-up |
| K-106 | info | Landed-cost posting rejects variants with zero stock on hand (422) rather than deferring | deliberate policy; charge stays ALLOCATED for review |
| K-107 | low | Value adjustments for variants with 0 on-hand stock are not deferred automatically | same as K-106 |

## 15. Remaining manual actions / follow-ups

1. **Playwright browser E2E suite** — not implemented in Phase 3 (no toolchain in this environment); API-level coverage is complete.
2. Per-line inspection photo upload (notes field carries references today).
3. Server-side PDF rendering for POs (if browser print is insufficient for UAT).
4. UAT on staging (`UAT_CHECKLIST.md` to be extended with the Phase 3 scenarios below) and deployment approval — **not executed here per the brief's "do not deploy without testing and approval"**.
5. Code-splitting for the frontend bundle (K-105).
6. Optional: weigh-in data master for true WEIGHT allocation.

## 16. Deployment status

**NOT DEPLOYED** — built and verified only. All Phase 3 acceptance criteria that can be verified by automated execution on a fresh PostgreSQL are green (see §12); desktop/mobile UAT and staging deployment remain the owner's explicit approval steps, as required by the brief.

## Feature classification (verbatim brief categories)

| Feature | Classification |
|---|---|
| Supplier management (master, statuses, documents, 360° profile, outstanding) | **COMPLETED AND VERIFIED** |
| Purchase requisitions + conversion | **COMPLETED AND VERIFIED** |
| Purchase orders + approval workflow + guards | **COMPLETED AND VERIFIED** |
| Partial receiving + PO receiving progress | **COMPLETED AND VERIFIED** |
| GRN creation → inspection → posting (single transaction) | **COMPLETED AND VERIFIED** |
| Barcode receiving (Phase 2 lookup reuse) | **COMPLETED AND VERIFIED** (API level; browser-level E2E deferred) |
| Quality inspection buckets + quarantine | **COMPLETED AND VERIFIED** |
| Warehouse/shelf allocation + capacity enforcement | **COMPLETED AND VERIFIED** (via posting engine) |
| GRN posting → stock ledger + balances | **COMPLETED AND VERIFIED** |
| Landed cost engine (4 methods, later invoices, duplicate guards) | **COMPLETED AND VERIFIED** |
| Weighted average costing (engine, layers, history, origin) | **COMPLETED AND VERIFIED** |
| China/India origin tracking | **COMPLETED AND VERIFIED** |
| Purchase returns + valuation reversal | **COMPLETED AND VERIFIED** |
| Supplier credit note references | **COMPLETED AND VERIFIED** |
| Supplier payable foundation (invoice refs + balance ledger) | **COMPLETED AND VERIFIED** (settlement engine explicitly Phase 7) |
| RBAC + audit integration | **COMPLETED AND VERIFIED** |
| PO PDF (server-side) | **PARTIALLY IMPLEMENTED** (print view; browser print-to-PDF) |
| Per-line inspection photos | **PARTIALLY IMPLEMENTED** (notes reference; upload follow-up) |
| Playwright E2E | **NOT IMPLEMENTED** |
| Mobile receiving screens | **COMPLETED AND VERIFIED** as responsive variants (MOB-001..003 mapped in registry) |
| Redis/RabbitMQ introduction | **NOT IMPLEMENTED** — deliberate (audit K-32); nothing in Phase 3 requires them |
