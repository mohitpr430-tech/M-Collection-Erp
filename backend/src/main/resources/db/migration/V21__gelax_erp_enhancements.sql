-- ============================================================================
-- GELAX ERP — V21: Master Product Enhancements, QR Tokens, Sale Cost Snapshots
-- Safe, backward-compatible additive migration.
-- ============================================================================

-- 1. Product Master enhancements (Model, Quality/Grade, Default Packaging)
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS model_name VARCHAR(160),
    ADD COLUMN IF NOT EXISTS quality_grade VARCHAR(80),
    ADD COLUMN IF NOT EXISTS packaging_default VARCHAR(20) CHECK (packaging_default IN ('BOX','WITHOUT_BOX'));

-- Sequence for concurrency-safe master product code generation (CN-MODEL-000001 / IN-MODEL-000001)
CREATE SEQUENCE IF NOT EXISTS product_code_seq START WITH 100 INCREMENT BY 1;

-- 2. Public Read-Only Master Product QR Tokens (Google Lens / Mobile Camera)
CREATE TABLE IF NOT EXISTS product_qr_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id  UUID NOT NULL UNIQUE REFERENCES products(id) ON DELETE CASCADE,
    token       VARCHAR(64) NOT NULL UNIQUE,
    is_active   BOOLEAN NOT NULL DEFAULT true,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_product_qr_token ON product_qr_tokens (token) WHERE is_active = true;

-- 3. Sale-Time Cost & Origin Snapshots (Admin-only P&L historical accuracy)
ALTER TABLE sale_items
    ADD COLUMN IF NOT EXISTS origin VARCHAR(20),
    ADD COLUMN IF NOT EXISTS cost_price_snapshot NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS cogs_total NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS profit_amount NUMERIC(19,4);

ALTER TABLE wholesale_invoice_items
    ADD COLUMN IF NOT EXISTS origin VARCHAR(20),
    ADD COLUMN IF NOT EXISTS cost_price_snapshot NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS cogs_total NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS profit_amount NUMERIC(19,4);
