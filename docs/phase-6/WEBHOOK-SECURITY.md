# WEBHOOK SECURITY

1. Signature = hex HMAC-SHA256 over `{timestamp}.{rawBody}` with the channel secret (`X-MC-Signature`, `X-MC-Timestamp`); constant-time comparison.
2. Timestamp tolerance ±300 s — stale deliveries rejected as replays (stored REJECTED_SIGNATURE for audit).
3. Idempotency: UNIQUE(channel_id, event_id); concurrent duplicates collapse to one row (`duplicate:true` + 202).
4. Endpoint is public-by-network (`/api/v1/public/**`) but signature IS the authentication; anonymous ERP APIs remain 401/403.
5. Payloads stored in jsonb for authorized inspection; never logged to app logs; secrets never logged or returned.
6. Processing: PROCESSED exactly once; failures → FAILED (attempt-counted) → DEAD_LETTER; operator-visible in the Error Center.
