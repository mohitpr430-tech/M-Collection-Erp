-- ============================================================================
-- M COLLECTION ERP — V12: Phase 5 Wholesale schema
-- B2B customers, price lists, quotations, sales orders (+ reservation links
-- reuse Phase 2 inventory_reservations via source/referenceOrderId — no
-- duplicate reservation table), fulfillments, wholesale invoices, receipts,
-- payment allocations, wholesale returns, credit notes, credit approvals,
-- salesperson assignment history. ADDITIVE ONLY.
-- ============================================================================

-- ------------------------------------------------------- customer_categories
CREATE TABLE customer_categories (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    code        varchar(30) NOT NULL,
    name        varchar(80) NOT NULL,
    description varchar(300),
    is_default  boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_customer_categories ON customer_categories (company_id, upper(code));
COMMENT ON TABLE customer_categories IS 'Configurable customer categories (retail, wholesale, distributor, dealer, reseller, corporate, other business) — not hardcoded.';

-- ----------------------------------------------------------------- customers
CREATE TABLE customers (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id           uuid NOT NULL REFERENCES companies(id),
    code                 varchar(30) NOT NULL,
    business_name        varchar(200) NOT NULL,
    contact_person       varchar(120),
    mobile               varchar(40) NOT NULL,
    alt_mobile           varchar(40),
    email                varchar(160),
    billing_address      varchar(400),
    shipping_address     varchar(400),
    state                varchar(80),
    city                 varchar(80),
    pincode              varchar(16),
    gstin                varchar(20),
    pan                  varchar(20),
    business_type        varchar(60),
    category_id          uuid NOT NULL REFERENCES customer_categories(id),
    salesperson_id       uuid REFERENCES users(id),
    credit_limit         numeric(19,4) NOT NULL DEFAULT 0 CHECK (credit_limit >= 0),
    credit_period_days   integer NOT NULL DEFAULT 0 CHECK (credit_period_days BETWEEN 0 AND 365),
    credit_status        varchar(20) NOT NULL DEFAULT 'NOT_ENABLED'
                         CHECK (credit_status IN ('NOT_ENABLED','ACTIVE','ON_HOLD','SUSPENDED','BLOCKED')),
    payment_terms        varchar(200),
    default_price_list_id uuid,
    status               varchar(20) NOT NULL DEFAULT 'ACTIVE'
                         CHECK (status IN ('ACTIVE','INACTIVE','ON_HOLD','BLOCKED')),
    internal_notes       varchar(1000),
    created_by           uuid REFERENCES users(id),
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    version              bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_customers_code ON customers (company_id, upper(code));
CREATE UNIQUE INDEX uq_customers_gstin ON customers (company_id, upper(gstin)) WHERE gstin IS NOT NULL;
CREATE INDEX idx_customers_name ON customers (company_id, lower(business_name));
CREATE INDEX idx_customers_mobile ON customers (mobile);
CREATE INDEX idx_customers_salesperson ON customers (salesperson_id);
COMMENT ON TABLE customers IS 'B2B customer master. Duplicate GSTIN per company is rejected (uq_customers_gstin). Blocked customers cannot place credit orders without authorized approval.';

-- ------------------------------------------------------- wholesale_price_lists
CREATE TABLE wholesale_price_lists (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    code           varchar(30) NOT NULL,
    name           varchar(120) NOT NULL,
    list_type      varchar(20) NOT NULL CHECK (list_type IN ('RETAIL','WHOLESALE','DISTRIBUTOR','DEALER','SPECIAL','PROMOTIONAL')),
    priority       integer NOT NULL DEFAULT 0,
    effective_from date NOT NULL,
    effective_to   date,
    is_default     boolean NOT NULL DEFAULT false,
    status         varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_by     uuid REFERENCES users(id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    version        bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_price_lists_code ON wholesale_price_lists (company_id, upper(code));
CREATE INDEX idx_price_lists_type ON wholesale_price_lists (company_id, list_type, status);
COMMENT ON TABLE wholesale_price_lists IS 'Effective-windowed, prioritized price lists. is_default marks the company fallback wholesale list.';

CREATE TABLE wholesale_price_list_items (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    price_list_id    uuid NOT NULL REFERENCES wholesale_price_lists(id),
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    min_qty          numeric(14,2) NOT NULL DEFAULT 1 CHECK (min_qty > 0),
    fixed_price      numeric(19,4) CHECK (fixed_price IS NULL OR fixed_price >= 0),
    discount_percent numeric(5,2) CHECK (discount_percent IS NULL OR (discount_percent BETWEEN 0 AND 100)),
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_pl_items UNIQUE (price_list_id, variant_id, min_qty),
    CONSTRAINT ck_pl_item_price CHECK (fixed_price IS NOT NULL OR discount_percent IS NOT NULL)
);
CREATE INDEX idx_pl_items_variant ON wholesale_price_list_items (variant_id);

CREATE TABLE wholesale_price_list_assignments (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    price_list_id uuid NOT NULL REFERENCES wholesale_price_lists(id),
    scope         varchar(20) NOT NULL CHECK (scope IN ('CUSTOMER','CATEGORY')),
    customer_id   uuid REFERENCES customers(id),
    category_id   uuid REFERENCES customer_categories(id),
    created_by    uuid REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_pl_assign_customer UNIQUE (price_list_id, customer_id),
    CONSTRAINT uq_pl_assign_category UNIQUE (price_list_id, category_id),
    CONSTRAINT ck_pl_assign_scope CHECK (
        (scope = 'CUSTOMER' AND customer_id IS NOT NULL AND category_id IS NULL) OR
        (scope = 'CATEGORY' AND category_id IS NOT NULL AND customer_id IS NULL))
);

-- -------------------------------------------------------- wholesale_quotations
CREATE TABLE wholesale_quotations (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    quote_no          varchar(40) NOT NULL,
    customer_id       uuid NOT NULL REFERENCES customers(id),
    status            varchar(20) NOT NULL DEFAULT 'DRAFT'
                      CHECK (status IN ('DRAFT','SENT','ACCEPTED','REJECTED','EXPIRED','CONVERTED','CANCELLED')),
    valid_until       date,
    delivery_notes    varchar(400),
    payment_terms     varchar(200),
    internal_notes    varchar(500),
    salesperson_id    uuid REFERENCES users(id),
    subtotal          numeric(19,4) NOT NULL DEFAULT 0,
    discount_total    numeric(19,4) NOT NULL DEFAULT 0,
    tax_total         numeric(19,4) NOT NULL DEFAULT 0,
    cgst_total        numeric(19,4) NOT NULL DEFAULT 0,
    sgst_total        numeric(19,4) NOT NULL DEFAULT 0,
    igst_total        numeric(19,4) NOT NULL DEFAULT 0,
    grand_total       numeric(19,4) NOT NULL DEFAULT 0,
    converted_order_id uuid,
    accepted_at       timestamptz,
    created_by        uuid NOT NULL REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_quotations_no ON wholesale_quotations (company_id, quote_no);
CREATE INDEX idx_quotations_status ON wholesale_quotations (company_id, status, created_at DESC);
CREATE INDEX idx_quotations_customer ON wholesale_quotations (customer_id);

CREATE TABLE wholesale_quotation_items (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    quotation_id     uuid NOT NULL REFERENCES wholesale_quotations(id),
    line_no          integer NOT NULL,
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    sku              varchar(64) NOT NULL,
    product_name     varchar(200) NOT NULL,
    size_value       varchar(40),
    color_name       varchar(60),
    qty              numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_price       numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    price_source     varchar(40),
    discount_percent numeric(5,2) NOT NULL DEFAULT 0,
    tax_rate_percent numeric(5,2) NOT NULL DEFAULT 0,
    taxable_value    numeric(19,4) NOT NULL DEFAULT 0,
    cgst             numeric(19,4) NOT NULL DEFAULT 0,
    sgst             numeric(19,4) NOT NULL DEFAULT 0,
    igst             numeric(19,4) NOT NULL DEFAULT 0,
    line_total       numeric(19,4) NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_quote_items_variant ON wholesale_quotation_items (variant_id);

-- ------------------------------------------------------- wholesale_sales_orders
CREATE TABLE wholesale_sales_orders (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    order_no          varchar(40) NOT NULL,
    customer_id       uuid NOT NULL REFERENCES customers(id),
    warehouse_id      uuid NOT NULL REFERENCES warehouses(id),
    status            varchar(30) NOT NULL DEFAULT 'DRAFT'
                      CHECK (status IN ('DRAFT','PENDING_APPROVAL','CONFIRMED','PARTIALLY_RESERVED','RESERVED',
                                        'PARTIALLY_FULFILLED','FULFILLED','PARTIALLY_INVOICED','INVOICED','CANCELLED')),
    quotation_id      uuid REFERENCES wholesale_quotations(id),
    salesperson_id    uuid REFERENCES users(id),
    delivery_address  varchar(400),
    delivery_notes    varchar(400),
    payment_terms     varchar(200),
    credit_exception  boolean NOT NULL DEFAULT false,
    subtotal          numeric(19,4) NOT NULL DEFAULT 0,
    discount_total    numeric(19,4) NOT NULL DEFAULT 0,
    tax_total         numeric(19,4) NOT NULL DEFAULT 0,
    cgst_total        numeric(19,4) NOT NULL DEFAULT 0,
    sgst_total        numeric(19,4) NOT NULL DEFAULT 0,
    igst_total        numeric(19,4) NOT NULL DEFAULT 0,
    grand_total       numeric(19,4) NOT NULL DEFAULT 0,
    cancel_reason     varchar(400),
    confirmed_by      uuid REFERENCES users(id),
    confirmed_at      timestamptz,
    cancelled_by      uuid REFERENCES users(id),
    cancelled_at      timestamptz,
    created_by        uuid NOT NULL REFERENCES users(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_orders_no ON wholesale_sales_orders (company_id, order_no);
CREATE INDEX idx_orders_status ON wholesale_sales_orders (company_id, status, created_at DESC);
CREATE INDEX idx_orders_customer ON wholesale_sales_orders (customer_id, created_at DESC);
CREATE INDEX idx_orders_salesperson ON wholesale_sales_orders (salesperson_id) WHERE salesperson_id IS NOT NULL;
COMMENT ON TABLE wholesale_sales_orders IS 'Grand totals of CONFIRMED, not-fully-invoiced orders count as committed credit exposure.';

CREATE TABLE wholesale_sales_order_items (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id         uuid NOT NULL REFERENCES wholesale_sales_orders(id),
    line_no          integer NOT NULL,
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    sku              varchar(64) NOT NULL,
    product_name     varchar(200) NOT NULL,
    size_value       varchar(40),
    color_name       varchar(60),
    qty              numeric(14,2) NOT NULL CHECK (qty > 0),
    min_qty          numeric(14,2) NOT NULL DEFAULT 1 CHECK (min_qty > 0),
    unit_price       numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    price_source     varchar(40),
    price_overridden boolean NOT NULL DEFAULT false,
    discount_percent numeric(5,2) NOT NULL DEFAULT 0,
    tax_rate_percent numeric(5,2) NOT NULL DEFAULT 0,
    taxable_value    numeric(19,4) NOT NULL DEFAULT 0,
    cgst             numeric(19,4) NOT NULL DEFAULT 0,
    sgst             numeric(19,4) NOT NULL DEFAULT 0,
    igst             numeric(19,4) NOT NULL DEFAULT 0,
    line_total       numeric(19,4) NOT NULL DEFAULT 0,
    reserved_qty     numeric(14,2) NOT NULL DEFAULT 0 CHECK (reserved_qty >= 0 AND reserved_qty <= qty),
    fulfilled_qty    numeric(14,2) NOT NULL DEFAULT 0 CHECK (fulfilled_qty >= 0 AND fulfilled_qty <= qty),
    invoiced_qty     numeric(14,2) NOT NULL DEFAULT 0 CHECK (invoiced_qty >= 0 AND invoiced_qty <= fulfilled_qty),
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_items_variant ON wholesale_sales_order_items (variant_id);
COMMENT ON COLUMN wholesale_sales_order_items.invoiced_qty IS 'Invoiced ≤ fulfilled — prevents duplicate invoicing.';

-- ------------------------------------------------------ wholesale_fulfillments
CREATE TABLE wholesale_fulfillments (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    fulfillment_no varchar(40) NOT NULL,
    order_id     uuid NOT NULL REFERENCES wholesale_sales_orders(id),
    warehouse_id uuid NOT NULL REFERENCES warehouses(id),
    status       varchar(20) NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED','CANCELLED')),
    notes        varchar(400),
    fulfilled_by uuid NOT NULL REFERENCES users(id),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_fulfillments_no ON wholesale_fulfillments (company_id, fulfillment_no);
CREATE INDEX idx_fulfillments_order ON wholesale_fulfillments (order_id);

CREATE TABLE wholesale_fulfillment_items (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    fulfillment_id uuid NOT NULL REFERENCES wholesale_fulfillments(id),
    order_item_id  uuid NOT NULL REFERENCES wholesale_sales_order_items(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    qty            numeric(14,2) NOT NULL CHECK (qty > 0),
    location_id    uuid NOT NULL REFERENCES warehouse_locations(id),
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_ff_items_variant ON wholesale_fulfillment_items (variant_id);

-- --------------------------------------------------------- wholesale_invoices
CREATE TABLE wholesale_invoices (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    invoice_no      varchar(40) NOT NULL,
    customer_id     uuid NOT NULL REFERENCES customers(id),
    order_id        uuid REFERENCES wholesale_sales_orders(id),
    fulfillment_id  uuid REFERENCES wholesale_fulfillments(id),
    status          varchar(20) NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED','CANCELLED')),
    invoice_date    date NOT NULL,
    due_date        date,
    customer_name   varchar(200) NOT NULL,
    customer_gstin  varchar(20),
    billing_address varchar(400),
    shipping_address varchar(400),
    payment_terms   varchar(200),
    subtotal        numeric(19,4) NOT NULL DEFAULT 0,
    discount_total  numeric(19,4) NOT NULL DEFAULT 0,
    tax_total       numeric(19,4) NOT NULL DEFAULT 0,
    cgst_total      numeric(19,4) NOT NULL DEFAULT 0,
    sgst_total      numeric(19,4) NOT NULL DEFAULT 0,
    igst_total      numeric(19,4) NOT NULL DEFAULT 0,
    grand_total     numeric(19,4) NOT NULL DEFAULT 0,
    paid_total      numeric(19,4) NOT NULL DEFAULT 0 CHECK (paid_total >= 0),
    credit_note_total numeric(19,4) NOT NULL DEFAULT 0 CHECK (credit_note_total >= 0),
    cancelled_reason varchar(400),
    cancelled_by    uuid REFERENCES users(id),
    cancelled_at    timestamptz,
    created_by      uuid NOT NULL REFERENCES users(id),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_winvoices_no ON wholesale_invoices (company_id, invoice_no);
CREATE INDEX idx_winvoices_customer ON wholesale_invoices (customer_id, invoice_date DESC);
CREATE INDEX idx_winvoices_due ON wholesale_invoices (status, due_date);
COMMENT ON TABLE wholesale_invoices IS
    'outstanding = grand_total − paid_total − credit_note_total. Shares the unified MC-INV document series with POS.';

CREATE TABLE wholesale_invoice_items (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_id       uuid NOT NULL REFERENCES wholesale_invoices(id),
    line_no          integer NOT NULL,
    order_item_id    uuid REFERENCES wholesale_sales_order_items(id),
    variant_id       uuid NOT NULL REFERENCES product_variants(id),
    sku              varchar(64) NOT NULL,
    product_name     varchar(200) NOT NULL,
    size_value       varchar(40),
    color_name       varchar(60),
    hsn              varchar(20),
    qty              numeric(14,2) NOT NULL CHECK (qty > 0),
    unit_price       numeric(19,4) NOT NULL CHECK (unit_price >= 0),
    discount_percent numeric(5,2) NOT NULL DEFAULT 0,
    tax_rate_percent numeric(5,2) NOT NULL DEFAULT 0,
    taxable_value    numeric(19,4) NOT NULL DEFAULT 0,
    cgst             numeric(19,4) NOT NULL DEFAULT 0,
    sgst             numeric(19,4) NOT NULL DEFAULT 0,
    igst             numeric(19,4) NOT NULL DEFAULT 0,
    line_total       numeric(19,4) NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_winv_items_variant ON wholesale_invoice_items (variant_id);

-- ----------------------------------------------------------- customer_receipts
CREATE TABLE customer_receipts (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         uuid NOT NULL REFERENCES companies(id),
    receipt_no         varchar(40) NOT NULL,
    customer_id        uuid NOT NULL REFERENCES customers(id),
    receipt_date       date NOT NULL,
    amount             numeric(19,4) NOT NULL CHECK (amount > 0),
    method             varchar(20) NOT NULL CHECK (method IN ('CASH','UPI','BANK_TRANSFER','CARD','CHEQUE','OTHER')),
    reference_no       varchar(120),
    txn_id             varchar(120),
    status             varchar(30) NOT NULL DEFAULT 'PENDING'
                       CHECK (status IN ('PENDING','VERIFIED','PARTIALLY_ALLOCATED','FULLY_ALLOCATED','FAILED','REVERSED')),
    allocated_amount   numeric(19,4) NOT NULL DEFAULT 0 CHECK (allocated_amount >= 0 AND allocated_amount <= amount),
    notes              varchar(400),
    recorded_by        uuid NOT NULL REFERENCES users(id),
    verified_by        uuid REFERENCES users(id),
    verified_at        timestamptz,
    reversed_by        uuid REFERENCES users(id),
    reversed_at        timestamptz,
    reversal_reason    varchar(400),
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    version            bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_receipts_no ON customer_receipts (company_id, receipt_no);
CREATE INDEX idx_receipts_customer ON customer_receipts (customer_id, receipt_date DESC);
CREATE INDEX idx_receipts_status ON customer_receipts (company_id, status);
COMMENT ON TABLE customer_receipts IS
    'Immutable after posting: corrections use REVERSED status (allocations rolled back atomically), never deletes. PENDING transfers are never treated as verified collections.';

CREATE TABLE customer_payment_allocations (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    receipt_id    uuid NOT NULL REFERENCES customer_receipts(id),
    invoice_id    uuid NOT NULL REFERENCES wholesale_invoices(id),
    amount        numeric(19,4) NOT NULL CHECK (amount > 0),
    allocated_by  uuid NOT NULL REFERENCES users(id),
    allocated_at  timestamptz NOT NULL DEFAULT now(),
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_allocations ON customer_payment_allocations (receipt_id, invoice_id);
CREATE INDEX idx_allocations_invoice ON customer_payment_allocations (invoice_id);

-- ------------------------------------------------------------ wholesale_returns
CREATE TABLE wholesale_returns (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    return_no    varchar(40) NOT NULL,
    invoice_id   uuid NOT NULL REFERENCES wholesale_invoices(id),
    customer_id  uuid NOT NULL REFERENCES customers(id),
    warehouse_id uuid NOT NULL REFERENCES warehouses(id),
    status       varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','POSTED','CANCELLED')),
    reason       varchar(400),
    refund_method varchar(20) CHECK (refund_method IS NULL OR refund_method IN ('CASH','UPI','BANK_TRANSFER','CARD','CREDIT_NOTE','ADJUSTMENT')),
    refund_reference varchar(120),
    refund_amount numeric(19,4) NOT NULL DEFAULT 0 CHECK (refund_amount >= 0),
    credit_note_id uuid,
    requested_by uuid NOT NULL REFERENCES users(id),
    approved_by  uuid REFERENCES users(id),
    approved_at  timestamptz,
    posted_by    uuid REFERENCES users(id),
    posted_at    timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    version      bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_wreturns_no ON wholesale_returns (company_id, return_no);
CREATE INDEX idx_wreturns_invoice ON wholesale_returns (invoice_id);
CREATE INDEX idx_wreturns_status ON wholesale_returns (company_id, status, created_at DESC);

CREATE TABLE wholesale_return_items (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    return_id      uuid NOT NULL REFERENCES wholesale_returns(id),
    invoice_item_id uuid NOT NULL REFERENCES wholesale_invoice_items(id),
    variant_id     uuid NOT NULL REFERENCES product_variants(id),
    qty            numeric(14,2) NOT NULL CHECK (qty > 0),
    condition      varchar(20) NOT NULL CHECK (condition IN ('RESALABLE','DAMAGED','REJECTED')),
    unit_rate      numeric(19,4) NOT NULL DEFAULT 0,
    reason_code    varchar(30),
    created_at     timestamptz NOT NULL DEFAULT now()
,
    CONSTRAINT uq_wreturn_items UNIQUE (return_id, invoice_item_id, condition)
);
COMMENT ON TABLE wholesale_return_items IS 'condition: RESALABLE → SELLABLE, DAMAGED → DAMAGED, REJECTED → QUARANTINED at the original pick location.';

-- -------------------------------------------------------- wholesale_credit_notes
CREATE TABLE wholesale_credit_notes (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    credit_no     varchar(40) NOT NULL,
    invoice_id    uuid NOT NULL REFERENCES wholesale_invoices(id),
    return_id     uuid NOT NULL REFERENCES wholesale_returns(id),
    customer_id   uuid NOT NULL REFERENCES customers(id),
    amount        numeric(19,4) NOT NULL CHECK (amount > 0),
    tax_adjustment numeric(19,4) NOT NULL DEFAULT 0,
    status        varchar(20) NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED','APPLIED','CANCELLED')),
    reason        varchar(400),
    issued_by     uuid NOT NULL REFERENCES users(id),
    issued_at     timestamptz NOT NULL DEFAULT now(),
    applied_at    timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_credit_notes_no ON wholesale_credit_notes (company_id, credit_no);
CREATE UNIQUE INDEX uq_credit_notes_return ON wholesale_credit_notes (return_id) WHERE status <> 'CANCELLED';
COMMENT ON TABLE wholesale_credit_notes IS 'One non-cancelled credit note per approved return (duplicate prevention). Applying reduces the invoice outstanding, capped at outstanding.';

-- ---------------------------------------------------- customer_credit_approvals
CREATE TABLE customer_credit_approvals (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    customer_id   uuid NOT NULL REFERENCES customers(id),
    order_id      uuid REFERENCES wholesale_sales_orders(id),
    type          varchar(30) NOT NULL CHECK (type IN ('ORDER_EXCEPTION','LIMIT_CHANGE','STATUS_CHANGE')),
    amount        numeric(19,4) NOT NULL DEFAULT 0,
    reason        varchar(400) NOT NULL,
    approved_by   uuid NOT NULL REFERENCES users(id),
    approved_at   timestamptz NOT NULL DEFAULT now(),
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_credit_approvals_customer ON customer_credit_approvals (customer_id, approved_at DESC);

-- ----------------------------------------------------- salesperson_assignments
CREATE TABLE salesperson_assignments (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    customer_id     uuid NOT NULL REFERENCES customers(id),
    salesperson_id  uuid NOT NULL REFERENCES users(id),
    assigned_from   timestamptz NOT NULL DEFAULT now(),
    assigned_to     timestamptz,
    assigned_by     uuid NOT NULL REFERENCES users(id),
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_sp_assignments_customer ON salesperson_assignments (customer_id);
CREATE INDEX idx_sp_assignments_salesperson ON salesperson_assignments (salesperson_id) WHERE assigned_to IS NULL;
COMMENT ON TABLE salesperson_assignments IS 'Assignment history; the open row (assigned_to IS NULL) is the current salesperson mirrored on customers.salesperson_id.';
