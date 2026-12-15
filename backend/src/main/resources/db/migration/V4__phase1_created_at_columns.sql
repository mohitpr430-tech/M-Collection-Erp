-- V4__phase1_created_at_columns.sql
-- Entities share a common created_at base; these event/ledger tables carry a
-- semantic timestamp (occurred_at / changed_at / posted_at) — add created_at
-- alongside so the shared base mapping applies uniformly.

ALTER TABLE security_events      ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE variant_price_history ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE cost_transactions    ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
