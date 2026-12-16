-- V17: Phase 7 — Finance & Accounting (double-entry GL, vouchers, periods, bank, expenses, fixed assets, outbox)
-- Additive only: no Phase 1-6 tables are altered destructively.

-- ============================ finance settings ============================
CREATE TABLE IF NOT EXISTS finance_settings (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id              uuid NOT NULL UNIQUE REFERENCES companies(id),
    fy_start_month          smallint NOT NULL DEFAULT 4 CHECK (fy_start_month BETWEEN 1 AND 12),
    fy_start_day            smallint  NOT NULL DEFAULT 1 CHECK (fy_start_day BETWEEN 1 AND 28),
    default_cash_account    varchar(20) NOT NULL,
    default_bank_account    varchar(20) NOT NULL,
    default_sales_retail    varchar(20) NOT NULL,
    default_sales_wholesale varchar(20) NOT NULL,
    default_sales_online    varchar(20) NOT NULL,
    default_inventory_account varchar(20) NOT NULL,
    default_ar_account      varchar(20) NOT NULL,
    default_ap_account      varchar(20) NOT NULL,
    default_expense_account varchar(20) NOT NULL,
    default_cogs_account    varchar(20) NOT NULL,
    default_rounding_account varchar(20) NOT NULL,
    grn_clearing_account    varchar(20) NOT NULL,
    pg_clearing_account     varchar(20) NOT NULL,
    marketplace_receivable_account varchar(20) NOT NULL,
    marketplace_fee_account varchar(20) NOT NULL,
    gateway_fee_account     varchar(20) NOT NULL,
    customer_advances_account varchar(20) NOT NULL,
    accumulated_dep_account varchar(20) NOT NULL,
    output_cgst_account     varchar(20) NOT NULL,
    output_sgst_account     varchar(20) NOT NULL,
    output_igst_account     varchar(20) NOT NULL,
    input_cgst_account      varchar(20) NOT NULL,
    input_sgst_account      varchar(20) NOT NULL,
    input_igst_account      varchar(20) NOT NULL,
    sales_returns_account   varchar(20) NOT NULL,
    sales_discounts_account varchar(20) NOT NULL,
    owner_capital_account   varchar(20) NOT NULL,
    drawings_account        varchar(20) NOT NULL,
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    version                 bigint NOT NULL DEFAULT 0
);

-- ============================ chart of accounts ============================
CREATE TABLE IF NOT EXISTS chart_of_accounts (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    code        varchar(20) NOT NULL,
    name        varchar(120) NOT NULL,
    account_type varchar(10) NOT NULL CHECK (account_type IN ('ASSET','LIABILITY','EQUITY','INCOME','EXPENSE')),
    parent_id   uuid REFERENCES chart_of_accounts(id),
    is_group    boolean NOT NULL DEFAULT false,
    is_system   boolean NOT NULL DEFAULT false,
    active      boolean NOT NULL DEFAULT true,
    description varchar(300),
    created_by  uuid,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, code)
);
CREATE INDEX IF NOT EXISTS idx_coa_parent ON chart_of_accounts (parent_id);
CREATE INDEX IF NOT EXISTS idx_coa_company ON chart_of_accounts (company_id, account_type, active);

-- ============================ accounting periods ============================
CREATE TABLE IF NOT EXISTS accounting_periods (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    fy_label      varchar(20) NOT NULL,
    period_no     smallint NOT NULL CHECK (period_no BETWEEN 1 AND 12),
    period_name   varchar(20) NOT NULL,
    start_date    date NOT NULL,
    end_date      date NOT NULL,
    status        varchar(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
    closed_at     timestamptz,
    closed_by     uuid,
    reopened_at   timestamptz,
    reopened_by   uuid,
    reopen_reason varchar(300),
    created_at    timestamptz NOT NULL DEFAULT now(),
    CHECK (end_date >= start_date),
    UNIQUE (company_id, start_date),
    UNIQUE (company_id, fy_label, period_no)
);
CREATE INDEX IF NOT EXISTS idx_period_company_dates ON accounting_periods (company_id, start_date, end_date);

-- ============================ journal vouchers ============================
CREATE TABLE IF NOT EXISTS journal_vouchers (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    voucher_no    varchar(30) NOT NULL,
    voucher_type  varchar(5) NOT NULL CHECK (voucher_type IN ('JV','PV','RV','CV','OB','EX','DEP')),
    voucher_date  date NOT NULL,
    reference_no  varchar(60),
    narration     text,
    status        varchar(20) NOT NULL DEFAULT 'DRAFT'
                  CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','POSTED','REVERSED','REJECTED')),
    reversal_of_id uuid REFERENCES journal_vouchers(id),
    source_type   varchar(40),
    source_id     uuid,
    total_debit   numeric(18,4) NOT NULL DEFAULT 0 CHECK (total_debit >= 0),
    total_credit  numeric(18,4) NOT NULL DEFAULT 0 CHECK (total_credit >= 0),
    created_by    uuid,
    submitted_by  uuid,
    approved_by   uuid,
    posted_by     uuid,
    reversed_by   uuid,
    posted_at     timestamptz,
    reversed_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, voucher_no)
);
CREATE INDEX IF NOT EXISTS idx_jv_company_status ON journal_vouchers (company_id, status);
CREATE INDEX IF NOT EXISTS idx_jv_company_date ON journal_vouchers (company_id, voucher_date);
CREATE INDEX IF NOT EXISTS idx_jv_source ON journal_vouchers (source_type, source_id);
CREATE INDEX IF NOT EXISTS idx_jv_reversal_of ON journal_vouchers (reversal_of_id);

