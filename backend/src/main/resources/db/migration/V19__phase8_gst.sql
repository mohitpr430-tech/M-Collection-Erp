-- V19: Phase 8 — GST & Tax Management (India GST compliance)
-- Additive only. Snapshots and tax history are immutable (append-only).

-- Phase 8: preserved supplier-invoice tax breakdown (input tax)
ALTER TABLE supplier_invoice_references ADD COLUMN IF NOT EXISTS input_cgst numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE supplier_invoice_references ADD COLUMN IF NOT EXISTS input_sgst numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE supplier_invoice_references ADD COLUMN IF NOT EXISTS input_igst numeric(19,4) NOT NULL DEFAULT 0;

-- ============================ company GST profile ============================
CREATE TABLE IF NOT EXISTS gst_company_profiles (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id           uuid NOT NULL UNIQUE REFERENCES companies(id),
    legal_name           varchar(200),
    trade_name           varchar(200),
    pan                  varchar(10),
    state                varchar(80),
    state_code           varchar(2),
    registered_address   varchar(400),
    principal_place      varchar(400),
    return_frequency     varchar(20) NOT NULL DEFAULT 'MONTHLY'
                         CHECK (return_frequency IN ('MONTHLY','QUARTERLY','QRMP')),
    composition_scheme   boolean NOT NULL DEFAULT false,
    einvoice_applicable  boolean NOT NULL DEFAULT false,
    einvoice_threshold   numeric(18,4) NOT NULL DEFAULT 500000000,
    ewaybill_applicable  boolean NOT NULL DEFAULT false,
    ewaybill_threshold   numeric(18,4) NOT NULL DEFAULT 50000,
    b2c_large_threshold  numeric(18,4) NOT NULL DEFAULT 100000,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    version              bigint NOT NULL DEFAULT 0
);

-- ============================ GST registrations ============================
CREATE TABLE IF NOT EXISTS gst_registrations (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    gstin               varchar(15) NOT NULL,
    legal_name          varchar(200),
    trade_name          varchar(200),
    registration_type   varchar(30) NOT NULL DEFAULT 'REGULAR'
                        CHECK (registration_type IN ('REGULAR','COMPOSITION','UNREGISTERED','CONSUMER','OTHER')),
    state               varchar(80),
    state_code          varchar(2),
    address             varchar(400),
    registration_date   date,
    verification_status varchar(30) NOT NULL DEFAULT 'NOT_VERIFIED'
                        CHECK (verification_status IN ('NOT_VERIFIED','FORMAT_VALIDATED','VERIFICATION_PENDING','VERIFIED','INVALID','INACTIVE')),
    active              boolean NOT NULL DEFAULT true,
    is_default          boolean NOT NULL DEFAULT false,
    created_by          uuid,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, gstin)
);

-- ============================ HSN master ============================
CREATE TABLE IF NOT EXISTS gst_hsn_master (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    code                varchar(8) NOT NULL,
    description         varchar(300) NOT NULL,
    category            varchar(80),
    source_reference    varchar(200),
    verification_status varchar(30) NOT NULL DEFAULT 'NOT_VERIFIED'
                        CHECK (verification_status IN ('NOT_VERIFIED','FORMAT_VALIDATED','VERIFIED','INVALID')),
    active              boolean NOT NULL DEFAULT true,
    created_by          uuid,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, code)
);

