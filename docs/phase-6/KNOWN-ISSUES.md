# KNOWN ISSUES (Phase 6)

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| P6-K01 | low | ~~1 residual Phase 6 E2E assertion (webhookSecurity)~~ | **RESOLVED 2026-12-16** — re-run green, 18/18 (docs/phase-6/TEST-REPORT.md) |
| P6-K02 | low | ~~4 Phase 5 E2E test-flow failures carried from Phase 5~~ | **RESOLVED 2026-12-16** — report date-window default + SALESPERSON return-create seed (V16) + test paths aligned with documented API; 14/14 (docs/phase-5/TEST-REPORT.md) |
| P6-K03 | info | Marketplace connectors (SHOPIFY/WOOCOMMERCE/AMAZON/FLIPKART/MEESHO) not implemented | NEEDS CREDENTIALS / NEEDS PLATFORM APPROVAL — framework ready |
| P6-K04 | info | Inventory push to the website not yet wired (website team to publish an inventory endpoint) | SKIPPED_UNSUPPORTED recorded honestly |
| P6-K05 | info | RabbitMQ not introduced; single @Scheduled poller instead (documented) | Revisit at Phase 9 scale |
| P6-K06 | low | Master-key dev fallback stored in DB; production must set MC_INTEGRATION_MASTER_KEY | DEPLOYMENT-GUIDE.md |
| P6-K07 | info | Shipment handoff limited to status references (Phase 9 owns dispatch) | By design |
| P6-K08 | low | Playwright browser E2E absent (no toolchain here) | API-level E2E + Vitest cover the flows |
| P6-K09 | low | ~~Webhook imports could not auto-reserve (ReservationService required a user principal; webhook intake is signature-authenticated)~~ | **RESOLVED 2026-12-16** — system-actor reservations (nullable created_by per V6 schema); cancellation test proves reserve-once → release-exactly-once |
