# PHASE 3 — IMPLEMENTATION PLAN (M COLLECTION ERP)

## Execution order (from the approved brief) and mapping to actual work units

| Step | Work unit | Deliverable touchpoints |
|---|---|---|
| 1–2 | Repository audit + Phase 1/2 integration analysis (DONE — see PHASE_3_REPOSITORY_AUDIT.md) | docs |
| 3 | Database + API architecture (V8 schema, V9 seed, API contract) | migrations + PHASE_3_DATABASE_IMPACT.md + PHASE_3_API_DESIGN.md |
| 4 | Supplier module (entities, service, controller, documents via StorageService, history/outstanding queries) | `erp/supplier/*` |
| 5 | Purchase requisitions (status machine, convert-to-PO) | `erp/purchase/*` |
| 6 | Purchase orders + approvals (state machine, doc numbers, print view) | `erp/purchase/*` |
| 7 | GRN + barcode receiving (draft scaffold from PO, scan-identify reuse, no stock effect until post) | `erp/grn/*` |
| 8 | Quality inspection + shelf allocation (inspection records, status buckets, capacity via posting engine) | `erp/grn/*` |
| 9 | Landed cost engine (4 allocation methods, valuation adjustments, later invoices) | `erp/landedcost/*` |
| 10 | Weighted average costing (`CostingService` + WacMath, layers, history, origin stock) | `erp/costing/*` |
| 11 | Purchase returns + supplier credit notes | `erp/returns/*` |
| 12 | Supplier payable foundation (invoice refs + balance transactions) | `erp/payable/*` |
| 13 | Frontend screens (desktop + responsive/mobile receiving) | `frontend/src/pages/purchase|suppliers|costing` |
| 14 | RBAC (23 permissions, role grants) + audit wiring on every state change | V9 seed + services |
| 15 | Automated tests: WacMath/LandedCostAllocator unit tests + `Phase3EndToEndIntegrationTest` (real HTTP + PostgreSQL, all 20 brief scenarios) | backend tests |
| 16 | Security + regression: Phase 1/2 IT suites re-run on the same DB build; permission-denial matrix tested | CI |
| 17 | Staging deployment + UAT | DEPLOYMENT.md unchanged; UAT_CHECKLIST.md extended |

## Key design decisions (locked before coding)

1. **One stock engine.** GRN post and return post call `StockPostingService` inside their own single transaction; costing updates join the same transaction (`Propagation.REQUIRED`) so stock + cost + document state commit atomically or not at all.
2. **WAC per sellable variant, company-wide.** `variant_cost_balances` is keyed by variant only (one legal entity, single primary currency). Warehouse-level quantity detail stays in `stock_balances`; valuation aggregates per variant. Origin split (`variant_origin_stock`) is quantity-level per origin, valued at the same WAC (origin-specific cost layers preserved in `inventory_cost_layers` for auditability).
3. **Landed cost is a value-only WAC adjustment.** Base receipt cost = PO line price (net of discount, excluding recoverable input tax). Charges post later as value deltas over received qty; per-GRN-line allocation detail is preserved. This supports late freight invoices without rewriting receipt cost.
4. **Returns reverse at current WAC** (approved policy: perpetual moving average has no per-batch carrying value in the balance; batch costs stay in layers for traceability and for the credit-note reference rate).
5. **Approval model.** Submit → PENDING_APPROVAL → APPROVED/REJECTED. `SUBMITTED` is a valid enum value retained for API compatibility with the approved status list (documented in PURCHASE_ORDER_WORKFLOW.md); the engine treats it as an alias state reachable only via API for integrators — UI uses the canonical machine.
6. **Immutability.** Posted GRN/returns/cost-history rows are never edited; DB triggers guard cost history; corrections are new compensating documents.
7. **No new infrastructure.** No Redis/RabbitMQ introduction in Phase 3 (nothing requires them; decision recorded in audit doc K-32/K-37 for later phases).

## Risk controls

- **Concurrency:** all postings serialize on `stock_balances` row locks (deterministic order) + `FOR UPDATE` on the GRN/charge/return row before validation; duplicate posting blocked by `IdempotencyService.claim` + status transition guards + unique allocation constraint.
- **Negative inventory:** prohibited by `StockPostingService.validateSufficient` (returns only from SELLABLE, never reserved).
- **Over-receipt:** GRN post recomputes remaining = ordered − received from PO lines inside the same lock scope; exceeding without explicit override is a 422.
- **Money precision:** `BigDecimal` everywhere; unit costs scale 6 HALF_UP; quantities scale 2; totals scale 4. Pure math extracted into `WacMath`/`LandedCostAllocator` (unit-testable without Spring).

## Definition of done (Phase 3)

Brief §24 acceptance criteria + all critical IT tests green on fresh PostgreSQL + Phase 1/2 regression suites green + build green + docs complete. Anything less is reported as PARTIALLY IMPLEMENTED / NOT IMPLEMENTED in PHASE_3_COMPLETION_REPORT.md — no silent skipping.