-- ============================ GST rate master ============================
CREATE TABLE IF NOT EXISTS gst_rate_master (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    name                varchar(80) NOT NULL,
    tax_category        varchar(40) NOT NULL,
    cgst_pct            numeric(6,3) NOT NULL DEFAULT 0 CHECK (cgst_pct >= 0),
    sgst_pct            numeric(6,3) NOT NULL DEFAULT 0 CHECK (sgst_pct >= 0),
    igst_pct            numeric(6,3) NOT NULL DEFAULT 0 CHECK (igst_pct >= 0),
    utgst_pct           numeric(6,3) NOT NULL DEFAULT 0 CHECK (utgst_pct >= 0),
    cess_pct            numeric(6,3) NOT NULL DEFAULT 0 CHECK (cess_pct >= 0),
    supply_type         varchar(10) NOT NULL DEFAULT 'ANY' CHECK (supply_type IN ('ANY','INTRA','INTER')),
    tax_treatment       varchar(30) NOT NULL DEFAULT 'STANDARD'
                        CHECK (tax_treatment IN ('STANDARD','EXEMPT','NIL','ZERO_RATED','RCM')),
    effective_from      date NOT NULL,
    effective_until     date,
    source_reference    varchar(300),
    verification_status varchar(30) NOT NULL DEFAULT 'NOT_VERIFIED'
                        CHECK (verification_status IN ('NOT_VERIFIED','FORMAT_VALIDATED','VERIFIED','INVALID')),
    status              varchar(20) NOT NULL DEFAULT 'DRAFT'
                        CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','ACTIVE','EXPIRED','DISABLED')),
    created_by          uuid,
    approved_by         uuid,
    approved_at         timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    CHECK (effective_until IS NULL OR effective_until >= effective_from)
);
CREATE INDEX IF NOT EXISTS idx_grm_dates ON gst_rate_master (company_id, effective_from, effective_until);

-- ============================ product tax classification ============================
CREATE TABLE IF NOT EXISTS gst_product_tax_class (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    product_id     uuid NOT NULL REFERENCES products(id),
    hsn_code       varchar(8) NOT NULL,
    classification varchar(20) NOT NULL DEFAULT 'STANDARD'
                   CHECK (classification IN ('STANDARD','EXEMPT','NIL','ZERO_RATED','RCM')),
    rate_id        uuid REFERENCES gst_rate_master(id),
    cess_pct       numeric(6,3) NOT NULL DEFAULT 0,
    effective_from date NOT NULL,
    effective_until date,
    notes          varchar(300),
    created_by     uuid,
    created_at     timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, product_id, effective_from)
);
CREATE INDEX IF NOT EXISTS idx_gptc_product ON gst_product_tax_class (product_id, effective_from);

-- ============================ invoice tax snapshots (immutable) ============================
CREATE TABLE IF NOT EXISTS gst_invoice_snapshots (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    source_type       varchar(30) NOT NULL
                      CHECK (source_type IN ('POS_SALE','WHOLESALE_INVOICE','ECOMMERCE','SALES_CREDIT_NOTE','SALES_DEBIT_NOTE','PURCHASE')),
    source_id         uuid NOT NULL,
    document_no       varchar(40) NOT NULL,
    document_date     date NOT NULL,
    registration_id   uuid REFERENCES gst_registrations(id),
    supplier_gstin    varchar(15),
    customer_gstin    varchar(15),
    customer_name     varchar(160),
    supply_type       varchar(10) NOT NULL CHECK (supply_type IN ('B2B','B2C','EXPORT','NIL')),
    pos_state_code    varchar(2) NOT NULL,
    home_state_code   varchar(2),
    reverse_charge    boolean NOT NULL DEFAULT false,
    taxable_value     numeric(18,4) NOT NULL CHECK (taxable_value >= 0),
    discount_value    numeric(18,4) NOT NULL DEFAULT 0,
    cgst              numeric(18,4) NOT NULL DEFAULT 0,
    sgst              numeric(18,4) NOT NULL DEFAULT 0,
    igst              numeric(18,4) NOT NULL DEFAULT 0,
    cess              numeric(18,4) NOT NULL DEFAULT 0,
    invoice_total     numeric(18,4) NOT NULL,
    round_off         numeric(18,4) NOT NULL DEFAULT 0,
    e_invoice_status  varchar(20) NOT NULL DEFAULT 'NOT_REQUIRED'
                      CHECK (e_invoice_status IN ('NOT_REQUIRED','ELIGIBLE','REQUESTED','GENERATED','FAILED','CANCELLED')),
    return_period     varchar(10) NOT NULL,
    voucher_id        uuid REFERENCES journal_vouchers(id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source_type, source_id),
    UNIQUE (company_id, source_type, document_no)
);
CREATE INDEX IF NOT EXISTS idx_gis_date ON gst_invoice_snapshots (company_id, document_date);
CREATE INDEX IF NOT EXISTS idx_gis_period ON gst_invoice_snapshots (company_id, return_period);
CREATE INDEX IF NOT EXISTS idx_gis_customer ON gst_invoice_snapshots (customer_gstin);

