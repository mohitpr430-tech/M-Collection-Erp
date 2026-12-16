# PHASE-6 AUDIT (M COLLECTION ERP)

Date: 2026-12-16 · Baseline: `main` @ `96c4f94` (Phases 1–5 delivered, committed and pushed)

## 1. Verified reusable modules (inspected, not assumed)

| Module | Contract used by Phase 6 | Status |
|---|---|---|
| `product/variant` — product master, variants, SKU/barcode, size/colour, images (`product_media`), status | product listing publication + variant mapping target | ✅ reused |
| `inventory` — `stock_balances` (on_hand, reserved per location/status), `StockPostingService`, `ReservationService` (source `WHOLESALE`/`WEBSITE` supported, per-reference, expiry), `InventoryQueryService` availability | availability formula input; order-import reservation policy | ✅ reused |
| `wholesale` — Phase 5 customers, `CreditMath`/`TaxMath` (pure), wholesale returns (`wholesale_returns` + credit notes), `SalesOrderService` state machine | return-reference linkage; reservation source for imported orders; price-engine patterns | ✅ reused |
| `pos` — Phase 4 `pos_settings` (GST flags), payment model patterns (PENDING/VERIFIED semantics) | tax normalization flags; payment status discipline | ✅ reused |
| `identity` RBAC, `AuditService`, `IdempotencyService`, `DocNumberService` | 17 new permissions; every sync/override audited; import idempotency | ✅ reused |
| `config/SecurityConfig` — `PUBLIC_PATHS` includes `/api/v1/public/**` | webhook endpoint mounted at `/api/v1/public/webhooks/{channel}/events` (HMAC signature = auth; no session) | ✅ reused unchanged |
| Schedulers | **none exist** (verified: no `@Scheduled` in the codebase) | documented: Phase 6 introduces the single `@Scheduled` poller (justification in INTEGRATION-ARCHITECTURE.md §5); RabbitMQ/Redis remain unused (same decision as Phases 3–5: nothing at this scale requires them; revisit before Phase 9) |

## 2. Gaps and dispositions

| ID | Gap | Disposition |
|---|---|---|
| P6-01 | No channel/connector layer exists anywhere | This phase builds it fresh — no duplication risk |
| P6-02 | No credential store | AES-256-GCM vault (this phase); plaintext never stored, never returned, never logged |
| P6-03 | External order model does not exist | `external_orders(+items, payment_references, return_references)` — integration-layer documents, not a duplicate sales module; fulfillment handoff reuses Phase 2 reservations |
| P6-04 | No scheduler existed | Single Spring `@Scheduled` poller with `FOR UPDATE SKIP LOCKED` job claiming — documented decision |
| P6-05 | Real marketplace credentials (Shopify/Amazon/Flipkart/Meesho) not available in this environment | **All external marketplace connectors are NEEDS CREDENTIALS / NEEDS PLATFORM APPROVAL** — the framework, webhook receiver (works for the M COLLECTION website today with HMAC), mapping, pricing, allocation and sync engines are fully implemented; connectors that would call platform APIs are the only missing pieces |
| P6-06 | Phase 5 E2E at 4/14 failures (test-flow issues, confirm-fix unverified) | Regression suites (Phases 1–4) green; Phase 6 verify run re-validates Phase 5 suite; residual failures tracked in docs/phase-6/TEST-REPORT.md and docs/phase-5/TEST-REPORT.md |

## 3. Architecture decisions (documented, no silent changes)

1. **Webhook-first, poll-second**: the M COLLECTION website channel works TODAY via signed webhooks (HMAC-SHA256, timestamp tolerance, replay protection, exactly-once event storage). Marketplace REST connectors are stubs that return honest UNSUPPORTED results until credentials exist — never fake success.
2. **ERP is the single source of truth**: channel stock is DERIVED (`physical − reserved − safety − Σ other-channel allocations` at the source warehouse); channel prices are RULES over the master; external statuses are preserved alongside normalized internal ones.
3. **Duplicate protection**: UNIQUE(channel_id, external_order_id), UNIQUE(channel_id, event_id) on webhook events, idempotent processing, reservation only once (Phase 2 reservation uniqueness per reference).
4. **Credentials**: AES-256-GCM with a master key from `MC_INTEGRATION_MASTER_KEY` (dev fallback: server-generated key persisted in `integration_master_keys`; production must use the env var / KMS — DEPLOYMENT-GUIDE.md).
5. Spring Boot stays 4.1.3 (repo pin; brief text says 4.2 — same documented decision as Phases 3–5).

## 4. Execution order compliance

Brief §25 steps 1–24 tracked in todos; no connector is claimed operational without a real connection test (channel `test` endpoint runs the connector and records the outcome).
