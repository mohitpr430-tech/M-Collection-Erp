-- GELAX ERP: Wholesale Customer Enhancements, WhatsApp Cloud API Integration, & Wholesale Product Enquiries

ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS whatsapp_number VARCHAR(40),
    ADD COLUMN IF NOT EXISTS village VARCHAR(100),
    ADD COLUMN IF NOT EXISTS whatsapp_opt_in BOOLEAN NOT NULL DEFAULT TRUE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_company_mobile
    ON customers(company_id, mobile)
    WHERE mobile IS NOT NULL AND mobile <> '';

CREATE TABLE IF NOT EXISTS whatsapp_config (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          UUID NOT NULL REFERENCES companies(id),
    provider            VARCHAR(40) NOT NULL DEFAULT 'META_CLOUD_API',
    business_name       VARCHAR(160) NOT NULL DEFAULT 'GELAX ERP',
    connected_number    VARCHAR(40),
    phone_number_id     VARCHAR(80),
    waba_id             VARCHAR(80),
    access_token_enc    TEXT,
    verify_token        VARCHAR(120),
    connection_status   VARCHAR(30) NOT NULL DEFAULT 'DISCONNECTED'
                        CHECK (connection_status IN ('CONNECTED', 'DISCONNECTED', 'ERROR')),
    last_connected_at   TIMESTAMPTZ,
    updated_by          UUID REFERENCES users(id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_whatsapp_config_company UNIQUE (company_id)
);

CREATE TABLE IF NOT EXISTS whatsapp_templates (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       UUID NOT NULL REFERENCES companies(id),
    event_key        VARCHAR(60) NOT NULL,
    channel_key      VARCHAR(40) NOT NULL DEFAULT 'ALL',
    template_name    VARCHAR(120),
    business_name    VARCHAR(160) NOT NULL DEFAULT 'GELAX ERP',
    message_body     TEXT NOT NULL,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_wa_template UNIQUE (company_id, event_key, channel_key)
);

-- Seed default WhatsApp templates idempotently
INSERT INTO whatsapp_templates (company_id, event_key, channel_key, business_name, message_body)
SELECT c.id, t.ev, t.ch, t.bn, t.body
FROM companies c
CROSS JOIN (VALUES
    ('POS_PURCHASE', 'PHYSICAL_SHOP', 'GELAX Footwear', 'Hello {{customer_name}}, thank you for shopping at {{business_name}}! Invoice {{invoice_no}} dated {{purchase_date}} ({{payment_status}}).'),
    ('POS_PURCHASE', 'LNKICKS_WEBSITE', 'LNKICKS', 'Hello {{customer_name}}, your LNKICKS order {{invoice_no}} dated {{purchase_date}} is confirmed ({{payment_status}}). Thank you!'),
    ('POS_PURCHASE', '10A_QUALITY_WEBSITE', '10A QUALITY', 'Hello {{customer_name}}, your 10A QUALITY order {{invoice_no}} dated {{purchase_date}} is confirmed ({{payment_status}}). Thank you!'),
    ('WHOLESALE_ORDER', 'WHOLESALE', 'Geeta Laxmi Enterprise', 'Hello {{customer_name}}, your Wholesale Order {{order_no}} dated {{purchase_date}} has been confirmed. Status: {{payment_status}}.'),
    ('PENDING_PAYMENT', 'ALL', 'Geeta Laxmi Enterprise', 'Hello {{customer_name}}, payment reminder for Invoice {{invoice_no}} dated {{purchase_date}}. Status: {{payment_status}}. Please settle at your convenience.'),
    ('PAYMENT_RECEIVED', 'ALL', 'Geeta Laxmi Enterprise', 'Hello {{customer_name}}, payment received for Invoice {{invoice_no}} dated {{purchase_date}}. Status: {{payment_status}}. Thank you!')
) AS t(ev, ch, bn, body)
ON CONFLICT (company_id, event_key, channel_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS whatsapp_messages (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        UUID NOT NULL REFERENCES companies(id),
    dedup_key         VARCHAR(160),
    event_key         VARCHAR(60) NOT NULL,
    channel_key       VARCHAR(40),
    recipient_name    VARCHAR(160),
    recipient_phone   VARCHAR(40) NOT NULL,
    message_body      TEXT NOT NULL,
    provider_msg_id   VARCHAR(160),
    status            VARCHAR(30) NOT NULL DEFAULT 'QUEUED'
                      CHECK (status IN ('QUEUED', 'SENT', 'DELIVERED', 'READ', 'FAILED', 'CLICK_TO_CHAT_PREPARED')),
    error_message     TEXT,
    retry_count       INT NOT NULL DEFAULT 0,
    reference_type    VARCHAR(40),
    reference_id      UUID,
    created_by        UUID REFERENCES users(id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_wa_messages_dedup
    ON whatsapp_messages(company_id, dedup_key)
    WHERE dedup_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_wa_messages_created ON whatsapp_messages(created_at DESC);

CREATE SEQUENCE IF NOT EXISTS wholesale_enquiry_seq START WITH 1001 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS wholesale_enquiries (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      UUID NOT NULL REFERENCES companies(id),
    enquiry_no      VARCHAR(40) NOT NULL,
    customer_id     UUID REFERENCES customers(id),
    customer_name   VARCHAR(160) NOT NULL,
    customer_mobile VARCHAR(40),
    product_id      UUID REFERENCES products(id),
    product_code    VARCHAR(60) NOT NULL,
    product_name    VARCHAR(200) NOT NULL,
    variant_id      UUID REFERENCES product_variants(id),
    requested_size  VARCHAR(40) NOT NULL,
    requested_qty   NUMERIC(14,2) NOT NULL CHECK (requested_qty > 0),
    notes           VARCHAR(500),
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'ORDERED')),
    sales_order_id  UUID REFERENCES wholesale_sales_orders(id),
    reviewed_by     UUID REFERENCES users(id),
    reviewed_at     TIMESTAMPTZ,
    created_by      UUID REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_wholesale_enquiries_no UNIQUE (company_id, enquiry_no)
);

CREATE INDEX IF NOT EXISTS idx_wholesale_enquiries_status ON wholesale_enquiries(status, created_at DESC);
