# TEST REPORT (M COLLECTION ERP — Phase 6)

Final run 2026-12-16, fresh PostgreSQL 17.12 (portable binaries), JDK 25, `mvn verify` (build_logs/verify_final5.log). **All suites green — zero residuals.**

| Suite | Result |
|---|---|
| Unit tests | **56/56** (incl. CreditMath 7, TaxMath 10) |
| Phase 1 E2E | **20/20** |
| Phase 2 E2E | **19/19** |
| Phase 3 E2E | **17/17** |
| Phase 4 E2E | **16/16** |
| Phase 5 E2E | **14/14** |
| Phase 6 E2E | **18/18 passed** |
| Frontend build (tsc + vite) | **green** |
| Frontend Vitest | **19/19** |

Phase 6 coverage: channel create/duplicate 409 · credential vault write-only (secret never in responses) · honest connection tests (CONNECTED / AUTHENTICATION_FAILED) · variant mapping (+bogus variant 422) · channel pricing resolve + min-price guard · availability formula (physical − reserved − safety − other FIXED allocations; FIXED cap) · honest inventory sync (SKIPPED_UNSUPPORTED recorded, never faked) · order import with unmapped-SKU SYNC_ERROR + zero stock movement · duplicate import 409 · webhook exactly-once (replay → duplicate:true, one ERP order) · invalid signature + stale timestamp rejected 422 · payment status preserved (REFUNDED) · cancellation releases reservations exactly once · return-reference import 409 on duplicate · refund reference 409 on duplicate · overselling prevented (1 unit, 2 racing orders → exactly one RESERVED, other PENDING_CONFIRMATION) · sync job SUCCESS run + FAILED→backoff→DEAD_LETTER→manual requeue · dashboard real counts · error resolution requires notes · RBAC sweep (viewer 403s) · disconnect → NOT_CONNECTED · anonymous admin API blocked.

## Resolution of the earlier residual + a production bug found during re-verification

1. **P6-K01 (webhookSecurity residual)** — the assertion was already the ERP-standard 422; the re-run confirmed green. Closed.
2. **New production bug found and fixed (webhook auto-reservation)** — re-verification with full Phase 5 data exposed that webhook-imported orders on `autoReserve` channels could never reserve stock: `ReservationService.reserve()` called `SecurityUtils.requireUser()`, but webhook intake authenticates via the channel HMAC signature (no user principal). Evidence: `integration_error_logs` row "Reservation failed for order WEBHOOK-…: Authentication required", and the cancellation test failing "reservation released exactly once". Fix: `reserve()` now uses the nullable system-actor path (`currentUser()`, created_by NULL) — matching the V6 schema, which deliberately makes `inventory_reservations.created_by` nullable for system-initiated reservations. HTTP reservation endpoints remain RBAC-guarded at the controller layer; the cancellation test now proves the real reserve-once → release-exactly-once cycle for webhook orders.

Channels classified: WEBSITE connector COMPLETED (webhook path verified end-to-end, including auto-reservation and cancellation release); SHOPIFY/WOOCOMMERCE/AMAZON/FLIPKART/MEESHO connectors NEED CREDENTIALS / NEEDS PLATFORM APPROVAL — framework + SPI ready, no connector claims operational without a real connection test.