CREATE TABLE IF NOT EXISTS gst_tax_line_items (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    snapshot_id   uuid NOT NULL REFERENCES gst_invoice_snapshots(id),
    line_no       int NOT NULL,
    hsn_code      varchar(8),
    description   varchar(200),
    qty           numeric(14,4) NOT NULL DEFAULT 1,
    uom           varchar(12) NOT NULL DEFAULT 'NOS',
    unit_rate     numeric(18,4) NOT NULL DEFAULT 0,
    discount      numeric(18,4) NOT NULL DEFAULT 0,
    taxable_value numeric(18,4) NOT NULL CHECK (taxable_value >= 0),
    rate_pct      numeric(6,3) NOT NULL DEFAULT 0,
    cgst          numeric(18,4) NOT NULL DEFAULT 0,
    sgst          numeric(18,4) NOT NULL DEFAULT 0,
    igst          numeric(18,4) NOT NULL DEFAULT 0,
    cess          numeric(18,4) NOT NULL DEFAULT 0,
    pos_state_code varchar(2),
    created_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (snapshot_id, line_no)
);

-- ============================ purchase records / ITC ledger ============================
CREATE TABLE IF NOT EXISTS gst_purchase_records (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          uuid NOT NULL REFERENCES companies(id),
    supplier_id         uuid REFERENCES suppliers(id),
    supplier_gstin      varchar(15),
    supplier_invoice_no varchar(60) NOT NULL,
    supplier_invoice_date date NOT NULL,
    grn_id              uuid,
    source_id           uuid,
    hsn_summary         varchar(200),
    taxable_value       numeric(18,4) NOT NULL CHECK (taxable_value >= 0),
    cgst                numeric(18,4) NOT NULL DEFAULT 0,
    sgst                numeric(18,4) NOT NULL DEFAULT 0,
    igst                numeric(18,4) NOT NULL DEFAULT 0,
    cess                numeric(18,4) NOT NULL DEFAULT 0,
    reverse_charge      boolean NOT NULL DEFAULT false,
    itc_eligibility     varchar(30) NOT NULL DEFAULT 'PENDING_VERIFICATION'
                        CHECK (itc_eligibility IN ('ELIGIBLE','INELIGIBLE','BLOCKED','REVERSAL_REQUIRED','PENDING_VERIFICATION','NOT_APPLICABLE')),
    itc_reviewed_by     uuid,
    itc_reviewed_at     timestamptz,
    itc_review_note     varchar(300),
    voucher_id          uuid REFERENCES journal_vouchers(id),
    recon_status        varchar(30) NOT NULL DEFAULT 'NOT_RECONCILED'
                        CHECK (recon_status IN ('NOT_RECONCILED','MATCHED','PARTIALLY_MATCHED','VALUE_MISMATCH','TAX_MISMATCH')),
    return_period       varchar(10) NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    version             bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, supplier_gstin, supplier_invoice_no)
);
CREATE INDEX IF NOT EXISTS idx_gpr_date ON gst_purchase_records (company_id, supplier_invoice_date);

-- ============================ adjustment documents ============================
CREATE TABLE IF NOT EXISTS gst_adjustment_documents (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    doc_kind       varchar(20) NOT NULL
                   CHECK (doc_kind IN ('SALES_CREDIT_NOTE','SALES_DEBIT_NOTE','PURCHASE_CREDIT_NOTE','PURCHASE_DEBIT_NOTE')),
    doc_no         varchar(40) NOT NULL,
    doc_date       date NOT NULL,
    source_type    varchar(40) NOT NULL,
    source_id      uuid NOT NULL,
    original_document_no varchar(40),
    original_document_date date,
    reason         varchar(300),
    taxable_value  numeric(18,4) NOT NULL CHECK (taxable_value >= 0),
    cgst           numeric(18,4) NOT NULL DEFAULT 0,
    sgst           numeric(18,4) NOT NULL DEFAULT 0,
    igst           numeric(18,4) NOT NULL DEFAULT 0,
    cess           numeric(18,4) NOT NULL DEFAULT 0,
    total          numeric(18,4) NOT NULL,
    voucher_id     uuid REFERENCES journal_vouchers(id),
    return_period  varchar(10) NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, doc_kind, doc_no),
    UNIQUE (source_type, source_id, doc_kind)
);