CREATE TABLE IF NOT EXISTS journal_voucher_lines (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    voucher_id  uuid NOT NULL REFERENCES journal_vouchers(id) ON DELETE CASCADE,
    line_no     int NOT NULL,
    account_id  uuid NOT NULL REFERENCES chart_of_accounts(id),
    debit       numeric(18,4) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit      numeric(18,4) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    description varchar(200),
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK ((debit > 0) <> (credit > 0)),  -- exactly one side positive per line
    UNIQUE (voucher_id, line_no)
);
CREATE INDEX IF NOT EXISTS idx_jvl_account ON journal_voucher_lines (account_id);

-- ============================ general ledger (immutable) ============================
CREATE TABLE IF NOT EXISTS general_ledger_entries (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    voucher_id  uuid NOT NULL REFERENCES journal_vouchers(id),
    line_id     uuid NOT NULL REFERENCES journal_voucher_lines(id),
    account_id  uuid NOT NULL REFERENCES chart_of_accounts(id),
    entry_date  date NOT NULL,
    debit       numeric(18,4) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit      numeric(18,4) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    source_type varchar(40),
    source_id   uuid,
    period_id   uuid REFERENCES accounting_periods(id),
    posted_by   uuid,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_gle_account_date ON general_ledger_entries (account_id, entry_date);
CREATE INDEX IF NOT EXISTS idx_gle_company_date ON general_ledger_entries (company_id, entry_date);
CREATE INDEX IF NOT EXISTS idx_gle_source ON general_ledger_entries (source_type, source_id);
CREATE INDEX IF NOT EXISTS idx_gle_voucher ON general_ledger_entries (voucher_id);

-- Posted accounting history is immutable at the database level; corrections are reversal vouchers.
CREATE OR REPLACE FUNCTION forbid_gl_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'general_ledger_entries is immutable — post a reversal voucher instead';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS gl_immutable ON general_ledger_entries;
CREATE TRIGGER gl_immutable
    BEFORE UPDATE OR DELETE ON general_ledger_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_gl_mutation();

-- ============================ accounting outbox ============================
CREATE TABLE IF NOT EXISTS accounting_events (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    source_type     varchar(40) NOT NULL,
    source_id       uuid NOT NULL,
    event_type      varchar(50) NOT NULL,
    idempotency_key varchar(150) NOT NULL,
    payload         jsonb NOT NULL,
    status          varchar(20) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING','PROCESSING','PROCESSED','FAILED','DEAD_LETTER')),
    attempts        int NOT NULL DEFAULT 0,
    last_error      text,
    voucher_id      uuid REFERENCES journal_vouchers(id),
    claimed_at      timestamptz,
    processed_at    timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_ae_status ON accounting_events (status, created_at);
CREATE INDEX IF NOT EXISTS idx_ae_source ON accounting_events (source_type, source_id);

-- ============================ accounting source mappings ============================
CREATE TABLE IF NOT EXISTS accounting_source_mappings (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    source_type varchar(40) NOT NULL,
    event_type  varchar(50) NOT NULL,
    account_code varchar(20),              -- override for the engine's default account of this slot
    slot        varchar(40),               -- engine slot name (e.g. 'INVENTORY','AR','CASH')
    active      boolean NOT NULL DEFAULT true,
    updated_by  uuid,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, source_type, event_type, slot)
);

-- Phase 7 sale costing events extend the Phase 3 costing history vocabulary
ALTER TABLE variant_cost_history DROP CONSTRAINT variant_cost_history_event_type_check;
ALTER TABLE variant_cost_history ADD CONSTRAINT variant_cost_history_event_type_check
    CHECK (event_type IN ('GRN_POST','LAND_COST','PURCHASE_RETURN','COST_ADJ','SALE_ISSUE','SALE_RESTOCK'));

-- ============================ bank / cash accounts ============================
CREATE TABLE IF NOT EXISTS bank_accounts (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       uuid NOT NULL REFERENCES companies(id),
    name             varchar(80) NOT NULL,
    kind             varchar(10) NOT NULL CHECK (kind IN ('CASH','BANK')),
    gl_account_id    uuid NOT NULL REFERENCES chart_of_accounts(id),
    bank_name        varchar(80),
    account_no_masked varchar(30),
    ifsc_masked      varchar(15),
    upi_id           varchar(60),
    active           boolean NOT NULL DEFAULT true,
    notes            varchar(300),
    created_by       uuid,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    version          bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, gl_account_id)
);

