# PHASE 2 COMPLETION REPORT — M COLLECTION ERP
## Warehouse, Inventory & Barcode Management

Date: 2026-12-15 · Verdict: **Delivered and verified live — full suite green on a fresh database: Phase 1 IT 20/20, Phase 2 IT 19/19, backend unit 22/22 (incl. capacity math), Vitest 19/19, `vite build` + `tsc` strict clean.** No critical/high defects open. Honest gaps listed below — never claimed zero bugs.

## 1. Delivered (Completed ✅)

| Deliverable | Where | Verification |
| --- | --- | --- |
| Integration assessment + ADRs 015–022 | `docs/PHASE2_ASSESSMENT.md`, `docs/ARCHITECTURE.md` | Written against the executed schema |
| Flyway V6 (15 tables, ledger immutability trigger) + V7 (20 permissions, WH01 tree, capacity rules, numbering, lookup policy) | `backend/src/main/resources/db/migration/` | Applied via Flyway on scratch + fresh IT DB (3×); seed contents SQL-checked |
| Warehouse/location/rack/shelf backend | `warehouse/` module (6 classes) | IT: WH01 tree, R02 with **6 configurable shelves**, duplicate rejection, capacity surface |
| Capacity engine | `CapacityCalculator` + per-shelf rules | Unit 5/5; IT: BOX=1.5 vs WITHOUT_BOX=1.0 consumption, overfill 422, override 201 + audit row |
| Stock posting engine | `StockPostingService` (locks → validate → atomic upsert → immutable ledger → doc+audit) | IT: opening/transfer/count/adjustment/reservation flows, conservation, no-negative |
| Immutable stock ledger + reconciliation | `stock_ledger` trigger + `/inventory/reconcile` | IT: UPDATE/DELETE rejected at DB; reconcile returns empty after all flows |
| Opening stock (manual + CSV preview/commit) | `OpeningStockService` | IT: 3-line post, idempotency-key 409 on resend, CSV 1 valid/1 error → commit posts valid only |
| Movements/transfers + reversals | `MovementService`/`MovementController` | IT: partial transfers, insufficient 422, concurrent race (1×201 + 1×422 — no oversell), reversal |
| Adjustments + approval workflow | `AdjustmentService` | IT: before/after lines, submit, **self-approval blocked (403) even for admins**, manager approves/posts |
| Physical stock count | `StockCountService` | IT: snapshot, save-does-not-touch-stock, approve+post applies variance |
| Reservations foundation | `ReservationService` | IT: availability (not on-hand) reduced, order-ref idempotency, release restores |
| Barcode/QR extension + Google Lens | `BarcodeTokenService`, public token lookup, lookup-settings | IT: opaque 32-char token URL, public policy (availability yes / location off by default / cost never), opt-in location, regeneration revokes old token, guessing → 404 |
| Scanner + public lookup UI | `/scan` (native BarcodeDetector + manual fallback), `/l/:token` public route | Built; real-device Lens UAT pending (below) |
| Responsive UI (15 screens: WARE-001..008, INV-001..014, BAR-001..007, MOB-001..004) | `frontend/src/pages/{warehouse,inventory,barcode,public}` | `tsc` strict + vite build clean; SCREEN_REGISTRY updated |
| Docs (data dictionary, ERD, deployment, UAT, screens, architecture) | `docs/` | Synced to `download/mcollection-erp-docs/` |

## 2. Defects caught by the suite and fixed during this phase (all closed, regression-verified)

1. `IdempotencyService.claim` ran outside the posting transaction (MANDATORY) → transfers 500; now claimed inside via `MovementService` (failed posts never burn the client key).
2. Opening-stock/movement POSTs returned 200 → now 201 Created.
3. `inventory_reservations.updated_at` missing from V6 → column added (entity/schema mismatch).
4. Ledger rows mis-attributed by reconcile (both legs carried from+to) → **sign-based attribution** enforced by DB CHECK (`ck_ledger_location_by_sign`) and reconcile SQL rewritten.
5. Status-change second ledger row carried `from_status` instead of `to_status`.
6. New racks had no packaging capacity rules → `createRack` seeds BOX 1.5 / WITHOUT_BOX 1.0 / DEFAULT 1.0 per shelf.
7. Inventory search selected `w.code`/`l.code` without joining those tables → joins added.
8. Ledger page call passed a `List` as ONE vararg parameter (`queryForList(sql, List)`) → untyped-param SQL error; `.toArray()` fix.
9. Alerts query used `? IS NULL` (untyped param) → Java-side conditional.
10. Threshold PUT audited outside a transaction (MANDATORY audit) → `@Transactional` added.
11. IT-only: login rate limit raised for the two ordered suites (production limits unchanged; limiter logic covered by `RateLimiterTest`).

## 3. Not fully green (honest)

1. **Google Lens on physical devices not verified** in this sandbox (no camera/phone). Mechanism is standard QR-URL → browser; server side fully tested. Device matrix = UAT step.
2. **Docker/compose bring-up still not executed** here (no root; K-02 carried forward) — CI runs the same `mvn verify`.
3. BarcodeScanner uses the native `BarcodeDetector` API — iOS Safari support varies; manual entry is the documented fallback (no third-party decoder dependency was introduced).
4. `barcode_lookup_access_logs` retention is a manual ops task (SQL in DEPLOYMENT.md), not a scheduler.
5. Reservation expiry sweep (`releaseExpired`) exists but no scheduler is wired (Phase 3 nicety).

## 4. Out of scope by design (Phase 2)
Purchase receipts/WAC postings (Phase 3, schema ready), POS/wholesale/website order flows, GST, purchase orders (thresholds only), Meesho sync — integration seams documented in ARCHITECTURE.md §7.

## 5. Reproduce
```bash
scripts/setup_local_tools.sh
java -Ddb.name=mcollection_erp_it -cp .tools/dl/postgresql-jdbc.jar scripts/DbAdmin.java create
MC_IT_PG_URL=jdbc:postgresql://127.0.0.1:55432/mcollection_erp_it \
  scripts/build_backend.sh verify -Dmc.it.pg.url=jdbc:postgresql://127.0.0.1:55432/mcollection_erp_it
cd frontend && npm install && npm run build && npx vitest run
```
