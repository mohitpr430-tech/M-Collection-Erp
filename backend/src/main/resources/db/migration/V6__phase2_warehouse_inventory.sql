-- ============================================================================
-- M COLLECTION ERP — V6: Phase 2 Warehouse & Inventory schema
-- Additive only: no Phase 1 table is altered. Stock ledger is immutable
-- (DB trigger). Balances are transactional projections of the ledger.
-- ============================================================================

-- ---------------------------------------------------------------- warehouses
CREATE TABLE warehouses (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    code          varchar(20)  NOT NULL,
    name          varchar(120) NOT NULL,
    address_line1 varchar(160),
    address_line2 varchar(160),
    city          varchar(80),
    state         varchar(80),
    postal_code   varchar(12),
    status        varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    version       bigint       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_warehouses_code ON warehouses (company_id, upper(code));
COMMENT ON TABLE warehouses IS
    'Physical warehouses. Initial seed: WH01 M Collection Main Warehouse. Multiple warehouses supported without redesign.';

-- -------------------------------------------------------- warehouse_locations
-- Hierarchy: warehouse (root) -> zone -> rack -> shelf -> bin (future).
-- Location is NEVER a property of a product variant or SKU.
CREATE TABLE warehouse_locations (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    warehouse_id  uuid NOT NULL REFERENCES warehouses(id),
    parent_id     uuid REFERENCES warehouse_locations(id),
    code          varchar(40)  NOT NULL,
    name          varchar(120) NOT NULL,
    location_type varchar(20)  NOT NULL CHECK (location_type IN ('WAREHOUSE','ZONE','RACK','SHELF','BIN')),
    status        varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','BLOCKED','MAINTENANCE')),
    -- capacity applies to storage locations (shelf/bin); NULL elsewhere
    capacity_qty  numeric(12,2) CHECK (capacity_qty IS NULL OR capacity_qty > 0),
    capacity_unit varchar(20)  NOT NULL DEFAULT 'PAIR' CHECK (capacity_unit IN ('PAIR','BOX','PIECE')),
    sort_order    integer      NOT NULL DEFAULT 0,
    notes         varchar(400),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    version       bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_loc_type_parent CHECK (
        (location_type = 'WAREHOUSE' AND parent_id IS NULL)
        OR (location_type <> 'WAREHOUSE' AND parent_id IS NOT NULL)
    ),
    CONSTRAINT ck_loc_capacity_by_type CHECK (
        (location_type IN ('SHELF','BIN')) OR capacity_qty IS NULL
    )
);
CREATE UNIQUE INDEX uq_wh_locations_code ON warehouse_locations (warehouse_id, upper(code));
CREATE INDEX idx_wh_locations_parent ON warehouse_locations (parent_id);
CREATE INDEX idx_wh_locations_wh_type ON warehouse_locations (warehouse_id, location_type, status);
COMMENT ON TABLE warehouse_locations IS
    'Hierarchical storage locations. Rack creation seeds N shelves (default 4). Shelf capacity is pair-equivalents; consumption differs by packaging via location_capacity_rules.';

-- ----------------------------------------------------- location_capacity_rules
-- How much shelf space one unit consumes, per packaging type. Without-box
-- shoes ≈ 1.0 pair-equivalent; boxed ≈ 1.5 (owner-configurable per shelf).
CREATE TABLE location_capacity_rules (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    location_id    uuid NOT NULL REFERENCES warehouse_locations(id),
    packaging      varchar(20) NOT NULL CHECK (packaging IN ('DEFAULT','BOX','WITHOUT_BOX')),
    units_per_item numeric(10,2) NOT NULL CHECK (units_per_item > 0),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_loc_cap_rules UNIQUE (location_id, packaging)
);
COMMENT ON TABLE location_capacity_rules IS
    'Configurable capacity consumption per packaging type. FALLBACK chain: explicit BOX/WITHOUT_BOX rule -> DEFAULT rule -> 1.0.';

-- --------------------------------------------------------------- doc_sequences
-- Document numbering (movement/adjustment/count numbers). Same
-- SELECT ... FOR UPDATE discipline as sku_sequences.
CREATE TABLE doc_sequences (
    pattern_key varchar(80) PRIMARY KEY,
    last_value  bigint      NOT NULL DEFAULT 0,
    version     bigint      NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE doc_sequences IS
    'Concurrency-safe document number counters: key like MC.MV / MC.OS / MC.ADJ / MC.CNT.';

-- ---------------------------------------------------------- inventory_movements
-- Posted movement documents. Every quantity change references one.
CREATE TABLE inventory_movements (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    movement_no    varchar(40) NOT NULL,
    movement_type  varchar(30) NOT NULL CHECK (movement_type IN (
                       'OPENING_STOCK','STOCK_RECEIPT','INTERNAL_TRANSFER','STOCK_ADJUSTMENT',
                       'STOCK_COUNT_VARIANCE','DAMAGE','QUARANTINE','RELEASE_QUARANTINE',
                       'RETURN_TO_STOCK','RESERVATION','RESERVATION_RELEASE','ISSUE','REVERSAL')),
    status         varchar(20) NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED','REVERSED')),
    warehouse_id   uuid NOT NULL REFERENCES warehouses(id),
    from_location_id uuid REFERENCES warehouse_locations(id),
    to_location_id   uuid REFERENCES warehouse_locations(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    stock_status   varchar(20) NOT NULL DEFAULT 'SELLABLE' CHECK (stock_status IN ('SELLABLE','DAMAGED','QUARANTINED','BLOCKED')),
    quantity       numeric(14,2) NOT NULL CHECK (quantity > 0),
    reason         varchar(400),
    reference_no   varchar(60),
    import_job_id  uuid REFERENCES import_jobs(id),
    reversal_of    uuid REFERENCES inventory_movements(id),
    posted_by      uuid REFERENCES users(id),
    posted_at      timestamptz NOT NULL DEFAULT now(),
    correlation_id varchar(40),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_movements_no ON inventory_movements (company_id, movement_no);
CREATE INDEX idx_movements_variant ON inventory_movements (variant_id, posted_at DESC);
CREATE INDEX idx_movements_wh_time ON inventory_movements (warehouse_id, posted_at DESC);
COMMENT ON TABLE inventory_movements IS
    'Posted stock movement documents (opening, transfer, adjustment, count variance, reversals). Never edited after posting; corrections via REVERSAL.';

-- ------------------------------------------------------------------ stock_ledger
-- Accounting-style movement history. APPEND-ONLY (trigger below).
CREATE TABLE stock_ledger (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    movement_id      uuid REFERENCES inventory_movements(id),
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    warehouse_id     uuid NOT NULL REFERENCES warehouses(id),
    from_location_id uuid REFERENCES warehouse_locations(id),
    to_location_id   uuid REFERENCES warehouse_locations(id),
    stock_status     varchar(20) NOT NULL DEFAULT 'SELLABLE' CHECK (stock_status IN ('SELLABLE','DAMAGED','QUARANTINED','BLOCKED')),
    quantity_delta   numeric(14,2) NOT NULL,           -- signed: +in / -out
    movement_type    varchar(30) NOT NULL,
    reference_no     varchar(60),
    reason           varchar(400),
    user_id          uuid REFERENCES users(id),
    correlation_id   varchar(40),
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_ledger_delta_nonzero CHECK (quantity_delta <> 0),
    -- sign-based attribution: an inflow must name its destination, an outflow its source
    CONSTRAINT ck_ledger_location_by_sign CHECK (
        (quantity_delta > 0 AND to_location_id IS NOT NULL)
        OR (quantity_delta < 0 AND from_location_id IS NOT NULL)
    )
);
CREATE INDEX idx_ledger_variant_time ON stock_ledger (variant_id, created_at DESC);
CREATE INDEX idx_ledger_to_location  ON stock_ledger (to_location_id, created_at DESC);
CREATE INDEX idx_ledger_from_location ON stock_ledger (from_location_id, created_at DESC);
CREATE INDEX idx_ledger_movement ON stock_ledger (movement_id);
CREATE INDEX idx_ledger_time ON stock_ledger (created_at);

CREATE OR REPLACE FUNCTION stock_ledger_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_ledger is append-only: % is not permitted', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_ledger_immutable
    BEFORE UPDATE OR DELETE ON stock_ledger
    FOR EACH ROW EXECUTE FUNCTION stock_ledger_immutable();
COMMENT ON TABLE stock_ledger IS
    'Authoritative, immutable movement history. Balances are projections reconciled against SUM(quantity_delta) per variant/location/status.';

-- ---------------------------------------------------------------- stock_balances
-- One row per (variant, location, stock_status). SELLABLE rows carry
-- reserved_qty; available = on_hand - reserved. Non-sellable rows are never
-- counted as available. Maintained ONLY by the posting service (never direct).
CREATE TABLE stock_balances (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    warehouse_id uuid NOT NULL REFERENCES warehouses(id),
    location_id  uuid NOT NULL REFERENCES warehouse_locations(id),
    variant_id   uuid NOT NULL REFERENCES product_variants(id),
    stock_status varchar(20) NOT NULL DEFAULT 'SELLABLE' CHECK (stock_status IN ('SELLABLE','DAMAGED','QUARANTINED','BLOCKED')),
    on_hand_qty  numeric(14,2) NOT NULL DEFAULT 0 CHECK (on_hand_qty >= 0),
    reserved_qty numeric(14,2) NOT NULL DEFAULT 0 CHECK (reserved_qty >= 0 AND reserved_qty <= on_hand_qty),
    version      bigint      NOT NULL DEFAULT 0,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_stock_balances UNIQUE (variant_id, location_id, stock_status)
);
CREATE INDEX idx_balances_variant ON stock_balances (variant_id);
CREATE INDEX idx_balances_location ON stock_balances (location_id, stock_status);
CREATE INDEX idx_balances_wh_variant ON stock_balances (warehouse_id, variant_id);
COMMENT ON TABLE stock_balances IS
    'Transactional projection of stock_ledger. Written exclusively inside posting transactions with row locks (version = optimistic guard).';

-- -------------------------------------------------------- inventory_adjustments
CREATE TABLE inventory_adjustments (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    adjustment_no  varchar(40) NOT NULL,
    warehouse_id   uuid NOT NULL REFERENCES warehouses(id),
    status         varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','REJECTED','POSTED','REVERSED')),
    reason_code    varchar(30) NOT NULL CHECK (reason_code IN (
                       'PHYSICAL_MISMATCH','DAMAGE','MISSING_STOCK','FOUND_STOCK','INCORRECT_ENTRY','OTHER')),
    reason_note    varchar(400) NOT NULL,
    requires_approval boolean NOT NULL DEFAULT true,
    created_by     uuid NOT NULL REFERENCES users(id),
    submitted_by   uuid REFERENCES users(id),
    submitted_at   timestamptz,
    approved_by    uuid REFERENCES users(id),
    approved_at    timestamptz,
    rejection_reason varchar(400),
    posted_movement_id uuid REFERENCES inventory_movements(id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    version        bigint      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_adjustment_no ON inventory_adjustments (company_id, adjustment_no);
CREATE INDEX idx_adjustments_status ON inventory_adjustments (company_id, status, created_at DESC);

CREATE TABLE inventory_adjustment_lines (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    adjustment_id uuid NOT NULL REFERENCES inventory_adjustments(id),
    variant_id    uuid NOT NULL REFERENCES product_variants(id),
    location_id   uuid NOT NULL REFERENCES warehouse_locations(id),
    stock_status  varchar(20) NOT NULL DEFAULT 'SELLABLE' CHECK (stock_status IN ('SELLABLE','DAMAGED','QUARANTINED','BLOCKED')),
    current_qty   numeric(14,2) NOT NULL CHECK (current_qty >= 0),
    new_qty       numeric(14,2) NOT NULL CHECK (new_qty >= 0),
    delta_qty     numeric(14,2) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_adjustment_lines UNIQUE (adjustment_id, variant_id, location_id, stock_status),
    CONSTRAINT ck_adjustment_delta CHECK (delta_qty = new_qty - current_qty)
);
COMMENT ON TABLE inventory_adjustments IS
    'Controlled stock adjustments with before/after quantities, configurable approval and submitter≠approver policy.';

-- ---------------------------------------------------------- stock count system
CREATE TABLE stock_count_sessions (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    count_no          varchar(40) NOT NULL,
    warehouse_id      uuid NOT NULL REFERENCES warehouses(id),
    location_id       uuid REFERENCES warehouse_locations(id),
    scope             varchar(20) NOT NULL CHECK (scope IN ('FULL','LOCATION','VARIANT_LIST')),
    status            varchar(20) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS','SUBMITTED','APPROVED','POSTED','CANCELLED')),
    note              varchar(400),
    created_by        uuid NOT NULL REFERENCES users(id),
    submitted_by      uuid REFERENCES users(id),
    submitted_at      timestamptz,
    approved_by       uuid REFERENCES users(id),
    approved_at       timestamptz,
    posted_movement_id uuid REFERENCES inventory_movements(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_count_no ON stock_count_sessions (company_id, count_no);
CREATE INDEX idx_counts_status ON stock_count_sessions (company_id, status, created_at DESC);

CREATE TABLE stock_count_lines (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id  uuid NOT NULL REFERENCES stock_count_sessions(id),
    variant_id  uuid NOT NULL REFERENCES product_variants(id),
    location_id uuid NOT NULL REFERENCES warehouse_locations(id),
    stock_status varchar(20) NOT NULL DEFAULT 'SELLABLE' CHECK (stock_status IN ('SELLABLE','DAMAGED','QUARANTINED','BLOCKED')),
    system_qty  numeric(14,2) NOT NULL CHECK (system_qty >= 0),
    counted_qty numeric(14,2) CHECK (counted_qty IS NULL OR counted_qty >= 0),
    variance_qty numeric(14,2),
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_count_lines UNIQUE (session_id, variant_id, location_id, stock_status)
);
COMMENT ON TABLE stock_count_sessions IS
    'Physical/cycle counts. Saving a count NEVER changes inventory; only APPROVED + POSTED sessions post a STOCK_COUNT_VARIANCE movement.';

-- ------------------------------------------------------- inventory_reservations
CREATE TABLE inventory_reservations (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    variant_id        uuid NOT NULL REFERENCES product_variants(id),
    warehouse_id      uuid NOT NULL REFERENCES warehouses(id),
    location_id       uuid REFERENCES warehouse_locations(id),  -- where the reservation is held (auto-picked if absent)
    quantity          numeric(14,2) NOT NULL CHECK (quantity > 0),
    source            varchar(20) NOT NULL CHECK (source IN ('MANUAL','POS','WHOLESALE','WEBSITE')),
    reference_order_id varchar(60),
    status            varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','RELEASED','EXPIRED','CONSUMED')),
    expires_at        timestamptz,
    created_by        uuid REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    released_at       timestamptz,
    release_reason    varchar(200),
    version           bigint      NOT NULL DEFAULT 0,
    updated_at        timestamptz NOT NULL DEFAULT now()
);
-- idempotency: one active reservation per (source, order reference)
CREATE UNIQUE INDEX uq_reservation_ref ON inventory_reservations (company_id, source, reference_order_id)
    WHERE reference_order_id IS NOT NULL AND status = 'ACTIVE';
CREATE INDEX idx_reservations_variant ON inventory_reservations (variant_id, status);
COMMENT ON TABLE inventory_reservations IS
    'Reservation foundation for future sales channels. Reserve raises reserved_qty (reduces availability) and NEVER reduces on-hand.';

-- -------------------------------------------------------------- stock_thresholds
CREATE TABLE stock_thresholds (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    variant_id            uuid NOT NULL UNIQUE REFERENCES product_variants(id),
    min_qty               numeric(14,2) NOT NULL DEFAULT 0 CHECK (min_qty >= 0),
    reorder_qty           numeric(14,2) NOT NULL DEFAULT 0 CHECK (reorder_qty >= 0),
    preferred_location_id uuid REFERENCES warehouse_locations(id),
    updated_by            uuid REFERENCES users(id),
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    version               bigint      NOT NULL DEFAULT 0
);
COMMENT ON TABLE stock_thresholds IS
    'Low-stock/reorder foundation. Actual purchase orders are Phase 3 — thresholds only classify alerts.';

-- -------------------------------------------------------- barcode_lookup_tokens
-- Opaque, revocable, hashed lookup tokens embedded in QR URLs (Google Lens).
CREATE TABLE barcode_lookup_tokens (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    barcode_id  uuid NOT NULL REFERENCES barcode_registry(id),
    variant_id  uuid NOT NULL REFERENCES product_variants(id),
    token_hash  char(64) NOT NULL UNIQUE,          -- SHA-256 hex, used for lookup resolution & logs
    token_raw   varchar(64) NOT NULL,              -- the value embedded in the QR label (needed to re-render labels)
    token_hint  varchar(12) NOT NULL,              -- first 8 chars for admin display
    status      varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REVOKED')),
    created_by  uuid REFERENCES users(id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    revoked_at  timestamptz
);
CREATE INDEX idx_lookup_tokens_variant ON barcode_lookup_tokens (variant_id);
CREATE INDEX idx_lookup_tokens_barcode ON barcode_lookup_tokens (barcode_id);
COMMENT ON TABLE barcode_lookup_tokens IS
    'QR URLs embed /l/{rawToken}. Lookup resolution and access logs use only the SHA-256 hash; token_raw is stored so the ERP can re-render QR labels after generation. Tokens are non-sequential and revocable.';

-- ---------------------------------------------------- barcode_lookup_access_logs
CREATE TABLE barcode_lookup_access_logs (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    token_hash   char(64),
    barcode_code varchar(120),
    outcome      varchar(20) NOT NULL,               -- FOUND / NOT_FOUND / REVOKED / RATE_LIMITED
    ip_address   varchar(64),
    user_agent   varchar(200),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_lookup_access_time ON barcode_lookup_access_logs (created_at DESC);
COMMENT ON TABLE barcode_lookup_access_logs IS
    'Abuse-protection trail for public lookups. Retention handled by ops (recommended 90 days); no personal data beyond IP/UA.';