-- ============================ bank statements + reconciliation ============================
CREATE TABLE IF NOT EXISTS bank_statement_imports (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    bank_account_id uuid NOT NULL REFERENCES bank_accounts(id),
    file_name       varchar(200) NOT NULL,
    file_hash       varchar(64) NOT NULL,
    line_count      int NOT NULL DEFAULT 0,
    imported_by     uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, file_hash)          -- duplicate import detection
);

CREATE TABLE IF NOT EXISTS bank_statement_lines (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    import_id       uuid NOT NULL REFERENCES bank_statement_imports(id),
    bank_account_id uuid NOT NULL REFERENCES bank_accounts(id),
    line_no         int NOT NULL,
    txn_date        date NOT NULL,
    description     varchar(300),
    ref_no          varchar(60),
    amount          numeric(18,4) NOT NULL CHECK (amount <> 0),   -- signed: + inflow to bank, − outflow
    status          varchar(20) NOT NULL DEFAULT 'UNMATCHED'
                    CHECK (status IN ('UNMATCHED','SUGGESTED','MATCHED','RECONCILED','IGNORED')),
    ignore_reason   varchar(300),
    line_hash       varchar(64) NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (import_id, line_no),
    UNIQUE (bank_account_id, line_hash)     -- duplicate statement line detection
);
CREATE INDEX IF NOT EXISTS idx_bsl_bank_status ON bank_statement_lines (bank_account_id, status, txn_date);

CREATE TABLE IF NOT EXISTS bank_reconciliations (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        uuid NOT NULL REFERENCES companies(id),
    bank_account_id   uuid NOT NULL REFERENCES bank_accounts(id),
    statement_line_id uuid NOT NULL UNIQUE REFERENCES bank_statement_lines(id),
    voucher_id        uuid REFERENCES journal_vouchers(id),
    gl_entry_id       uuid REFERENCES general_ledger_entries(id),
    status            varchar(20) NOT NULL DEFAULT 'MATCHED'
                      CHECK (status IN ('SUGGESTED','MATCHED','RECONCILED','IGNORED')),
    note              varchar(300),
    matched_by        uuid,
    matched_at        timestamptz NOT NULL DEFAULT now(),
    created_at        timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_rec_bank ON bank_reconciliations (bank_account_id, status);

-- ============================ expenses ============================
CREATE TABLE IF NOT EXISTS expense_records (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id    uuid NOT NULL REFERENCES companies(id),
    expense_no    varchar(30) NOT NULL,
    category      varchar(60),
    account_id    uuid NOT NULL REFERENCES chart_of_accounts(id),
    payee         varchar(120),
    amount        numeric(18,4) NOT NULL CHECK (amount > 0),
    payment_mode  varchar(10) NOT NULL DEFAULT 'CREDIT' CHECK (payment_mode IN ('CASH','BANK','CREDIT')),
    bank_account_id uuid REFERENCES bank_accounts(id),
    expense_date  date NOT NULL,
    due_date      date,
    reference_no  varchar(60),
    description   varchar(300),
    status        varchar(20) NOT NULL DEFAULT 'DRAFT'
                  CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','POSTED','PARTIALLY_PAID','PAID','REJECTED')),
    voucher_id    uuid REFERENCES journal_vouchers(id),
    approved_by   uuid,
    posted_by     uuid,
    created_by    uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, expense_no)
);
CREATE INDEX IF NOT EXISTS idx_exp_company_status ON expense_records (company_id, status);
CREATE INDEX IF NOT EXISTS idx_exp_date ON expense_records (company_id, expense_date);

-- ============================ fixed assets ============================
CREATE TABLE IF NOT EXISTS fixed_assets (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      uuid NOT NULL REFERENCES companies(id),
    asset_code      varchar(30) NOT NULL,
    name            varchar(120) NOT NULL,
    category        varchar(60),
    gl_account_id   uuid NOT NULL REFERENCES chart_of_accounts(id),
    purchase_date   date NOT NULL,
    purchase_value  numeric(18,4) NOT NULL CHECK (purchase_value > 0),
    residual_value  numeric(18,4) NOT NULL DEFAULT 0 CHECK (residual_value >= 0),
    useful_life_months int NOT NULL CHECK (useful_life_months > 0),
    method          varchar(20) NOT NULL DEFAULT 'STRAIGHT_LINE',
    location        varchar(120),
    status          varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','DISPOSED')),
    disposed_at     date,
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0,
    UNIQUE (company_id, asset_code),
    CHECK (residual_value < purchase_value)
);

CREATE TABLE IF NOT EXISTS depreciation_schedules (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id  uuid NOT NULL REFERENCES companies(id),
    asset_id    uuid NOT NULL REFERENCES fixed_assets(id),
    period_start date NOT NULL,
    amount      numeric(18,4) NOT NULL CHECK (amount >= 0),
    status      varchar(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','POSTED','SKIPPED')),
    voucher_id  uuid REFERENCES journal_vouchers(id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (asset_id, period_start)
);
