-- ============================================================================
-- M COLLECTION ERP — V10: Phase 4 Retail POS schema
-- Terminals, POS settings, server-side carts, sales + items + payments,
-- sales returns, cash register shifts and cash movements. ADDITIVE ONLY:
-- no V1–V9 table is altered. Completed sales are business-critical records;
-- correction happens through cancellation (stock reversal) and returns.
-- ============================================================================

-- ---------------------------------------------------------------- pos_terminals
CREATE TABLE pos_terminals (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    code         varchar(20)  NOT NULL,
    name         varchar(120) NOT NULL,
    warehouse_id uuid NOT NULL REFERENCES warehouses(id),
    status       varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    version      bigint       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_pos_terminals_code ON pos_terminals (company_id, upper(code));
COMMENT ON TABLE pos_terminals IS 'Physical billing counters (registers). Sales and shifts reference the terminal they happen on.';

-- ----------------------------------------------------------------- pos_settings
CREATE TABLE pos_settings (
    id                             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id                     uuid NOT NULL UNIQUE REFERENCES companies(id),
    gst_enabled                    boolean NOT NULL DEFAULT false,
    prices_tax_inclusive           boolean NOT NULL DEFAULT false,
    default_gst_rate_percent       numeric(5,2) NOT NULL DEFAULT 0 CHECK (default_gst_rate_percent BETWEEN 0 AND 28),
    seller_state                   varchar(80),
    cashier_discount_percent_limit numeric(5,2) NOT NULL DEFAULT 0 CHECK (cashier_discount_percent_limit BETWEEN 0 AND 100),
    shift_variance_approval_limit  numeric(19,4) NOT NULL DEFAULT 0 CHECK (shift_variance_approval_limit >= 0),
    return_policy_text             varchar(500),
    invoice_footer                 varchar(500),
    updated_by                     uuid REFERENCES users(id),
    created_at                     timestamptz NOT NULL DEFAULT now(),
    updated_at                     timestamptz NOT NULL DEFAULT now(),
    version                        bigint NOT NULL DEFAULT 0
);
COMMENT ON TABLE pos_settings IS
    'Typed POS configuration per company. gst_enabled defaults OFF (M Collection GST is disabled by design in company settings). Tax foundation for Phase 8: rates are settings-driven, never hardcoded per product.';

-- -------------------------------------------------------------------- pos_carts
-- Server-side carts. Items JSONB (draft document; validation happens at
-- checkout against master prices and live stock). Held bills are HELD carts.
CREATE TABLE pos_carts (
    id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id               uuid NOT NULL REFERENCES companies(id),
    cashier_id               uuid NOT NULL REFERENCES users(id),
    warehouse_id             uuid NOT NULL REFERENCES warehouses(id),
    terminal_id              uuid REFERENCES pos_terminals(id),
    shift_id                 uuid,
    status                   varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','HELD','CONVERTED','CANCELLED')),
    customer_name            varchar(160),
    customer_mobile          varchar(40),
    customer_gstin           varchar(20),
    customer_state           varchar(80),
    invoice_discount_percent numeric(5,2) NOT NULL DEFAULT 0 CHECK (invoice_discount_percent BETWEEN 0 AND 100),
    invoice_discount_amount  numeric(19,4) NOT NULL DEFAULT 0 CHECK (invoice_discount_amount >= 0),
    items                    jsonb NOT NULL DEFAULT '[]',
    notes                    varchar(500),
    created_at               timestamptz NOT NULL DEFAULT now(),
    updated_at               timestamptz NOT NULL DEFAULT now(),
    version                  bigint NOT NULL DEFAULT 0
);
CREATE INDEX idx_pos_carts_cashier ON pos_carts (company_id, cashier_id, status);
CREATE INDEX idx_pos_carts_status ON pos_carts (company_id, status, updated_at DESC);
COMMENT ON COLUMN pos_carts.items IS 'Array of {variantId, qty, unitPrice?, discountPercent?, discountApprovedBy?, taxRatePercent?, hsn?}';

-- ------------------------------------------------------------------------- sales
CREATE TABLE sales (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    invoice_no        varchar(40) NOT NULL,
    status            varchar(20) NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED','CANCELLED')),
    payment_status    varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (payment_status IN ('PENDING','PARTIALLY_PAID','PAID')),
    warehouse_id      uuid NOT NULL REFERENCES warehouses(id),
    terminal_id       uuid REFERENCES pos_terminals(id),
    shift_id          uuid,
    cart_id           uuid,
    cashier_id        uuid NOT NULL REFERENCES users(id),
    customer_name     varchar(160),
    customer_mobile   varchar(40),
    customer_gstin    varchar(20),
    customer_state    varchar(80),
    subtotal          numeric(19,4) NOT NULL DEFAULT 0 CHECK (subtotal >= 0),
    item_discount_total numeric(19,4) NOT NULL DEFAULT 0 CHECK (item_discount_total >= 0),
    invoice_discount  numeric(19,4) NOT NULL DEFAULT 0 CHECK (invoice_discount >= 0),
    tax_total         numeric(19,4) NOT NULL DEFAULT 0 CHECK (tax_total >= 0),
    cgst_total        numeric(19,4) NOT NULL DEFAULT 0 CHECK (cgst_total >= 0),
    sgst_total        numeric(19,4) NOT NULL DEFAULT 0 CHECK (sgst_total >= 0),
    igst_total        numeric(19,4) NOT NULL DEFAULT 0 CHECK (igst_total >= 0),
    grand_total       numeric(19,4) NOT NULL DEFAULT 0 CHECK (grand_total >= 0),
    paid_total        numeric(19,4) NOT NULL DEFAULT 0 CHECK (paid_total >= 0),
    balance_due       numeric(19,4) NOT NULL DEFAULT 0 CHECK (balance_due >= 0),
    change_due        numeric(19,4) NOT NULL DEFAULT 0 CHECK (change_due >= 0),
    notes             varchar(500),
    stock_allocations jsonb NOT NULL DEFAULT '[]',
    cancelled_reason  varchar(400),
    cancelled_by      uuid REFERENCES users(id),
    cancelled_at      timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_sales_invoice_no ON sales (company_id, invoice_no);
CREATE INDEX idx_sales_status_date ON sales (company_id, status, created_at DESC);
CREATE INDEX idx_sales_cashier ON sales (cashier_id, created_at DESC);
CREATE INDEX idx_sales_mobile ON sales (customer_mobile) WHERE customer_mobile IS NOT NULL;
COMMENT ON TABLE sales IS
    'Completed retail invoices. stock_allocations records the per-location pick breakdown made at checkout so returns can restock where the goods came from.';

-- -------------------------------------------------------------------- sale_items
CREATE TABLE sale_items (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    sale_id           uuid NOT NULL REFERENCES sales(id),
    line_no           integer NOT NULL,
    variant_id        uuid NOT NULL REFERENCES product_variants(id),
    sku               varchar(64) NOT NULL,
    product_name      varchar(200) NOT NULL,
    size_value        varchar(40),
    color_name        varchar(60),
    hsn               varchar(20),
    qty               numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_price        numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    price_overridden  boolean NOT NULL DEFAULT false,
    discount_percent  numeric(5,2) NOT NULL DEFAULT 0 CHECK (discount_percent BETWEEN 0 AND 100),
    discount_amount   numeric(19,4) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    discount_approved_by uuid REFERENCES users(id),
    tax_rate_percent  numeric(5,2) NOT NULL DEFAULT 0 CHECK (tax_rate_percent BETWEEN 0 AND 28),
    taxable_value     numeric(19,4) NOT NULL DEFAULT 0,
    cgst              numeric(19,4) NOT NULL DEFAULT 0,
    sgst              numeric(19,4) NOT NULL DEFAULT 0,
    igst              numeric(19,4) NOT NULL DEFAULT 0,
    line_total        numeric(19,4) NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_sale_items UNIQUE (sale_id, variant_id)
);
CREATE INDEX idx_sale_items_variant ON sale_items (variant_id);
COMMENT ON TABLE sale_items IS 'Invoice line snapshot (prices, discounts incl. approver, tax) — historically accurate even if master prices change later.';

-- ----------------------------------------------------------------- sale_payments
CREATE TABLE sale_payments (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    sale_id       uuid NOT NULL REFERENCES sales(id),
    method        varchar(10) NOT NULL CHECK (method IN ('CASH','UPI','CARD')),
    amount        numeric(19,4) NOT NULL CHECK (amount > 0),
    tendered_amount numeric(19,4) CHECK (tendered_amount IS NULL OR tendered_amount >= amount),
    status        varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PAID','FAILED','CANCELLED','REFUND_PROCESSING','REFUNDED')),
    reference_no  varchar(80),
    txn_id        varchar(120),
    verified_by   uuid REFERENCES users(id),
    verified_at   timestamptz,
    created_by    uuid NOT NULL REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_payments_sale ON sale_payments (sale_id);
CREATE INDEX idx_sale_payments_status ON sale_payments (status, created_at DESC);
COMMENT ON TABLE sale_payments IS
    'CASH is collected at creation; UPI/CARD are PENDING until verified by authorized staff (POS_VERIFY_UPI). Card data: reference/terminal id only — never card numbers or CVV. Refund lifecycle transitions: REFUND_PROCESSING on approved return, REFUNDED when refund is processed.';

-- ----------------------------------------------------------------- sales_returns
CREATE TABLE sales_returns (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         uuid NOT NULL REFERENCES companies(id),
    return_no          varchar(40) NOT NULL,
    sale_id            uuid NOT NULL REFERENCES sales(id),
    warehouse_id       uuid NOT NULL REFERENCES warehouses(id),
    status             varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','POSTED','CANCELLED')),
    reason             varchar(400),
    refund_method      varchar(10) CHECK (refund_method IS NULL OR refund_method IN ('CASH','UPI','CARD','CREDIT_NOTE')),
    refund_reference   varchar(120),
    refund_amount      numeric(19,4) NOT NULL DEFAULT 0 CHECK (refund_amount >= 0),
    exchange_note      varchar(300),
    related_new_sale_id uuid,
    requested_by       uuid NOT NULL REFERENCES users(id),
    approved_by        uuid REFERENCES users(id),
    approved_at        timestamptz,
    posted_by          uuid REFERENCES users(id),
    posted_at          timestamptz,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    version            bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_sales_return_no ON sales_returns (company_id, return_no);
CREATE INDEX idx_sales_returns_sale ON sales_returns (sale_id);
CREATE INDEX idx_sales_returns_status ON sales_returns (company_id, status, created_at DESC);
COMMENT ON TABLE sales_returns IS
    'Return documents against original sales. Exchange flow: linked new sale recorded via related_new_sale_id; difference = refund vs exchange sale total. Original sale is never edited.';

-- ------------------------------------------------------------- sales_return_items
CREATE TABLE sales_return_items (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    return_id    uuid NOT NULL REFERENCES sales_returns(id),
    sale_item_id uuid NOT NULL REFERENCES sale_items(id),
    variant_id   uuid NOT NULL REFERENCES product_variants(id),
    qty          numeric(14,2) NOT NULL CHECK (qty > 0),
    condition    varchar(20) NOT NULL CHECK (condition IN ('RESALABLE','DAMAGED','REJECTED')),
    unit_rate    numeric(19,4) NOT NULL DEFAULT 0,
    reason_code  varchar(30),
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_sales_return_items UNIQUE (return_id, sale_item_id, condition)
);
COMMENT ON TABLE sales_return_items IS
    'condition: RESALABLE → SELLABLE stock at the original pick location; DAMAGED → DAMAGED status; REJECTED → QUARANTINED. Only RESALABLE returns to available stock.';

-- --------------------------------------------------------- cash_register_shifts
CREATE TABLE cash_register_shifts (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    terminal_id     uuid NOT NULL REFERENCES pos_terminals(id),
    cashier_id      uuid NOT NULL REFERENCES users(id),
    status          varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
    opening_cash    numeric(19,4) NOT NULL DEFAULT 0 CHECK (opening_cash >= 0),
    opening_notes   varchar(300),
    opened_at       timestamptz NOT NULL DEFAULT now(),
    expected_cash   numeric(19,4) CHECK (expected_cash IS NULL OR expected_cash >= 0),
    counted_cash    numeric(19,4) CHECK (counted_cash IS NULL OR counted_cash >= 0),
    cash_variance   numeric(19,4),
    cash_sales_total  numeric(19,4),
    upi_total         numeric(19,4),
    card_total        numeric(19,4),
    refund_total      numeric(19,4) DEFAULT 0,
    closing_notes   varchar(300),
    approval_required boolean NOT NULL DEFAULT false,
    approved_by     uuid REFERENCES users(id),
    approved_at     timestamptz,
    closed_at       timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE INDEX idx_shifts_status ON cash_register_shifts (company_id, status, opened_at DESC);
CREATE INDEX idx_shifts_cashier ON cash_register_shifts (cashier_id, opened_at DESC);
COMMENT ON TABLE cash_register_shifts IS
    'Immutable shift history: a CLOSED shift is never updated (approval rows are appended via audit; re-approval recorded in audit only). Expected cash = opening + cash sales − cash refunds + cash in − cash out − expenses.';

-- ---------------------------------------------------------------- cash_movements
CREATE TABLE cash_movements (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    shift_id    uuid NOT NULL REFERENCES cash_register_shifts(id),
    type        varchar(20) NOT NULL CHECK (type IN ('CASH_IN','CASH_OUT','EXPENSE')),
    amount      numeric(19,4) NOT NULL CHECK (amount > 0),
    reason      varchar(300) NOT NULL,
    created_by  uuid NOT NULL REFERENCES users(id),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cash_movements_shift ON cash_movements (shift_id, created_at);
