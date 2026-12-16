-- ============================================================================
-- M COLLECTION ERP — V8: Phase 3 procurement schema
-- Suppliers, requisitions, purchase orders, GRN + inspections, landed cost,
-- purchase returns + credit notes, payable foundation, WAC costing.
-- ADDITIVE ONLY: the only existing-object change is a widening of the
-- inventory_movements.movement_type CHECK (adds PURCHASE_RETURN; existing
-- rows stay valid). Reconstruction of the Phase 3 schema from the committed
-- entities + PHASE_3_DATABASE_IMPACT.md.
-- ============================================================================

-- ------------------------------------------------------------------ suppliers
CREATE TABLE suppliers (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    code            varchar(24) NOT NULL,
    name            varchar(200) NOT NULL,
    supplier_type   varchar(20) NOT NULL CHECK (supplier_type IN ('MANUFACTURER','WHOLESALER','DISTRIBUTOR','IMPORTER')),
    origin          varchar(20) NOT NULL CHECK (origin IN ('CHINA','INDIA','OTHER')),
    contact_person  varchar(120),
    mobile          varchar(40),
    whatsapp        varchar(40),
    email           varchar(160),
    address_line    varchar(300),
    city            varchar(100),
    state           varchar(100),
    country         varchar(80) NOT NULL DEFAULT 'INDIA',
    gstin           varchar(20),
    pan             varchar(20),
    payment_terms   varchar(200),
    credit_limit    numeric(19,4) NOT NULL DEFAULT 0 CHECK (credit_limit >= 0),
    opening_balance numeric(19,4) NOT NULL DEFAULT 0,
    notes           text,
    status          varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE','BLOCKED')),
    archived_at     timestamptz,
    created_by      uuid REFERENCES users(id),
    updated_by      uuid REFERENCES users(id),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_suppliers_code ON suppliers (company_id, upper(code));
CREATE INDEX idx_suppliers_status ON suppliers (company_id, status);
COMMENT ON TABLE suppliers IS 'Supplier master. GSTIN/PAN format validated only for INDIA origin (service layer) — foreign tax ids stored unvalidated.';

CREATE TABLE supplier_contacts (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_id uuid NOT NULL REFERENCES suppliers(id),
    name        varchar(120) NOT NULL,
    designation varchar(80),
    mobile      varchar(40),
    whatsapp    varchar(40),
    email       varchar(160),
    is_primary  boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_supplier_contacts_supplier ON supplier_contacts (supplier_id);

CREATE TABLE supplier_addresses (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_id uuid NOT NULL REFERENCES suppliers(id),
    label       varchar(20) NOT NULL CHECK (label IN ('BILLING','SHIPPING','OTHER')),
    address_line varchar(300) NOT NULL,
    city        varchar(100),
    state       varchar(100),
    country     varchar(80) NOT NULL DEFAULT 'INDIA',
    pincode     varchar(20),
    is_default  boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_supplier_addresses_supplier ON supplier_addresses (supplier_id);

CREATE TABLE supplier_documents (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_id uuid NOT NULL REFERENCES suppliers(id),
    doc_type    varchar(30) NOT NULL CHECK (doc_type IN ('GST_CERT','PAN_CARD','AGREEMENT','MSME','OTHER')),
    file_name   varchar(200) NOT NULL,
    mime_type   varchar(120) NOT NULL,
    size_bytes  bigint NOT NULL CHECK (size_bytes > 0),
    sha256      char(64) NOT NULL,
    storage_key varchar(500) NOT NULL,
    uploaded_by uuid REFERENCES users(id),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_supplier_documents_supplier ON supplier_documents (supplier_id);

-- -------------------------------------------------------- purchase requisitions
CREATE TABLE purchase_requisitions (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    requisition_no  varchar(40) NOT NULL,
    status          varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','REJECTED','CONVERTED','CANCELLED')),
    priority        varchar(10) NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
    requested_by    uuid NOT NULL REFERENCES users(id),
    expected_date   date,
    notes           varchar(500),
    submitted_by    uuid REFERENCES users(id),
    submitted_at    timestamptz,
    approved_by     uuid REFERENCES users(id),
    approved_at     timestamptz,
    rejection_reason varchar(400),
    converted_po_id uuid,
    cancelled_reason varchar(400),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_requisitions_no ON purchase_requisitions (company_id, requisition_no);
CREATE INDEX idx_requisitions_status ON purchase_requisitions (company_id, status, created_at DESC);

CREATE TABLE purchase_requisition_lines (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    requisition_id       uuid NOT NULL REFERENCES purchase_requisitions(id),
    product_id           uuid NOT NULL REFERENCES products(id),
    variant_id           uuid NOT NULL REFERENCES product_variants(id),
    requested_qty        numeric(14,2) NOT NULL CHECK (requested_qty > 0),
    preferred_supplier_id uuid REFERENCES suppliers(id),
    expected_unit_price  numeric(19,4) CHECK (expected_unit_price IS NULL OR expected_unit_price >= 0),
    line_notes           varchar(300),
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_requisition_lines_req ON purchase_requisition_lines (requisition_id);

-- --------------------------------------------------------------- purchase orders
CREATE TABLE purchase_orders (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    po_number        varchar(40) NOT NULL,
    supplier_id      uuid NOT NULL REFERENCES suppliers(id),
    warehouse_id     uuid NOT NULL REFERENCES warehouses(id),
    status           varchar(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN (
                       'DRAFT','SUBMITTED','PENDING_APPROVAL','APPROVED','SENT_TO_SUPPLIER','REJECTED',
                       'ON_HOLD','PARTIALLY_RECEIVED','FULLY_RECEIVED','CLOSED','CANCELLED')),
    order_date       date NOT NULL,
    expected_delivery date,
    supplier_ref_no  varchar(80),
    origin           varchar(20),
    currency         char(3) NOT NULL DEFAULT 'INR',
    payment_terms    varchar(200),
    delivery_terms   varchar(200),
    notes            varchar(500),
    subtotal         numeric(19,4) NOT NULL DEFAULT 0 CHECK (subtotal >= 0),
    discount_total   numeric(19,4) NOT NULL DEFAULT 0 CHECK (discount_total >= 0),
    tax_total        numeric(19,4) NOT NULL DEFAULT 0 CHECK (tax_total >= 0),
    grand_total      numeric(19,4) NOT NULL DEFAULT 0 CHECK (grand_total >= 0),
    created_by       uuid NOT NULL REFERENCES users(id),
    submitted_by     uuid REFERENCES users(id),
    submitted_at     timestamptz,
    approved_by      uuid REFERENCES users(id),
    approved_at      timestamptz,
    rejection_reason varchar(400),
    hold_reason      varchar(400),
    cancelled_reason varchar(400),
    cancelled_by     uuid REFERENCES users(id),
    cancelled_at     timestamptz,
    closed_at        timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    version          bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_purchase_orders_no ON purchase_orders (company_id, po_number);
CREATE INDEX idx_purchase_orders_status ON purchase_orders (company_id, status, created_at DESC);
CREATE INDEX idx_purchase_orders_supplier ON purchase_orders (supplier_id);

CREATE TABLE purchase_order_lines (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    po_id            uuid NOT NULL REFERENCES purchase_orders(id),
    line_no          integer NOT NULL,
    product_id       uuid NOT NULL REFERENCES products(id),
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    sku              varchar(64) NOT NULL,
    article          varchar(100),
    size_value       varchar(40),
    origin           varchar(20),
    packaging        varchar(20) NOT NULL,
    unit             varchar(10) NOT NULL,
    ordered_qty      numeric(14,2) NOT NULL CHECK (ordered_qty > 0),
    received_qty     numeric(14,2) NOT NULL DEFAULT 0 CHECK (received_qty >= 0 AND received_qty <= ordered_qty),
    unit_price       numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    discount_percent numeric(9,4) NOT NULL DEFAULT 0 CHECK (discount_percent BETWEEN 0 AND 100),
    tax_rate_percent numeric(9,4) NOT NULL DEFAULT 0 CHECK (tax_rate_percent BETWEEN 0 AND 100),
    line_total       numeric(19,4) NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_po_lines_po ON purchase_order_lines (po_id);
CREATE INDEX idx_po_lines_variant ON purchase_order_lines (variant_id);

CREATE TABLE purchase_order_approvals (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    po_id      uuid NOT NULL REFERENCES purchase_orders(id),
    action     varchar(20) NOT NULL CHECK (action IN ('SUBMIT','APPROVE','REJECT','HOLD','RESUME','SEND','AMEND','CANCEL','CLOSE','PO_LINES_UPDATED')),
    comment    varchar(400),
    actor_id   uuid REFERENCES users(id),
    actor_name varchar(120),
    acted_at   timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_po_approvals_po ON purchase_order_approvals (po_id, acted_at DESC);

-- ------------------------------------------------------------------------- GRN
CREATE TABLE goods_receipts (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    grn_number        varchar(40) NOT NULL,
    po_id             uuid NOT NULL REFERENCES purchase_orders(id),
    supplier_id       uuid NOT NULL REFERENCES suppliers(id),
    warehouse_id      uuid NOT NULL REFERENCES warehouses(id),
    status            varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','POSTED','CANCELLED')),
    receipt_date      date NOT NULL,
    received_by       uuid REFERENCES users(id),
    supplier_challan_no varchar(80),
    transport_ref     varchar(80),
    notes             varchar(500),
    posted_by         uuid REFERENCES users(id),
    posted_at         timestamptz,
    created_by        uuid NOT NULL REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_grn_number ON goods_receipts (company_id, grn_number);
CREATE INDEX idx_grn_status ON goods_receipts (company_id, status, created_at DESC);
CREATE INDEX idx_grn_po ON goods_receipts (po_id);
COMMENT ON TABLE goods_receipts IS 'Receiving only against APPROVED / SENT_TO_SUPPLIER / PARTIALLY_RECEIVED POs (po_id NOT NULL). Posted GRNs are immutable.';

CREATE TABLE goods_receipt_lines (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grn_id                uuid NOT NULL REFERENCES goods_receipts(id),
    po_line_id            uuid NOT NULL REFERENCES purchase_order_lines(id),
    variant_id            uuid NOT NULL REFERENCES product_variants(id),
    sku                   varchar(64) NOT NULL,
    shelf_location_id     uuid NOT NULL REFERENCES warehouse_locations(id),
    ordered_qty           numeric(14,2) NOT NULL DEFAULT 0,
    received_qty          numeric(14,2) NOT NULL CHECK (received_qty > 0),
    accepted_qty          numeric(14,2) NOT NULL DEFAULT 0 CHECK (accepted_qty >= 0),
    damaged_qty           numeric(14,2) NOT NULL DEFAULT 0 CHECK (damaged_qty >= 0),
    rejected_qty          numeric(14,2) NOT NULL DEFAULT 0 CHECK (rejected_qty >= 0),
    quarantine_location_id uuid REFERENCES warehouse_locations(id),
    notes                 varchar(300),
    created_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_grn_lines UNIQUE (grn_id, po_line_id, shelf_location_id),
    CONSTRAINT ck_grn_line_qty CHECK (accepted_qty + damaged_qty + rejected_qty = received_qty)
);
CREATE INDEX idx_grn_lines_grn ON goods_receipt_lines (grn_id);
CREATE INDEX idx_grn_lines_variant ON goods_receipt_lines (variant_id);

CREATE TABLE goods_receipt_inspections (
    id                     uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grn_line_id            uuid NOT NULL REFERENCES goods_receipt_lines(id),
    inspected_by           uuid NOT NULL REFERENCES users(id),
    inspected_at           timestamptz NOT NULL DEFAULT now(),
    accepted_qty           numeric(14,2) NOT NULL CHECK (accepted_qty >= 0),
    damaged_qty            numeric(14,2) NOT NULL DEFAULT 0 CHECK (damaged_qty >= 0),
    rejected_qty           numeric(14,2) NOT NULL DEFAULT 0 CHECK (rejected_qty >= 0),
    quarantine_location_id uuid REFERENCES warehouse_locations(id),
    notes                  varchar(500),
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_grn_inspections_line ON goods_receipt_inspections (grn_line_id);

-- ------------------------------------------------------------- landed cost
CREATE TABLE purchase_charges (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    charge_no       varchar(40) NOT NULL,
    applies_to_po_id uuid NOT NULL REFERENCES purchase_orders(id),
    charge_type     varchar(30) NOT NULL,
    amount          numeric(19,4) NOT NULL CHECK (amount > 0),
    currency        char(3) NOT NULL DEFAULT 'INR',
    invoice_ref     varchar(80),
    charge_date     date NOT NULL,
    allocation_method varchar(20) CHECK (allocation_method IS NULL OR allocation_method IN ('QUANTITY','VALUE','WEIGHT','MANUAL')),
    status          varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ALLOCATED','POSTED','CANCELLED')),
    notes           varchar(500),
    created_by      uuid NOT NULL REFERENCES users(id),
    posted_by       uuid REFERENCES users(id),
    posted_at       timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_charges_no ON purchase_charges (company_id, charge_no);
CREATE INDEX idx_charges_status ON purchase_charges (company_id, status, created_at DESC);
CREATE INDEX idx_charges_po ON purchase_charges (applies_to_po_id);

CREATE TABLE landed_cost_allocations (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    charge_id       uuid NOT NULL REFERENCES purchase_charges(id),
    grn_line_id     uuid NOT NULL REFERENCES goods_receipt_lines(id),
    variant_id      uuid NOT NULL REFERENCES product_variants(id),
    allocated_amount numeric(19,4) NOT NULL CHECK (allocated_amount >= 0),
    method          varchar(20) NOT NULL CHECK (method IN ('QUANTITY','VALUE','WEIGHT','MANUAL')),
    is_manual       boolean NOT NULL DEFAULT false,
    override_reason varchar(400),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_allocations_charge_grnline UNIQUE (charge_id, grn_line_id)
);
CREATE INDEX idx_lc_allocations_charge ON landed_cost_allocations (charge_id);

CREATE TABLE inventory_valuation_adjustments (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    variant_id  uuid NOT NULL REFERENCES product_variants(id),
    charge_id   uuid REFERENCES purchase_charges(id),
    delta_value numeric(19,4) NOT NULL,
    reason      varchar(300) NOT NULL,
    reference_no varchar(60),
    created_by  uuid NOT NULL REFERENCES users(id),
    posted_at   timestamptz NOT NULL DEFAULT now(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_valuation_adjustments_variant ON inventory_valuation_adjustments (variant_id, posted_at DESC);

-- ------------------------------------------------ returns / supplier credit notes
CREATE TABLE purchase_returns (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    return_no    varchar(40) NOT NULL,
    supplier_id  uuid NOT NULL REFERENCES suppliers(id),
    grn_id       uuid NOT NULL REFERENCES goods_receipts(id),
    status       varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','POSTED','CANCELLED')),
    reason_code  varchar(30) NOT NULL,
    reason_note  varchar(500),
    requested_by uuid NOT NULL REFERENCES users(id),
    approved_by  uuid REFERENCES users(id),
    approved_at  timestamptz,
    posted_by    uuid REFERENCES users(id),
    posted_at    timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    version      bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_purchase_returns_no ON purchase_returns (company_id, return_no);
CREATE INDEX idx_purchase_returns_status ON purchase_returns (company_id, status, created_at DESC);
CREATE INDEX idx_purchase_returns_grn ON purchase_returns (grn_id);

CREATE TABLE purchase_return_lines (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    return_id         uuid NOT NULL REFERENCES purchase_returns(id),
    grn_line_id       uuid NOT NULL REFERENCES goods_receipt_lines(id),
    variant_id        uuid NOT NULL REFERENCES product_variants(id),
    shelf_location_id uuid NOT NULL REFERENCES warehouse_locations(id),
    qty               numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_cost         numeric(19,6) NOT NULL CHECK (unit_cost >= 0),
    reason_code       varchar(30),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_purchase_return_lines_return ON purchase_return_lines (return_id);

CREATE TABLE supplier_credit_notes (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    credit_note_no varchar(40) NOT NULL,
    supplier_id   uuid NOT NULL REFERENCES suppliers(id),
    return_id     uuid REFERENCES purchase_returns(id),
    amount        numeric(19,4) NOT NULL CHECK (amount > 0),
    status        varchar(20) NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED','APPLIED','VOID')),
    issue_date    date NOT NULL,
    notes         varchar(500),
    created_by    uuid REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_supplier_credit_notes_no ON supplier_credit_notes (company_id, credit_note_no);
CREATE INDEX idx_supplier_credit_notes_supplier ON supplier_credit_notes (supplier_id);

CREATE TABLE supplier_credit_note_lines (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    credit_note_id uuid NOT NULL REFERENCES supplier_credit_notes(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    qty            numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_rate      numeric(19,6) NOT NULL CHECK (unit_rate >= 0),
    amount         numeric(19,4) NOT NULL CHECK (amount > 0),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_scn_lines_note ON supplier_credit_note_lines (credit_note_id);

-- --------------------------------------------------------- payable foundation
CREATE TABLE supplier_invoice_references (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    supplier_id       uuid NOT NULL REFERENCES suppliers(id),
    invoice_no        varchar(80) NOT NULL,
    invoice_date      date NOT NULL,
    due_date          date,
    po_id             uuid REFERENCES purchase_orders(id),
    grn_id            uuid REFERENCES goods_receipts(id),
    invoice_amount    numeric(19,4) NOT NULL CHECK (invoice_amount > 0),
    advance_amount    numeric(19,4) NOT NULL DEFAULT 0 CHECK (advance_amount >= 0),
    credit_note_amount numeric(19,4) NOT NULL DEFAULT 0 CHECK (credit_note_amount >= 0),
    paid_amount       numeric(19,4) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
    payment_terms     varchar(200),
    status            varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','PART_PAID','CLOSED','VOID')),
    notes             varchar(500),
    created_by        uuid NOT NULL REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE INDEX idx_supplier_invoice_refs_supplier ON supplier_invoice_references (supplier_id, invoice_date DESC);
CREATE INDEX idx_supplier_invoice_refs_status ON supplier_invoice_references (company_id, status);

CREATE TABLE supplier_balance_transactions (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    supplier_id   uuid NOT NULL REFERENCES suppliers(id),
    txn_type      varchar(30) NOT NULL CHECK (txn_type IN ('OPENING_BALANCE','INVOICE','ADVANCE','CREDIT_NOTE','PAYMENT','ADJUSTMENT')),
    amount        numeric(19,4) NOT NULL,
    reference_type varchar(40),
    reference_id  uuid,
    txn_date      date NOT NULL,
    notes         varchar(400),
    created_by    uuid NOT NULL REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_supplier_balance_supplier ON supplier_balance_transactions (supplier_id, txn_date);
COMMENT ON TABLE supplier_balance_transactions IS
    'Append-only signed-amount ledger; outstanding = opening balance + Σ amounts. UPDATE/DELETE raise via trigger.';

-- ----------------------------------------------------------------- WAC costing
CREATE TABLE variant_cost_balances (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    variant_id  uuid NOT NULL REFERENCES product_variants(id),
    qty_on_hand numeric(14,2) NOT NULL DEFAULT 0 CHECK (qty_on_hand >= 0),
    avg_cost    numeric(19,6) NOT NULL DEFAULT 0 CHECK (avg_cost >= 0),
    total_value numeric(19,4) NOT NULL DEFAULT 0 CHECK (total_value >= 0),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_variant_cost_balances_variant UNIQUE (variant_id)
);
COMMENT ON TABLE variant_cost_balances IS 'Weighted-average cost projection per variant.';

CREATE TABLE inventory_cost_layers (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    variant_id   uuid NOT NULL REFERENCES product_variants(id),
    grn_id       uuid NOT NULL REFERENCES goods_receipts(id),
    grn_line_id  uuid NOT NULL REFERENCES goods_receipt_lines(id),
    origin       varchar(20),
    unit_cost    numeric(19,6) NOT NULL CHECK (unit_cost >= 0),
    qty          numeric(14,2) NOT NULL CHECK (qty > 0),
    qty_remaining numeric(14,2) NOT NULL CHECK (qty_remaining >= 0 AND qty_remaining <= qty),
    status       varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','EXHAUSTED','REVERSED')),
    received_at  timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_layers_variant ON inventory_cost_layers (variant_id, received_at);
COMMENT ON TABLE inventory_cost_layers IS 'Per-GRN-line batch costs; never rewritten (returns consume remaining qty).';

CREATE TABLE variant_cost_history (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    variant_id  uuid NOT NULL REFERENCES product_variants(id),
    event_type  varchar(20) NOT NULL CHECK (event_type IN ('GRN_POST','LAND_COST','PURCHASE_RETURN','COST_ADJ')),
    event_id    uuid,
    event_no    varchar(40),
    qty_before  numeric(14,2) NOT NULL,
    qty_after   numeric(14,2) NOT NULL,
    cost_before numeric(19,6) NOT NULL,
    cost_after  numeric(19,6) NOT NULL,
    value_before numeric(19,4) NOT NULL,
    value_after numeric(19,4) NOT NULL,
    value_delta numeric(19,4) NOT NULL,
    actor_id    uuid REFERENCES users(id),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_history_variant ON variant_cost_history (variant_id, occurred_at DESC);

CREATE TABLE variant_origin_stock (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    variant_id   uuid NOT NULL REFERENCES product_variants(id),
    origin       varchar(20) NOT NULL CHECK (origin IN ('CHINA','INDIA','OTHER')),
    qty_received numeric(14,2) NOT NULL DEFAULT 0 CHECK (qty_received >= 0),
    qty_returned numeric(14,2) NOT NULL DEFAULT 0 CHECK (qty_returned >= 0),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_variant_origin_stock UNIQUE (variant_id, origin)
);

-- ---------------------------------------------------- immutability triggers
CREATE OR REPLACE FUNCTION raise_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Record is immutable (posted financial/cost history)';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER variant_cost_history_immutable
    BEFORE UPDATE OR DELETE ON variant_cost_history
    FOR EACH ROW EXECUTE FUNCTION raise_immutable();

CREATE TRIGGER supplier_balance_transactions_immutable
    BEFORE UPDATE OR DELETE ON supplier_balance_transactions
    FOR EACH ROW EXECUTE FUNCTION raise_immutable();

-- ------------------------------------------------- movement type widening
ALTER TABLE inventory_movements DROP CONSTRAINT inventory_movements_movement_type_check;
ALTER TABLE inventory_movements ADD CONSTRAINT inventory_movements_movement_type_check
    CHECK (movement_type IN (
        'OPENING_STOCK','STOCK_RECEIPT','INTERNAL_TRANSFER','STOCK_ADJUSTMENT',
        'STOCK_COUNT_VARIANCE','DAMAGE','QUARANTINE','RELEASE_QUARANTINE',
        'RETURN_TO_STOCK','RESERVATION','RESERVATION_RELEASE','ISSUE','REVERSAL',
        'PURCHASE_RETURN'));
