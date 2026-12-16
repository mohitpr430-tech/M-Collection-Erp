# Changelog

All notable changes to the M Collection ERP are documented in this file. The format follows [Keep a Changelog](https://keepachangelog.com/) and versioning follows [Semantic Versioning](https://semver.org/).

## [1.2.0] - 2026-12-16

Phase 7 (double-entry finance & accounting) and Phase 8 (GST & tax management) delivered.

### Phase 7 — Finance & accounting

- **Foundation**: chart of accounts (system-critical protected, group accounts non-posting), flexible financial-year periods (lazy from finance settings, April-1 default; close/reopen permissioned + audited), finance settings with default account bindings and remappable source mappings
- **Vouchers**: JV/PV/RV/CV/OB/EX/DEP with draft → pending approval → approved → posted lifecycle, separation of duties (creator ≠ approver ≠ poster), unbalanced rejection, idempotent posting, linked reversal vouchers
- **General ledger**: immutable at the database level (UPDATE/DELETE trigger); every posted voucher writes balanced GL rows in one transaction
- **Accounting outbox**: source events (POS checkout/COGS/verification/returns/cancellations, wholesale invoicing + fulfillment COGS, receipt verify/allocate/reverse, GRN, landed cost, supplier invoices/payments, purchase returns, credit notes, marketplace settlements, depreciation) posted exactly once via unique idempotency keys; retry → DEAD_LETTER → operator requeue; scheduler drains every 15 s with a deterministic manual drain endpoint
- **Cash & bank**: cash/bank accounts (masked numbers only), contra transfers, bank charges/interest, CSV statement import with file+line duplicate detection, reconciliation with amount+date validation (imported statements never auto-post)
- **Operations**: expense lifecycle (draft → approve → post → pay, creator ≠ approver), fixed assets with straight-line depreciation schedules and authorized monthly posting
- **Views & reports**: subledgers reconciled against GL control accounts (AR/AP ageing with explicit difference reporting), trial balance (Σ Dr = Σ Cr asserted), P&L, balance sheet (prior-period retained earnings computed), direct cash flow, registers, day book, inventory-valuation and COGS reconciliation, dashboard
- **Infra**: Flyway V17–V18; 15 ACCOUNTING permissions; ACCOUNTANT/FINANCE_VIEWER roles

### Phase 8 — GST & tax management

- **Configuration**: company GST profile + registrations with GSTIN mod-36 checksum validation; verification statuses kept honest (FORMAT_VALIDATED is never VERIFIED; VERIFIED requires an official confirmation reference)
- **HSN**: master with format validation + product tax classification with effective dating (classification requires an existing HSN; missing/invalid-HSN reports; history preserved)
- **Rate master**: draft → submit → approve (creator ≠ approver) → active lifecycle, effective from/until, IGST ≠ CGST+SGST validation, source references, audit logs
- **Tax engine**: place-of-supply determination (B2B from the registered recipient state, B2C ship-to, exports zero-rated, UTGST substitution), CGST/SGST/IGST/cess split, HALF-UP scale-4 rounding (fixed a real bug: UTGST was wrongly added to IGST)
- **Snapshots**: immutable per-line tax snapshots on every posted sale/purchase — future rate changes never rewrite history; HSN enrichment from the effective classification
- **ITC**: input tax credit ledger from purchase tax postings, default PENDING_VERIFICATION (never auto-eligible), duplicate supplier invoices fail honestly and raise compliance issues
- **Returns**: GSTR-1 (B2B/B2CS/HSN/DOC sections from posted snapshots) + GSTR-3B summary (tax paid pinned at zero until explicit records) with prepare → validate → approve → export workflow; FILED status only with an operator-attested official confirmation reference
- **Reconciliation**: GSTR-2B import (file-hash duplicate 409) + matching (MATCHED / MISSING_IN_BOOKS / value/tax mismatches) with notes-required resolution
- **Compliance**: issue dashboard (criticality, resolution notes); validation engine (GSTIN, HSN, rate, place-of-supply, component consistency)
- **E-invoice / e-way bill**: honest frameworks — without IRP/GSP credentials the connectors report NOT_CONFIGURED; operator-attested official responses store IRN/EWB; nothing fabricated
- **Infra**: Flyway V19–V20; 16 GST permissions; GST_OFFICER/GST_APPROVER roles; GST dashboard + 18 reports

### Quality

- Backend: `mvn verify` green on a fresh PostgreSQL (unit + E2E phases 1–8; 193 tests, 0 failures — see `docs/phase-8/TEST-REPORT.md`)
- Frontend: build ✓, Vitest suites ✓; Finance + GST screens wired behind RBAC

[1.2.0]: https://github.com/mohitpr430-tech/M-Collection-Erp/releases/tag/v1.2.0

## [1.1.0] - 2026-12-16

Phase 3 (procurement), Phase 4 (retail POS), Phase 5 (wholesale) and Phase 6 (omnichannel integration platform) delivered.

### Phase 3 — Procurement & costing

- **Suppliers**: domestic and China/international suppliers with terms, contacts and documents
- **Purchasing**: purchase requisitions, purchase orders with approval workflow
- **Receiving**: GRN with barcode receiving and quality inspection
- **Landed cost**: allocation across received goods
- **Costing**: perpetual moving weighted-average cost with preserved cost layers
- **Returns**: purchase returns with supplier credit notes and the payable foundation
- **Infra**: Flyway migrations V8–V9; all stock effects on the Phase 2 ledger

### Phase 4 — Retail POS & billing

- **Billing**: keyboard-first barcode billing with server-side carts (hold/resume)
- **Discounts**: discount limits with manager approval
- **GST**: calculation foundation — on/off, inclusive/exclusive, CGST/SGST/IGST by state
- **Payments**: cash/UPI/card/split with verification workflow
- **Invoices**: invoice generation + A4/thermal reprint
- **Returns**: sales returns/exchanges
- **Cash desk**: cash register shifts with variance approval
- **Reports**: daily/product/cashier reports from real data

### Phase 5 — Wholesale management

- **B2B customers**: wholesale customer directory, categories, credit limits, credit period, status and blocking
- **Price lists**: customer/category/default fallback, quantity tiers and effective dates; price-override RBAC
- **Quotations**: quotation lifecycle (draft → sent → accepted → converted exactly once)
- **Sales orders**: orders with MOQ checks, credit validation (limits, exposure, concurrent orders), reservations via the Phase 2 engine
- **Fulfillment & invoicing**: fulfillment consumes reservations once; invoices only from fulfilled−invoiced quantities; due date = invoice date + credit period; unified MC-INV numbering with POS
- **Receivables**: receipts with verification, multi-invoice allocation (no over-allocation), outstanding + aging buckets, customer statements (document ledger)
- **Returns**: wholesale returns with conditions (RESALABLE/DAMAGED), credit notes applied to invoices (exactly one per return)
- **Reports**: sales summary, customer/product/salesperson reports, aging, credit exposure, collections — all from posted documents
- **Infra**: Flyway migrations V12–V13 (+V16 salesperson return-create), 10 wholesale screens

### Phase 6 — Omnichannel integration platform

- **Channels**: sales-channel registry with connection lifecycle (connect → CONNECTED / AUTHENTICATION_FAILED, disconnect → NOT_CONNECTED)
- **Credential vault**: AES-GCM encrypted credentials with a master key (MC_INTEGRATION_MASTER_KEY), write-only API — secrets never returned
- **Connector SPI**: ChannelConnector contract (authenticate, testConnection, capabilities); WEBSITE webhook connector COMPLETED; marketplace connectors remain NEEDS CREDENTIALS / NEEDS PLATFORM APPROVAL — no fake integrations
- **Catalog mapping**: channel variant mappings (ERP variant ↔ external SKU) with unmapped-line honesty
- **Channel pricing**: per-channel price rules with min-price guard
- **Inventory allocation**: ALL_AVAILABLE (with safety stock) and FIXED modes; availability = physical − reserved − safety − other FIXED allocations
- **Inventory sync**: honest push attempts — SKIPPED_UNSUPPORTED recorded, never faked
- **Order import**: manual API + signed webhooks; unmapped SKUs → SYNC_ERROR with zero stock movement; duplicates → 409; auto-reservation policy (system-actor reservations for webhook imports)
- **Webhooks**: HMAC-SHA256 signatures with timestamp replay window, exactly-once processing via UNIQUE(channel, event_id); payment status preserved verbatim; cancellation releases reservations exactly once; return/refund references with duplicate protection
- **Sync jobs**: scheduled poller with backoff and dead-letter, manual requeue
- **Monitoring**: integration dashboard with real counts, error log with notes-required resolution, reconciliation log
- **RBAC**: 17 integration permissions; audit on every channel/credential/order action
- **Infra**: Flyway migrations V14–V15; IntegrationsPage console

### Fixed

- Webhook-imported orders could not auto-reserve stock: `ReservationService.reserve()` required a user principal while webhook intake authenticates via the channel HMAC signature — reservations now support the system actor (nullable `created_by` per the V6 schema); HTTP endpoints stay RBAC-guarded
- Wholesale report date windows: an omitted `to` collapsed to `from` (empty ranges) — now defaults to today (Asia/Kolkata)
- SALESPERSON role could not initiate wholesale returns (missing `WHOLESALE_RETURN_CREATE`) — granted via migration V16; approval stays manager-only

### Quality

- Backend: unit 56/56; E2E on a fresh PostgreSQL 17.12 — Phase 1 20/20, Phase 2 19/19, Phase 3 17/17, Phase 4 16/16, Phase 5 14/14, Phase 6 18/18
- Frontend: tsc + vite production build green; Vitest 19/19


## [1.0.0] - 2026-12-16

First tagged release: Phase 1 (ERP foundation) and Phase 2 (warehouse & inventory) complete.

### Phase 1 — ERP foundation

- **Authentication & sessions**: Argon2id password hashing, login/logout, forgot/reset password with single-use tokens, password policy, rate limiting on sensitive endpoints, server-enforced session management
- **RBAC**: seeded role & permission matrix enforced in the service layer; UI permission gating
- **Company configuration**: M Collection profile with INR currency and Asia/Kolkata timezone
- **Catalog**: categories, brands, dynamic attribute definitions/options bound to categories (no schema changes when new attribute systems are introduced)
- **Product master & variant engine**: product lifecycle, variant matrix generation, per-variant attribute values
- **SKU engine**: configurable format, database-level uniqueness, concurrency-safe sequences
- **Barcode & QR registry**: primary Code 128 barcode, QR encoding an HTTPS lookup URL (Google Lens compatible), alias registry, regeneration with authorization, secure public lookup with an exposure policy that never reveals cost or customer data
- **Media**: product image upload with validation
- **CSV import/export**: template download, preview, row-level error reporting, batch history
- **Audit**: immutable audit logs plus security event log
- **Infra**: Flyway migrations V1–V5, docker-compose stack (PostgreSQL 17 + backend + nginx SPA), GitHub Actions CI

### Phase 2 — Warehouse & inventory

- **WMS**: warehouse/location tree with capacity rules engine
- **Opening stock**: manual entry and CSV import
- **Stock movements**: immutable stock ledger with balance projections
- **Transfers**: location-to-location transfers with reversals
- **Adjustments**: adjustment documents with approval flow
- **Stock counts**: count sessions and lines
- **Reservations**: stock reservations with expiry
- **Alerts**: low-stock thresholds and alerts
- **QR lookup tokens**: public lookup token issuance with public-exposure policy
- **Infra**: Flyway migrations V6–V7; 15 responsive screens

### Fixed

- K-01: 406 NOT_ACCEPTABLE handling for Accept-header negotiation; binary-aware integration client asserting PNG signatures

### Quality

- Backend: unit tests 17/17; integration suite green on a fresh PostgreSQL instance (39 integration tests in Phase 2, run against Testcontainers in CI)
- Frontend: Vitest unit suites for permission logic, formatting, stock math and UI components

[1.0.0]: https://github.com/mohitpr430-tech/M-Collection-Erp/releases/tag/v1.0.0
