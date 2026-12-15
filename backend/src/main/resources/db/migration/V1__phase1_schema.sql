-- =============================================================================
-- M COLLECTION ERP — Phase 1 schema
-- V1__phase1_schema.sql
-- PostgreSQL 17.x, UUID primary keys, NUMERIC(19,4) money, TIMESTAMPTZ.
-- Conventions:
--   * id            uuid PK default gen_random_uuid()
--   * created_at    timestamptz NOT NULL DEFAULT now()
--   * updated_at    timestamptz NOT NULL DEFAULT now() (auto-touch trigger)
--   * version       bigint  optimistic-lock column on user-editable aggregates
--   * status        varchar + CHECK constraint (evolvable without DDL types)
--   * money         NUMERIC(19,4)
--   * company_id    present on business master data (single company seeded in
--                   V2; keeps multi-legal-entity growth open without redesign)
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Shared helper functions
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION touch_updated_at() RETURNS trigger AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- =============================================================================
-- IDENTITY
-- =============================================================================

CREATE TABLE companies (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code            varchar(20)  NOT NULL,
    name            varchar(160) NOT NULL,
    legal_name      varchar(200),
    logo_storage_key varchar(500),
    email           varchar(160),
    phone           varchar(32),
    address_line1   varchar(200),
    address_line2   varchar(200),
    city            varchar(80),
    state           varchar(80),
    postal_code     varchar(16),
    country_code    char(2)      NOT NULL DEFAULT 'IN',
    currency        char(3)      NOT NULL DEFAULT 'INR',
    timezone        varchar(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    fy_start_month  smallint     NOT NULL DEFAULT 4 CHECK (fy_start_month BETWEEN 1 AND 12),
    doc_numbering   jsonb        NOT NULL DEFAULT '{}',
    is_active       boolean      NOT NULL DEFAULT true,
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_companies_code UNIQUE (code)
);
COMMENT ON TABLE companies IS
    'Company configuration. Phase 1: one legal entity (M Collection). GST/tax config lands in the dedicated GST phase.';
COMMENT ON COLUMN companies.doc_numbering IS
    'Default document numbering configuration (per-document prefixes/sequences), consumed by Phase 2+ modules.';

CREATE TABLE users (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id            uuid REFERENCES companies(id),
    email                 varchar(255) NOT NULL CHECK (email <> ''),
    password_hash         varchar(255) NOT NULL,
    password_algo         varchar(20)  NOT NULL DEFAULT 'argon2id',
    full_name             varchar(120) NOT NULL,
    phone                 varchar(24),
    is_active             boolean      NOT NULL DEFAULT true,
    is_super_admin        boolean      NOT NULL DEFAULT false,
    must_change_password  boolean      NOT NULL DEFAULT false,
    mfa_enabled           boolean      NOT NULL DEFAULT false,
    mfa_secret_encrypted  varchar(500),
    failed_login_attempts integer      NOT NULL DEFAULT 0,
    locked_until          timestamptz,
    last_login_at         timestamptz,
    activated_at          timestamptz,
    deactivated_at        timestamptz,
    version               bigint       NOT NULL DEFAULT 0,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));
COMMENT ON TABLE users IS 'Login identities. Never stores plaintext passwords; hash + algorithm stored. Deactivation is preferred over deletion to protect audit integrity.';

CREATE TABLE roles (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code        varchar(50)  NOT NULL,
    name        varchar(80)  NOT NULL,
    description varchar(300),
    is_system   boolean      NOT NULL DEFAULT false,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_roles_code UNIQUE (code)
);
COMMENT ON TABLE roles IS 'RBAC roles. Data-driven (not hardcoded); seeded roles are is_system and cannot be deleted from the API.';

CREATE TABLE permissions (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code        varchar(80)  NOT NULL,
    module      varchar(40)  NOT NULL,
    description varchar(300),
    is_system   boolean      NOT NULL DEFAULT true,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_permissions_code UNIQUE (code)
);
COMMENT ON TABLE permissions IS 'Atomic authorization grants, e.g. PRODUCT_CREATE, PRICING_COST_VIEW. Server-side enforcement only.';

