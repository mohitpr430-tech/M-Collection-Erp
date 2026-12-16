# INTEGRATION ARCHITECTURE (Phase 6)

Flow: External Channels → Connectors (SPI) → Normalization (mapping/pricing/allocation) → ERP services (Phase 2 inventory, Phase 5 wholesale, Phase 4 payment patterns) — and back. ERP = source of truth.

- **Connector SPI** (`ChannelConnector`): authenticate/testConnection/fetchProducts/publish/updateInventory/fetchOrders/acknowledge/updateOrderStatus/fetchPayments/fetchReturns/updateShipment/processWebhook + `capabilities()`. Unsupported operations return `UNSUPPORTED` — never a fabricated success. Implementations: `GenericWebhookConnector` (WEBSITE — the only one active), test-only SHOPIFY mock (never in production code).
- **Credentials**: AES-256-GCM vault, key from `MC_INTEGRATION_MASTER_KEY` (dev fallback: persisted `integration_master_keys`). Write-only API; masked preview only.
- **Availability**: `max(0, physical − reserved − safety − Σ other-channel FIXED allocations)` from Phase 2 `stock_balances` under variant-row locks.
- **Order import**: UNIQUE(channel, external_order_id) + REQUIRES_NEW import + REQUIRES_NEW reservation attempts (inner failure → PENDING_CONFIRMATION, never poisons the outer tx).
- **Webhooks**: `/api/v1/public/webhooks/{channel}/events` — HMAC-SHA256(ts.body) with 300 s tolerance, durable inbox UNIQUE(channel,event_id), statuses PROCESSED/FAILED/DEAD_LETTER/REJECTED_SIGNATURE/IGNORED_DUPLICATE.
- **Scheduler**: the ERP's only `@Scheduled` poller (60 s) claims jobs `FOR UPDATE SKIP LOCKED`, exponential backoff (2^n min), dead-letter after max attempts, manual requeue. RabbitMQ deliberately not introduced (same documented decision as Phases 3–5; revisit with Phase 9 shipping volumes).
