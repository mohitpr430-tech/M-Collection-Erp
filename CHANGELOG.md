# Changelog

All notable changes to the M Collection ERP are documented in this file. The format follows [Keep a Changelog](https://keepachangelog.com/) and versioning follows [Semantic Versioning](https://semver.org/).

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
