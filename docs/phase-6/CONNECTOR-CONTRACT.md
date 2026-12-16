# CONNECTOR CONTRACT

| Channel | Official API | Auth | Supported here | Unsupported (returns UNSUPPORTED) | Status |
|---|---|---|---|---|---|
| M COLLECTION Website (WEBSITE) | Our own signed webhook intake (HMAC-SHA256, X-MC-* headers) | HMAC secret | authenticate, testConnection, verifySignature, processWebhook (order.created/cancelled, payment.updated, return.created) | fetch*/publish/updateInventory push (website team hasn't published a pull/push API yet) | COMPLETED (webhook path) — TESTED in Phase6 suite |
| Shopify | Admin GraphQL/REST (official) | OAuth2 / Admin API token | — | all (connector not written) | NEEDS CREDENTIALS + NEEDS PLATFORM APPROVAL |
| WooCommerce | WP REST API (official) | API key | — | all | NEEDS CREDENTIALS |
| Amazon Seller Central | SP-API (official) | LWA OAuth2 | — | all | NEEDS CREDENTIALS + APPROVAL |
| Flipkart Seller Hub | Flipkart Marketplace API (official) | OAuth2 | — | all | NEEDS CREDENTIALS |
| Meesho Supplier Panel | Supplier API (official, gated) | token | — | all | NEEDS CREDENTIALS |

Rules: a connector ships only with approved credentials + sandbox evidence; every operation maps payloads in the connector (no platform logic in core services); rate limits/pagination/retries are per-connector; every outcome is audited.