CREATE TABLE user_roles (
    user_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id    uuid NOT NULL REFERENCES roles(id),
    granted_by uuid REFERENCES users(id),
    granted_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE role_permissions (
    role_id       uuid NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id uuid NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE user_sessions (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   char(64)  NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL,
    last_seen_at timestamptz NOT NULL DEFAULT now(),
    revoked_at   timestamptz,
    ip_address   inet,
    user_agent   varchar(300),
    CONSTRAINT uq_user_sessions_token_hash UNIQUE (token_hash),
    CONSTRAINT ck_user_sessions_expiry CHECK (expires_at > created_at)
);
CREATE INDEX ix_user_sessions_user ON user_sessions (user_id);
CREATE INDEX ix_user_sessions_expires ON user_sessions (expires_at);
COMMENT ON TABLE user_sessions IS 'Server-side sessions; only SHA-256 token hashes are stored. Expiry + explicit revocation support logout/lockout.';

CREATE TABLE password_reset_tokens (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   char(64)  NOT NULL,
    purpose      varchar(24) NOT NULL DEFAULT 'PASSWORD_RESET',
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL,
    used_at      timestamptz,
    requested_ip inet,
    CONSTRAINT uq_password_reset_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX ix_password_reset_tokens_user ON password_reset_tokens (user_id);
COMMENT ON TABLE password_reset_tokens IS 'Single-use, time-limited reset tokens; only hashes stored. Delivery channel wiring (email) is environment-specific.';

-- =============================================================================
-- MASTER DATA
-- =============================================================================

CREATE TABLE categories (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id uuid NOT NULL REFERENCES companies(id),
    parent_id  uuid REFERENCES categories(id),
    code       varchar(40)  NOT NULL,
    name       varchar(120) NOT NULL,
    type       varchar(20)  CHECK (type IN ('SHOES','CLOTHING','GENERAL')),
    path       varchar(500) NOT NULL DEFAULT '',
    depth      smallint     NOT NULL DEFAULT 0 CHECK (depth >= 0),
    status     varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','ARCHIVED')),
    sort_order integer      NOT NULL DEFAULT 0,
    version    bigint       NOT NULL DEFAULT 0,
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_categories_code ON categories (company_id, lower(code));
CREATE INDEX ix_categories_parent ON categories (parent_id);
CREATE INDEX ix_categories_status ON categories (status);
CREATE INDEX ix_categories_name ON categories (lower(name));
COMMENT ON TABLE categories IS 'Category hierarchy (parent/child via parent_id + materialized path). type supports SHOES/CLOTHING per Phase 1; new product types need no schema change.';

CREATE TABLE brands (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    code             varchar(40),
    name             varchar(120) NOT NULL,
    logo_storage_key varchar(500),
    website          varchar(200),
    status           varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','ARCHIVED')),
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_brands_name ON brands (company_id, lower(name));
CREATE INDEX ix_brands_status ON brands (status);
COMMENT ON TABLE brands IS 'Brand master with optional logo (storage key, not binary).';

CREATE TABLE attribute_definitions (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    code                varchar(60)  NOT NULL,
    name                varchar(120) NOT NULL,
    data_type           varchar(20)  NOT NULL CHECK (data_type IN
        ('TEXT','NUMBER','BOOLEAN','SELECT','MULTI_SELECT','COLOR','SIZE','DATE')),
    level               varchar(10)  NOT NULL DEFAULT 'PRODUCT' CHECK (level IN ('PRODUCT','VARIANT')),
    unit                varchar(20),
    is_variant_dimension boolean     NOT NULL DEFAULT false,
    is_system           boolean      NOT NULL DEFAULT false,
    status              varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','ARCHIVED')),
    version             bigint       NOT NULL DEFAULT 0,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_attribute_definitions_code ON attribute_definitions (company_id, lower(code));
COMMENT ON TABLE attribute_definitions IS
    'Dynamic attribute engine: definitions are data rows. Adding a category or product type never requires schema redesign.';

CREATE TABLE attribute_options (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    attribute_id uuid NOT NULL REFERENCES attribute_definitions(id) ON DELETE CASCADE,
    value        varchar(80)  NOT NULL,
    label        varchar(120) NOT NULL,
    sort_order   integer      NOT NULL DEFAULT 0,
    is_active    boolean      NOT NULL DEFAULT true,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_attribute_options ON attribute_options (attribute_id, lower(value));
COMMENT ON TABLE attribute_options IS 'Allowed values for SELECT/MULTI_SELECT/COLOR/SIZE attributes.';

CREATE TABLE category_attributes (
    category_id  uuid NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    attribute_id uuid NOT NULL REFERENCES attribute_definitions(id),
    is_required  boolean NOT NULL DEFAULT false,
    sort_order   integer NOT NULL DEFAULT 0,
    PRIMARY KEY (category_id, attribute_id)
);
COMMENT ON TABLE category_attributes IS
    'Binding of attributes to categories. Effective attribute set is inherited down the category tree.';

-- =============================================================================
-- PRODUCT
-- =============================================================================

CREATE TABLE products (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    type        varchar(20)  NOT NULL DEFAULT 'GENERAL' CHECK (type IN ('SHOES','CLOTHING','GENERAL')),
    code        varchar(60)  NOT NULL,
    article_no  varchar(60),
    name        varchar(200) NOT NULL,
    description text,
    category_id uuid REFERENCES categories(id),
    brand_id    uuid REFERENCES brands(id),
    origin      varchar(20)  CHECK (origin IN ('CHINA','INDIA')),
    status      varchar(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ACTIVE','ARCHIVED')),
    main_image_id uuid,
    created_by  uuid REFERENCES users(id),
    updated_by  uuid REFERENCES users(id),
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_products_code ON products (company_id, lower(code));
CREATE INDEX ix_products_name ON products (lower(name));
CREATE INDEX ix_products_article ON products (article_no);
CREATE INDEX ix_products_category ON products (category_id);
CREATE INDEX ix_products_brand ON products (brand_id);
CREATE INDEX ix_products_status_type ON products (company_id, status, type);
COMMENT ON TABLE products IS
    'Product master. A product is a catalogue item, NOT a sellable unit; sellable identities are product_variants. Gender/material/fit etc. are dynamic attributes, not columns.';
COMMENT ON COLUMN products.origin IS 'Product-level default origin (CHINA/INDIA); variants may override where stock identity differs.';

CREATE TABLE product_variants (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id    uuid NOT NULL REFERENCES products(id),
    sku           varchar(40),
    size_system   varchar(20),
    size_value    varchar(40),
    color_name    varchar(60),
    packaging     varchar(20)  CHECK (packaging IN ('BOX','WITHOUT_BOX')),
    origin        varchar(20)  CHECK (origin IN ('CHINA','INDIA')),
    selling_price numeric(19,4) CHECK (selling_price IS NULL OR selling_price >= 0),
    currency      char(3)      NOT NULL DEFAULT 'INR',
    status        varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_product_variants_sku ON product_variants (sku) WHERE sku IS NOT NULL;
CREATE UNIQUE INDEX uq_product_variants_dimensions ON product_variants
    (product_id, coalesce(size_system,''), coalesce(size_value,''), coalesce(color_name,''), coalesce(packaging,''));
CREATE INDEX ix_product_variants_product ON product_variants (product_id);
CREATE INDEX ix_product_variants_size ON product_variants (size_system, size_value);
CREATE INDEX ix_product_variants_status ON product_variants (status);
COMMENT ON TABLE product_variants IS
    'Independently sellable stock identity: own SKU, barcode, size, price and cost state. Warehouse/rack location is intentionally excluded (Phase 2) and must never enter the SKU.';
COMMENT ON COLUMN product_variants.sku IS
    'Nullable until generation (explicit action) — uniqueness enforced by partial index; app forbids activating a variant without SKU.';

CREATE TABLE product_attribute_values (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id   uuid NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    attribute_id uuid NOT NULL REFERENCES attribute_definitions(id),
    value_text   text,
    value_number numeric(19,4),
    value_bool   boolean,
    value_date   date,
    option_id    uuid REFERENCES attribute_options(id),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_pav_one_value CHECK (num_nonnulls(value_text, value_number, value_bool, value_date, option_id) = 1)
);
CREATE UNIQUE INDEX uq_pav_product_attribute ON product_attribute_values (product_id, attribute_id);
CREATE INDEX ix_pav_attribute ON product_attribute_values (attribute_id);
CREATE INDEX ix_pav_option ON product_attribute_values (option_id);

CREATE TABLE variant_attribute_values (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    variant_id   uuid NOT NULL REFERENCES product_variants(id) ON DELETE CASCADE,
    attribute_id uuid NOT NULL REFERENCES attribute_definitions(id),
    value_text   text,
    value_number numeric(19,4),
    value_bool   boolean,
    value_date   date,
    option_id    uuid REFERENCES attribute_options(id),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_vav_one_value CHECK (num_nonnulls(value_text, value_number, value_bool, value_date, option_id) = 1)
);
CREATE UNIQUE INDEX uq_vav_variant_attribute ON variant_attribute_values (variant_id, attribute_id);
CREATE INDEX ix_vav_attribute ON variant_attribute_values (attribute_id);
CREATE INDEX ix_vav_option ON variant_attribute_values (option_id);

CREATE TABLE sku_sequences (
    pattern_key varchar(120) PRIMARY KEY,
    next_value  bigint      NOT NULL DEFAULT 1 CHECK (next_value >= 1),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE sku_sequences IS
    'Concurrency-safe per-pattern counters; rows are SELECT ... FOR UPDATE inside the generation transaction. Sequence values live in the DB, never in the frontend.';

CREATE TABLE barcode_registry (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    variant_id   uuid NOT NULL REFERENCES product_variants(id),
    code         varchar(120) NOT NULL,
    symbology    varchar(20)  NOT NULL CHECK (symbology IN ('CODE128','QR')),
    is_primary   boolean      NOT NULL DEFAULT false,
    is_active    boolean      NOT NULL DEFAULT true,
    generated_by uuid REFERENCES users(id),
    generated_at timestamptz  NOT NULL DEFAULT now(),
    retired_at   timestamptz,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_barcode_registry_code ON barcode_registry (code);
CREATE UNIQUE INDEX uq_barcode_primary_per_variant ON barcode_registry (variant_id) WHERE is_primary AND is_active;
CREATE INDEX ix_barcode_variant ON barcode_registry (variant_id);
COMMENT ON TABLE barcode_registry IS
    'Variant barcode registry (append-only history). Exactly one active primary barcode per variant; QR codes encode the public lookup HTTPS URL.';

CREATE TABLE product_media (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id        uuid NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    variant_id        uuid REFERENCES product_variants(id),
    storage_key       varchar(500) NOT NULL,
    original_file_name varchar(255) NOT NULL,
    mime_type         varchar(100) NOT NULL,
    size_bytes        bigint       NOT NULL CHECK (size_bytes > 0),
    sha256            char(64)     NOT NULL,
    sort_order        integer      NOT NULL DEFAULT 0,
    is_main           boolean      NOT NULL DEFAULT false,
    uploaded_by       uuid REFERENCES users(id),
    created_at        timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_product_media_main ON product_media (product_id) WHERE is_main;
CREATE INDEX ix_product_media_product ON product_media (product_id, sort_order);

ALTER TABLE products ADD CONSTRAINT fk_products_main_image
    FOREIGN KEY (main_image_id) REFERENCES product_media(id);

-- =============================================================================
-- PRICING & COST (perpetual moving weighted average — postings land in Phase 3)
-- =============================================================================

CREATE TABLE variant_price_history (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    variant_id uuid NOT NULL REFERENCES product_variants(id),
    old_price  numeric(19,4),
    new_price  numeric(19,4) NOT NULL,
    currency   char(3)       NOT NULL DEFAULT 'INR',
    reason     varchar(300),
    changed_by uuid REFERENCES users(id),
    changed_at timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX ix_price_history_variant ON variant_price_history (variant_id, changed_at DESC);
COMMENT ON TABLE variant_price_history IS 'Full selling-price history per variant; current price lives on the variant row.';

CREATE TABLE variant_cost_state (
    variant_id           uuid PRIMARY KEY REFERENCES product_variants(id),
    currency             char(3)      NOT NULL DEFAULT 'INR',
    avg_cost             numeric(19,4) NOT NULL DEFAULT 0 CHECK (avg_cost >= 0),
    last_cost            numeric(19,4) NOT NULL DEFAULT 0 CHECK (last_cost >= 0),
    total_received_qty   numeric(19,4) NOT NULL DEFAULT 0 CHECK (total_received_qty >= 0),
    total_received_value numeric(19,4) NOT NULL DEFAULT 0 CHECK (total_received_value >= 0),
    updated_at           timestamptz   NOT NULL DEFAULT now()
);
COMMENT ON TABLE variant_cost_state IS
    'Moving weighted-average cost state per variant. Postings arrive with Phase 3 purchase receipts; never rewrite history silently.';

CREATE TABLE cost_transactions (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    tx_type        varchar(30)  NOT NULL CHECK (tx_type IN ('PURCHASE_RECEIPT','SALE_CONSUMPTION','COST_ADJUSTMENT')),
    qty            numeric(19,4) NOT NULL,
    unit_cost      numeric(19,4) NOT NULL,
    total_cost     numeric(19,4) NOT NULL,
    currency       char(3)       NOT NULL DEFAULT 'INR',
    reference_type varchar(40),
    reference_id   uuid,
    posted_by      uuid REFERENCES users(id),
    posted_at      timestamptz   NOT NULL DEFAULT now(),
    correlation_id varchar(64)
);
CREATE INDEX ix_cost_tx_variant ON cost_transactions (variant_id, posted_at DESC);
COMMENT ON TABLE cost_transactions IS
    'Immutable ledger of cost movements (WAC engine, Phase 3). Created in Phase 1 so later postings never need schema rework.';

-- =============================================================================
-- AUDIT & PLATFORM
-- =============================================================================

CREATE TABLE audit_logs (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at    timestamptz  NOT NULL DEFAULT now(),
    actor_user_id  uuid REFERENCES users(id),
    actor_username varchar(120),
    action         varchar(60)  NOT NULL,
    entity_type    varchar(60)  NOT NULL,
    entity_id      varchar(64),
    correlation_id varchar(64),
    ip_address     inet,
    user_agent     varchar(300),
    details        jsonb        NOT NULL DEFAULT '{}'
);
CREATE INDEX ix_audit_occurred ON audit_logs (occurred_at DESC);
CREATE INDEX ix_audit_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX ix_audit_actor ON audit_logs (actor_user_id);
CREATE INDEX ix_audit_correlation ON audit_logs (correlation_id);
COMMENT ON TABLE audit_logs IS
    'Immutable audit trail. Passwords and secrets are never logged. DB trigger blocks UPDATE/DELETE.';

CREATE OR REPLACE FUNCTION audit_logs_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only: % is not permitted', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_immutable
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_immutable();

CREATE TABLE security_events (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    event_type  varchar(40) NOT NULL,
    username    varchar(120),
    user_id     uuid REFERENCES users(id),
    ip_address  inet,
    user_agent  varchar(300),
    details     jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX ix_security_events_time ON security_events (occurred_at DESC);
CREATE INDEX ix_security_events_type ON security_events (event_type);
CREATE INDEX ix_security_events_user ON security_events (user_id);
COMMENT ON TABLE security_events IS 'Authentication/authorization events: logins, lockouts, resets, denials, rate limiting.';

CREATE TABLE system_settings (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    setting_key   varchar(80)  NOT NULL,
    setting_value jsonb        NOT NULL,
    description   varchar(300),
    version       bigint       NOT NULL DEFAULT 0,
    updated_by    uuid REFERENCES users(id),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_system_settings_key UNIQUE (setting_key)
);
COMMENT ON TABLE system_settings IS
    'Administrator-configurable runtime configuration: SKU template, barcode strategy, media limits, public lookup base URL.';

CREATE TABLE idempotency_keys (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    scope           varchar(60)  NOT NULL,
    idem_key        varchar(150) NOT NULL,
    request_hash    varchar(64),
    response_status integer,
    response_body   jsonb,
    created_at      timestamptz NOT NULL DEFAULT now(),
    expires_at      timestamptz NOT NULL DEFAULT now() + interval '24 hours',
    CONSTRAINT uq_idempotency_scope_key UNIQUE (scope, idem_key)
);
COMMENT ON TABLE idempotency_keys IS 'Protects duplicate-submission-prone POSTs (variant creation, SKU/barcode generation, import commit) via Idempotency-Key header.';

CREATE TABLE import_jobs (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    job_type      varchar(10)  NOT NULL CHECK (job_type IN ('IMPORT','EXPORT')),
    entity_type   varchar(30)  NOT NULL DEFAULT 'PRODUCTS',
    status        varchar(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','VALIDATING','AWAITING_REVIEW','COMMITTED','FAILED','CANCELLED','COMPLETED')),
    file_name     varchar(255),
    storage_key   varchar(500),
    total_rows    integer NOT NULL DEFAULT 0,
    valid_rows    integer NOT NULL DEFAULT 0,
    error_rows    integer NOT NULL DEFAULT 0,
    error_summary text,
    created_by    uuid REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    committed_at  timestamptz
);
CREATE INDEX ix_import_jobs_status ON import_jobs (status, created_at DESC);
CREATE INDEX ix_import_jobs_creator ON import_jobs (created_by);

CREATE TABLE import_job_rows (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id         uuid NOT NULL REFERENCES import_jobs(id) ON DELETE CASCADE,
    row_number     integer NOT NULL,
    raw_data       jsonb   NOT NULL DEFAULT '{}',
    status         varchar(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','VALID','ERROR')),
    error_messages text,
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_import_job_rows ON import_job_rows (job_id, row_number);
COMMENT ON TABLE import_jobs IS
    'CSV import/export batches with row-level validation report; import commits are explicit and transactional per job.';

-- =============================================================================
-- Auto-touch updated_at on all mutable tables
-- =============================================================================
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'companies','users','roles','categories','brands','attribute_definitions',
        'products','product_variants','product_attribute_values','variant_attribute_values',
        'system_settings'
    ] LOOP
        EXECUTE format('CREATE TRIGGER trg_touch_%s_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION touch_updated_at()', t, t);
    END LOOP;
END $$;
