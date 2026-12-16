-- ============================================================================
-- M COLLECTION ERP — V14: Phase 6 omnichannel integration schema
-- Channels, encrypted credential store, variant mappings + listings, channel
-- price rules, inventory allocations + sync logs, sync jobs, webhook events,
-- external orders/items/payment/return references, integration error logs,
-- reconciliation logs. ADDITIVE ONLY.
-- ============================================================================

-- --------------------------------------------------------- integration keys
CREATE TABLE integration_master_keys (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    key_version integer NOT NULL UNIQUE,
    key_base64  varchar(64) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE integration_master_keys IS
    'AES-256-GCM key store. Production MUST supply MC_INTEGRATION_MASTER_KEY (env/KMS). This row is the documented dev fallback.';

-- ------------------------------------------------------------ sales_channels
CREATE TABLE sales_channels (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    code              varchar(30) NOT NULL,
    name              varchar(120) NOT NULL,
    channel_type      varchar(30) NOT NULL CHECK (channel_type IN
                        ('WEBSITE','SHOPIFY','WOOCOMMERCE','AMAZON','FLIPKART','MEESHO','OTHER')),
    base_url          varchar(300),
    external_store_id varchar(120),
    auth_method       varchar(30) NOT NULL CHECK (auth_method IN
                        ('HMAC_WEBHOOK','API_KEY','OAUTH2','NONE')),
    credential_ref    varchar(80),
    connection_status varchar(30) NOT NULL DEFAULT 'NOT_CONNECTED' CHECK (connection_status IN
                        ('NOT_CONNECTED','CONNECTED','AUTHENTICATION_FAILED','CONFIGURATION_REQUIRED',
                         'SYNC_PAUSED','ERROR','DISABLED')),
    sync_config       jsonb NOT NULL DEFAULT '{}'::jsonb,
    last_sync_ok_at   timestamptz,
    last_sync_fail_at timestamptz,
    notes             varchar(500),
    created_by        uuid REFERENCES users(id),
    updated_by        uuid REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_sales_channels_code ON sales_channels (company_id, upper(code));
CREATE INDEX idx_channels_status ON sales_channels (company_id, connection_status);
COMMENT ON TABLE sales_channels IS
    'External sales channels. credential_ref points into channel_credentials — never store plaintext secrets here or return them via APIs';

-- -------------------------------------------------------- channel_credentials
CREATE TABLE channel_credentials (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id     uuid NOT NULL REFERENCES sales_channels(id),
    kind           varchar(30) NOT NULL CHECK (kind IN ('API_KEY','API_SECRET','HMAC_SECRET','ACCESS_TOKEN')),
    ciphertext     bytea NOT NULL,
    key_version    integer NOT NULL REFERENCES integration_master_keys(key_version),
    masked_preview varchar(40),
    created_by     uuid REFERENCES users(id),
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_credentials_channel ON channel_credentials (channel_id);
COMMENT ON TABLE channel_credentials IS
    'AES-256-GCM encrypted (random 12-byte IV prefixed). Write-only via API — never selectable through controllers, never logged';

-- --------------------------------------------------- channel_variant_mappings
CREATE TABLE channel_variant_mappings (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    channel_id          uuid NOT NULL REFERENCES sales_channels(id),
    external_sku        varchar(80) NOT NULL,
    external_product_id varchar(80),
    external_variant_id varchar(80),
    variant_id          uuid NOT NULL REFERENCES product_variants(id),
    status              varchar(20) NOT NULL DEFAULT 'MAPPED' CHECK (status IN ('MAPPED','UNMAPPED','DISABLED')),
    last_validated_at   timestamptz,
    created_by          uuid REFERENCES users(id),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_channel_variant_mapping UNIQUE (channel_id, external_sku)
);
CREATE UNIQUE INDEX uq_channel_variant_mapping_ci ON channel_variant_mappings (channel_id, upper(external_sku));
CREATE INDEX idx_cvm_variant ON channel_variant_mappings (variant_id);
CREATE INDEX idx_cvm_channel ON channel_variant_mappings (channel_id, status);

-- ----------------------------------------------------- channel_product_listings
CREATE TABLE channel_product_listings (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    channel_id          uuid NOT NULL REFERENCES sales_channels(id),
    variant_id          uuid NOT NULL REFERENCES product_variants(id),
    external_product_id varchar(80),
    external_listing_id varchar(80),
    status              varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
                          ('DRAFT','READY_TO_PUBLISH','PUBLISHING','PUBLISHED','UPDATE_PENDING',
                           'FAILED','UNPUBLISHED','ARCHIVED')),
    published_payload   jsonb,
    last_sync_at        timestamptz,
    last_error          varchar(500),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_channel_listing UNIQUE (channel_id, variant_id)
);
CREATE INDEX idx_listings_status ON channel_product_listings (channel_id, status);

-- --------------------------------------------------------- channel_price_rules
CREATE TABLE channel_price_rules (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    channel_id     uuid NOT NULL REFERENCES sales_channels(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    price          numeric(19,4) NOT NULL CHECK (price >= 0),
    min_price      numeric(19,4) CHECK (min_price IS NULL OR min_price >= 0),
    max_price      numeric(19,4) CHECK (max_price IS NULL OR max_price >= 0),
    discount_percent numeric(5,2) CHECK (discount_percent IS NULL OR discount_percent BETWEEN 0 AND 100),
    effective_from date NOT NULL,
    effective_to   date,
    tax_inclusive  boolean NOT NULL DEFAULT false,
    status         varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_by     uuid REFERENCES users(id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    version        bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_channel_price UNIQUE (channel_id, variant_id, effective_from)
);
CREATE INDEX idx_price_rules_channel ON channel_price_rules (channel_id, variant_id, status);

-- ------------------------------------------------- channel_inventory_allocations
CREATE TABLE channel_inventory_allocations (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    channel_id     uuid NOT NULL REFERENCES sales_channels(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    warehouse_id   uuid NOT NULL REFERENCES warehouses(id),
    mode           varchar(20) NOT NULL DEFAULT 'FIXED' CHECK (mode IN ('FIXED','ALL_AVAILABLE','NONE')),
    allocation_qty integer CHECK (allocation_qty IS NULL OR allocation_qty >= 0),
    safety_stock   integer NOT NULL DEFAULT 0 CHECK (safety_stock >= 0),
    created_by     uuid REFERENCES users(id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    version        bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_channel_allocation UNIQUE (channel_id, variant_id, warehouse_id),
    CONSTRAINT ck_allocation_mode CHECK (
        (mode = 'FIXED' AND allocation_qty IS NOT NULL) OR
        (mode IN ('ALL_AVAILABLE','NONE') AND allocation_qty IS NULL))
);
CREATE INDEX idx_allocations_variant ON channel_inventory_allocations (variant_id);
COMMENT ON TABLE channel_inventory_allocations IS
    'Channel Available = max(0, physical − reserved − safety − Σ FIXED allocations of OTHER channels) per source warehouse. Atomic: computed under balance-row locks.';

-- --------------------------------------------------- channel_inventory_sync_logs
CREATE TABLE channel_inventory_sync_logs (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    channel_id        uuid NOT NULL REFERENCES sales_channels(id),
    variant_id        uuid NOT NULL REFERENCES product_variants(id),
    computed_available integer NOT NULL,
    sent_qty          integer,
    result            varchar(30) NOT NULL CHECK (result IN ('SENT','SKIPPED_NO_MAPPING','SKIPPED_UNSUPPORTED','FAILED','RECONCILED_OK','DISCREPANCY')),
    response_excerpt  varchar(500),
    error_message     varchar(500),
    synced_at         timestamptz NOT NULL DEFAULT now(),
    created_at        timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_inv_sync_logs_channel ON channel_inventory_sync_logs (channel_id, synced_at DESC);
CREATE INDEX idx_inv_sync_logs_result ON channel_inventory_sync_logs (result, synced_at DESC);

-- -------------------------------------------------------------- channel_sync_jobs
CREATE TABLE channel_sync_jobs (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    channel_id    uuid REFERENCES sales_channels(id),
    job_type      varchar(30) NOT NULL CHECK (job_type IN
                    ('PRODUCT_SYNC','INVENTORY_SYNC','PRICE_SYNC','ORDER_IMPORT','PAYMENT_SYNC',
                     'RETURN_SYNC','STATUS_SYNC','RECONCILE')),
    status        varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN
                    ('PENDING','RUNNING','SUCCESS','FAILED','DEAD_LETTER','PAUSED')),
    attempts      integer NOT NULL DEFAULT 0,
    max_attempts  integer NOT NULL DEFAULT 5,
    next_run_at   timestamptz NOT NULL DEFAULT now(),
    last_run_at   timestamptz,
    last_error    varchar(500),
    payload       jsonb NOT NULL DEFAULT '{}'::jsonb,
    run_by        uuid REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0
);
CREATE INDEX idx_sync_jobs_due ON channel_sync_jobs (status, next_run_at);

-- --------------------------------------------------------------- webhook_events
CREATE TABLE webhook_events (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid REFERENCES companies(id),
    channel_id       uuid NOT NULL REFERENCES sales_channels(id),
    event_id         varchar(120) NOT NULL,
    event_type       varchar(60) NOT NULL,
    signature_valid  boolean NOT NULL,
    payload          jsonb NOT NULL,
    status           varchar(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN
                       ('PENDING','PROCESSING','PROCESSED','FAILED','DEAD_LETTER','IGNORED_DUPLICATE','REJECTED_SIGNATURE','REJECTED_REPLAY')),
    process_attempts integer NOT NULL DEFAULT 0,
    last_error       varchar(500),
    source_ip        varchar(60),
    received_at      timestamptz NOT NULL DEFAULT now(),
    processed_at     timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_webhook_events ON webhook_events (channel_id, event_id);
CREATE INDEX idx_webhook_events_status ON webhook_events (status, received_at DESC);
COMMENT ON TABLE webhook_events IS
    'Durable webhook inbox. UNIQUE(channel_id, event_id) = replay/exactly-once protection. Signature-invalid and stale-timestamp events are stored with REJECTED_* status for audit.';

-- --------------------------------------------------------------- external_orders
CREATE TABLE external_orders (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    channel_id        uuid NOT NULL REFERENCES sales_channels(id),
    external_order_id varchar(120) NOT NULL,
    external_order_no varchar(80),
    status            varchar(30) NOT NULL DEFAULT 'IMPORTED' CHECK (status IN
                        ('IMPORTED','PENDING_CONFIRMATION','CONFIRMED','PROCESSING','PARTIALLY_FULFILLED',
                         'FULFILLED','CANCELLED','RETURN_REQUESTED','RETURNED','REFUND_PROCESSING',
                         'REFUNDED','SYNC_ERROR')),
    external_status   varchar(60),
    customer_name     varchar(160),
    customer_mobile   varchar(40),
    shipping_address  jsonb,
    billing_address   jsonb,
    order_date        timestamptz NOT NULL,
    currency          char(3) NOT NULL DEFAULT 'INR',
    subtotal          numeric(19,4) NOT NULL DEFAULT 0,
    discount_total    numeric(19,4) NOT NULL DEFAULT 0,
    tax_total         numeric(19,4) NOT NULL DEFAULT 0,
    shipping_charge   numeric(19,4) NOT NULL DEFAULT 0,
    total_amount      numeric(19,4) NOT NULL DEFAULT 0,
    external_payment_status varchar(40),
    payment_method    varchar(40),
    fulfillment_status varchar(30) NOT NULL DEFAULT 'UNFULFILLED' CHECK (fulfillment_status IN
                        ('UNFULFILLED','RESERVED','PARTIALLY_FULFILLED','FULFILLED','CANCELLED')),
    review_status     varchar(20) NOT NULL DEFAULT 'PENDING_REVIEW' CHECK (review_status IN ('PENDING_REVIEW','REVIEWED')),
    reservation_id    uuid,
    cancel_reason     varchar(400),
    sync_error        varchar(500),
    imported_by       uuid REFERENCES users(id),
    imported_at       timestamptz NOT NULL DEFAULT now(),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_external_orders ON external_orders (channel_id, external_order_id);
CREATE INDEX idx_external_orders_status ON external_orders (company_id, status, imported_at DESC);
CREATE INDEX idx_external_orders_channel ON external_orders (channel_id, imported_at DESC);
COMMENT ON TABLE external_orders IS
    'Integration-layer orders. UNIQUE(channel_id, external_order_id) = duplicate-import protection. Reservation happens at most once (reservation_id).';

CREATE TABLE external_order_items (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id       uuid NOT NULL REFERENCES external_orders(id),
    line_no        integer NOT NULL,
    external_sku   varchar(80) NOT NULL,
    mapping_status varchar(20) NOT NULL DEFAULT 'UNMAPPED' CHECK (mapping_status IN ('MAPPED','UNMAPPED')),
    variant_id     uuid REFERENCES product_variants(id),
    product_name   varchar(200),
    size_value     varchar(40),
    color_name     varchar(60),
    qty            numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_price     numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    tax_amount     numeric(19,4) NOT NULL DEFAULT 0,
    line_total     numeric(19,4) NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_external_order_items_order ON external_order_items (order_id);
CREATE INDEX idx_external_order_items_sku ON external_order_items (external_sku);

-- ------------------------------------------------- external_payment_references
CREATE TABLE external_payment_references (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         uuid NOT NULL REFERENCES companies(id),
    order_id           uuid NOT NULL REFERENCES external_orders(id),
    provider           varchar(60),
    external_txn_id    varchar(120),
    amount             numeric(19,4) NOT NULL CHECK (amount > 0),
    payment_date       timestamptz,
    external_status    varchar(40) NOT NULL CHECK (external_status IN
                         ('PENDING','AUTHORIZED','CAPTURED','PARTIALLY_PAID','FAILED','CANCELLED',
                          'REFUND_PROCESSING','REFUNDED')),
    currency           char(3) NOT NULL DEFAULT 'INR',
    refund_reference   varchar(120),
    settlement_reference varchar(120),
    recorded_at        timestamptz NOT NULL DEFAULT now(),
    created_at         timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_external_payments ON external_payment_references (order_id, external_txn_id, external_status);
COMMENT ON TABLE external_payment_references IS
    'External payment truth, preserved verbatim. ERP payment success is never inferred from order presence. Settlement reconciliation belongs to Phase 7.';

-- -------------------------------------------------- external_return_references
CREATE TABLE external_return_references (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         uuid NOT NULL REFERENCES companies(id),
    channel_id         uuid NOT NULL REFERENCES sales_channels(id),
    external_return_id varchar(120) NOT NULL,
    order_id           uuid NOT NULL REFERENCES external_orders(id),
    erp_return_id      uuid REFERENCES wholesale_returns(id),
    status             varchar(30) NOT NULL CHECK (status IN
                         ('REQUESTED','APPROVED','REJECTED','RECEIVED','REFUND_PROCESSING','REFUNDED','CANCELLED')),
    refund_amount      numeric(19,4) NOT NULL DEFAULT 0 CHECK (refund_amount >= 0),
    refund_reference   varchar(120),
    external_status    varchar(60),
    recorded_at        timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    created_at         timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_external_returns ON external_return_references (channel_id, external_return_id);

-- ------------------------------------------------------- integration_error_logs
CREATE TABLE integration_error_logs (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    channel_id      uuid REFERENCES sales_channels(id),
    category        varchar(40) NOT NULL CHECK (category IN
                      ('AUTHENTICATION_ERROR','PERMISSION_ERROR','API_RATE_LIMIT','NETWORK_ERROR',
                       'INVALID_PAYLOAD','SKU_MAPPING_ERROR','PRODUCT_VALIDATION_ERROR',
                       'INVENTORY_SYNC_ERROR','DUPLICATE_EVENT','ORDER_IMPORT_ERROR',
                       'PAYMENT_SYNC_ERROR','EXTERNAL_PLATFORM_ERROR')),
    severity        varchar(10) NOT NULL DEFAULT 'ERROR' CHECK (severity IN ('INFO','WARN','ERROR')),
    message         varchar(600) NOT NULL,
    reference_type  varchar(40),
    reference_id    varchar(80),
    retry_count     integer NOT NULL DEFAULT 0,
    next_retry_at   timestamptz,
    resolution_status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (resolution_status IN ('OPEN','RETRYING','RESOLVED','DEAD_LETTER')),
    operator_notes  varchar(600),
    resolved_by     uuid REFERENCES users(id),
    resolved_at     timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_integration_errors_status ON integration_error_logs (company_id, resolution_status, created_at DESC);
CREATE INDEX idx_integration_errors_channel ON integration_error_logs (channel_id, created_at DESC);

-- --------------------------------------------------- channel_reconciliation_logs
CREATE TABLE channel_reconciliation_logs (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    channel_id    uuid NOT NULL REFERENCES sales_channels(id),
    kind          varchar(20) NOT NULL CHECK (kind IN ('INVENTORY','ORDER','PAYMENT')),
    variant_id    uuid REFERENCES product_variants(id),
    external_ref  varchar(120),
    expected_value numeric(19,4),
    external_value numeric(19,4),
    discrepancy   numeric(19,4),
    notes         varchar(500),
    reconciled_at timestamptz NOT NULL DEFAULT now(),
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_reconciliation_channel ON channel_reconciliation_logs (channel_id, reconciled_at DESC);