-- ============================ return periods + records ============================
CREATE TABLE IF NOT EXISTS gst_return_periods (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    registration_id  uuid REFERENCES gst_registrations(id),
    return_type      varchar(10) NOT NULL CHECK (return_type IN ('GSTR1','GSTR3B','GSTR9','GSTR2B')),
    period           varchar(10) NOT NULL,
    status           varchar(30) NOT NULL DEFAULT 'DRAFT'
                     CHECK (status IN ('DRAFT','DATA_AGGREGATED','VALIDATION_FAILED','READY_FOR_REVIEW','APPROVED','EXPORTED','FILING_PENDING','FILED','FILED_WITH_ERROR')),
    prepared_at      timestamptz,
    prepared_by      uuid,
    approved_by      uuid,
    approved_at      timestamptz,
    exported_at      timestamptz,
    filing_confirmation_ref varchar(100),
    filed_at         timestamptz,
    filed_by         uuid,
    notes            varchar(300),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    version          bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, registration_id, return_type, period)
);

CREATE TABLE IF NOT EXISTS gst_return_records (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    period_id   uuid NOT NULL REFERENCES gst_return_periods(id),
    section     varchar(40) NOT NULL,
    payload     jsonb NOT NULL,
    row_count   int NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint NOT NULL DEFAULT 0,
    UNIQUE (period_id, section)
);

CREATE TABLE IF NOT EXISTS gst_return_validations (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    period_id   uuid NOT NULL REFERENCES gst_return_periods(id),
    severity    varchar(10) NOT NULL CHECK (severity IN ('CRITICAL','HIGH','MEDIUM','LOW')),
    code        varchar(60) NOT NULL,
    message     varchar(400) NOT NULL,
    resolved    boolean NOT NULL DEFAULT false,
    resolved_note varchar(300),
    resolved_by   uuid,
    resolved_at   timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_grv_period ON gst_return_validations (period_id, resolved);

-- ============================ GSTR-2B import + reconciliation ============================
CREATE TABLE IF NOT EXISTS gst_2b_imports (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    period       varchar(10) NOT NULL,
    file_name    varchar(200),
    file_hash    varchar(64) NOT NULL,
    record_count int NOT NULL DEFAULT 0,
    imported_by  uuid,
    created_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, file_hash)
);

CREATE TABLE IF NOT EXISTS gst_2b_records (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     uuid NOT NULL REFERENCES companies(id),
    import_id      uuid NOT NULL REFERENCES gst_2b_imports(id),
    supplier_gstin varchar(15) NOT NULL,
    supplier_name  varchar(160),
    invoice_no     varchar(60) NOT NULL,
    invoice_date   date NOT NULL,
    taxable_value  numeric(18,4) NOT NULL,
    cgst           numeric(18,4) NOT NULL DEFAULT 0,
    sgst           numeric(18,4) NOT NULL DEFAULT 0,
    igst           numeric(18,4) NOT NULL DEFAULT 0,
    cess           numeric(18,4) NOT NULL DEFAULT 0,
    itc_available  boolean NOT NULL DEFAULT true,
    reverse_charge boolean NOT NULL DEFAULT false,
    raw            jsonb NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    UNIQUE (import_id, supplier_gstin, invoice_no, invoice_date)
);

CREATE TABLE IF NOT EXISTS gst_reconciliation_records (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         uuid NOT NULL REFERENCES companies(id),
    period             varchar(10) NOT NULL,
    purchase_record_id uuid REFERENCES gst_purchase_records(id),
    b2b_record_id      uuid REFERENCES gst_2b_records(id),
    match_status       varchar(30) NOT NULL
                       CHECK (match_status IN ('MATCHED','PARTIALLY_MATCHED','MISSING_IN_BOOKS','MISSING_IN_2B','VALUE_MISMATCH','TAX_MISMATCH','DUPLICATE','PENDING_REVIEW')),
    value_diff         numeric(18,4) NOT NULL DEFAULT 0,
    tax_diff           numeric(18,4) NOT NULL DEFAULT 0,
    notes              varchar(300),
    resolved_by        uuid,
    resolved_at        timestamptz,
    resolution_note    varchar(300),
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    version            bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, period, purchase_record_id, b2b_record_id)
);
CREATE INDEX IF NOT EXISTS idx_grr_status ON gst_reconciliation_records (company_id, period, match_status);

-- ============================ e-invoice records ============================
CREATE TABLE IF NOT EXISTS gst_einvoice_records (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    snapshot_id   uuid NOT NULL UNIQUE REFERENCES gst_invoice_snapshots(id),
    status        varchar(20) NOT NULL DEFAULT 'NOT_CONFIGURED'
                  CHECK (status IN ('NOT_CONFIGURED','ELIGIBLE','REQUESTED','GENERATED','FAILED','CANCELLED')),
    irn           varchar(64),
    ack_no        varchar(30),
    ack_date      timestamptz,
    signed_qr     text,
    signed_invoice text,
    irp_response  jsonb,
    error_message varchar(400),
    requested_by  uuid,
    requested_at  timestamptz,
    cancelled_at  timestamptz,
    cancel_reason varchar(300),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0
);

-- ============================ e-way bill records ============================
CREATE TABLE IF NOT EXISTS gst_ewaybill_records (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    source_type      varchar(40),
    source_id        uuid,
    doc_type         varchar(20),
    doc_no           varchar(40),
    doc_date         date,
    from_gstin       varchar(15),
    from_location    varchar(200),
    to_gstin         varchar(15),
    to_location      varchar(200),
    goods_description varchar(200),
    hsn              varchar(8),
    qty              numeric(14,4),
    value            numeric(18,4),
    transporter_id   varchar(20),
    transport_mode   varchar(20),
    vehicle_no       varchar(20),
    distance_km      int,
    validity_until   timestamptz,
    status           varchar(20) NOT NULL DEFAULT 'NOT_CONFIGURED'
                     CHECK (status IN ('NOT_CONFIGURED','ELIGIBLE','REQUESTED','GENERATED','FAILED','CANCELLED','EXPIRED','UPDATED')),
    ewb_no           varchar(20),
    generated_at     timestamptz,
    error_message    varchar(400),
    portal_response  jsonb,
    created_by       uuid,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    version          bigint NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_gewb_source ON gst_ewaybill_records (source_type, source_id);

-- ============================ compliance issues ============================
CREATE TABLE IF NOT EXISTS gst_compliance_issues (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id           uuid NOT NULL REFERENCES companies(id),
    severity             varchar(10) NOT NULL CHECK (severity IN ('CRITICAL','HIGH','MEDIUM','LOW')),
    issue_type           varchar(60) NOT NULL,
    source_type          varchar(40),
    source_id            uuid,
    source_ref           varchar(80),
    description          varchar(400) NOT NULL,
    suggested_resolution varchar(400),
    status               varchar(20) NOT NULL DEFAULT 'OPEN'
                         CHECK (status IN ('OPEN','IN_PROGRESS','RESOLVED','WAIVED')),
    assigned_to          uuid,
    resolved_by          uuid,
    resolved_at          timestamptz,
    resolution_note      varchar(300),
    period               varchar(10),
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    version              bigint NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_gci_status ON gst_compliance_issues (company_id, status);
CREATE INDEX IF NOT EXISTS idx_gci_period ON gst_compliance_issues (company_id, period);

-- ============================ GST account mappings ============================
CREATE TABLE IF NOT EXISTS gst_account_mappings (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id   uuid NOT NULL REFERENCES companies(id),
    mapping_key  varchar(40) NOT NULL,
    account_code varchar(20) NOT NULL,
    updated_by   uuid,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    version      bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, mapping_key)
);
