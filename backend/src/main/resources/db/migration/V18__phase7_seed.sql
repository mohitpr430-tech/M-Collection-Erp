-- ============================================================================
-- M COLLECTION ERP — V18: Phase 7 seed
-- 15 accounting permissions, ACCOUNTANT / FINANCE_VIEWER roles + grants,
-- default chart of accounts (system-critical protected), finance settings,
-- source-mapping defaults, voucher numbering series.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('ACCOUNTING_VIEW','ACCOUNTING','Use the finance module and view ledgers'),
    ('ACCOUNTING_SETTINGS_MANAGE','ACCOUNTING','Manage finance settings and account mappings'),
    ('CHART_OF_ACCOUNTS_MANAGE','ACCOUNTING','Create and edit chart of accounts'),
    ('JOURNAL_CREATE','ACCOUNTING','Create draft journal vouchers'),
    ('JOURNAL_APPROVE','ACCOUNTING','Submit/approve vouchers for posting'),
    ('JOURNAL_POST','ACCOUNTING','Post approved vouchers to the general ledger'),
    ('JOURNAL_REVERSE','ACCOUNTING','Post reversal vouchers for posted entries'),
    ('BANK_VIEW','ACCOUNTING','View cash/bank books and statements'),
    ('BANK_RECONCILE','ACCOUNTING','Import statements and reconcile bank ledgers'),
    ('EXPENSE_CREATE','ACCOUNTING','Create expense claims'),
    ('EXPENSE_APPROVE','ACCOUNTING','Approve expense claims'),
    ('EXPENSE_POST','ACCOUNTING','Post approved expenses and record payments'),
    ('FINANCIAL_REPORT_VIEW','ACCOUNTING','View financial statements and registers'),
    ('ACCOUNTING_PERIOD_CLOSE','ACCOUNTING','Close accounting periods'),
    ('ACCOUNTING_PERIOD_REOPEN','ACCOUNTING','Reopen closed periods with approval')
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------------- roles
INSERT INTO roles (code, name, description, is_system)
VALUES ('ACCOUNTANT', 'Accountant', 'Double-entry accounting: chart of accounts, vouchers, bank, expenses, periods', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('FINANCE_VIEWER', 'Finance Viewer', 'Read-only access to financial ledgers, books and reports', true)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------- role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything accounting
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR') AND p.module = 'ACCOUNTING'
ON CONFLICT DO NOTHING;

-- ACCOUNTANT: full operational accounting (reopen excluded — owner/auditor action)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'ACCOUNTING_VIEW','ACCOUNTING_SETTINGS_MANAGE','CHART_OF_ACCOUNTS_MANAGE',
    'JOURNAL_CREATE','JOURNAL_APPROVE','JOURNAL_POST','JOURNAL_REVERSE',
    'BANK_VIEW','BANK_RECONCILE','EXPENSE_CREATE','EXPENSE_APPROVE','EXPENSE_POST',
    'FINANCIAL_REPORT_VIEW','ACCOUNTING_PERIOD_CLOSE'])
WHERE r.code = 'ACCOUNTANT'
ON CONFLICT DO NOTHING;

-- FINANCE_VIEWER: read-only
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'ACCOUNTING_VIEW','BANK_VIEW','FINANCIAL_REPORT_VIEW'])
WHERE r.code = 'FINANCE_VIEWER'
ON CONFLICT DO NOTHING;

-- FINANCE_MANAGER (Phase 5 receivables role): financial visibility
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'ACCOUNTING_VIEW','FINANCIAL_REPORT_VIEW','BANK_VIEW'])
WHERE r.code = 'FINANCE_MANAGER'
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------ chart of accounts
INSERT INTO chart_of_accounts (company_id, code, name, account_type, is_group, is_system, description)
SELECT c.id, a.code, a.name, a.atype, a.is_group, a.is_sys, a.descr
FROM companies c, (VALUES
        ('1000','Assets','ASSET',true,false,'All asset accounts'),
        ('1010','Cash in Hand','ASSET',false,true,'Physical cash / POS counter float'),
        ('1011','Cash Counter - POS','ASSET',false,false,'POS drawer cash'),
        ('1020','Bank Accounts','ASSET',true,false,'All bank accounts'),
        ('1021','Bank - Primary','ASSET',false,true,'Primary current account'),
        ('1030','Accounts Receivable','ASSET',false,true,'Wholesale/customer invoices control'),
        ('1040','Inventory Asset','ASSET',false,true,'Perpetual inventory at weighted average cost'),
        ('1050','Security Deposits','ASSET',false,false,'Deposits paid (landlord, vendors)'),
        ('1060','Prepaid Expenses','ASSET',false,false,'Rent/insurance paid in advance'),
        ('1070','Input Tax Receivable','ASSET',true,false,'GST input credit (Phase 8 engine)'),
        ('1071','Input CGST','ASSET',false,true,'Input CGST (placeholder — Phase 8)'),
        ('1072','Input SGST','ASSET',false,true,'Input SGST (placeholder — Phase 8)'),
        ('1073','Input IGST','ASSET',false,true,'Input IGST (placeholder — Phase 8)'),
        ('1080','Fixed Assets','ASSET',true,false,'Property, plant and equipment'),
        ('1081','Computer & Office Equipment','ASSET',false,false,''),
        ('1082','Furniture & Fixtures','ASSET',false,false,''),
        ('1083','Plant & Machinery','ASSET',false,false,''),
        ('1089','Accumulated Depreciation','ASSET',false,true,'Contra-asset depreciation reserve'),
        ('1090','Marketplace Receivable','ASSET',false,true,'Settlements due from marketplaces'),
        ('1091','Payment Gateway Clearing','ASSET',false,true,'UPI/card collections awaiting settlement'),
        ('2000','Liabilities','LIABILITY',true,false,'All liability accounts'),
        ('2010','Accounts Payable','LIABILITY',false,true,'Supplier invoices control'),
        ('2015','GRN Clearing','LIABILITY',false,true,'Goods received not yet invoiced'),
        ('2020','Customer Advances','LIABILITY',false,true,'Verified receipts not yet allocated'),
        ('2030','Outstanding Expenses','LIABILITY',false,false,'Accrued unpaid expenses'),
        ('2040','Output Tax Payable','LIABILITY',true,false,'GST output (Phase 8 engine)'),
        ('2041','Output CGST','LIABILITY',false,true,'Output CGST (placeholder — Phase 8)'),
        ('2042','Output SGST','LIABILITY',false,true,'Output SGST (placeholder — Phase 8)'),
        ('2043','Output IGST','LIABILITY',false,true,'Output IGST (placeholder — Phase 8)'),
        ('2050','Short-Term Loans','LIABILITY',false,false,'Loans under 12 months'),
        ('2060','Long-Term Loans','LIABILITY',false,false,'Loans over 12 months'),
        ('3000','Equity','EQUITY',true,false,'Owner equity accounts'),
        ('3100','Owner Capital','EQUITY',false,true,'Capital introduced'),
        ('3200','Drawings','EQUITY',false,false,'Owner withdrawals'),
        ('3300','Retained Earnings','EQUITY',false,true,'Prior-year accumulated profit'),
        ('3400','Current Year Profit/Loss','EQUITY',false,true,'Current-year result (report-computed)'),
        ('4000','Income','INCOME',true,false,'All income accounts'),
        ('4100','Retail Sales','INCOME',false,true,'POS retail revenue'),
        ('4110','Wholesale Sales','INCOME',false,true,'B2B revenue'),
        ('4120','Online Sales','INCOME',false,true,'E-commerce revenue'),
        ('4200','Sales Returns','INCOME',false,true,'Contra-income: returns (posted as debit)'),
        ('4300','Sales Discounts','INCOME',false,false,'Contra-income: discounts (posted as debit)'),
        ('4900','Other Operating Income','INCOME',false,false,''),
        ('4910','Interest Received','INCOME',false,false,'Bank interest'),
        ('5000','Expenses','EXPENSE',true,false,'All expense accounts'),
        ('5100','Cost of Goods Sold','EXPENSE',false,true,'COGS at weighted average cost'),
        ('5110','Purchase-Related Expenses','EXPENSE',false,false,'Freight, loading, purchase charges'),
        ('5201','Rent','EXPENSE',false,false,''),
        ('5202','Electricity','EXPENSE',false,false,''),
        ('5203','Salary','EXPENSE',false,false,''),
        ('5204','Internet','EXPENSE',false,false,''),
        ('5205','Packaging','EXPENSE',false,false,''),
        ('5206','Marketing','EXPENSE',false,false,''),
        ('5207','Transportation','EXPENSE',false,false,''),
        ('5208','Marketplace Fees','EXPENSE',false,true,'Commission and marketplace charges'),
        ('5209','Payment Gateway Charges','EXPENSE',false,true,'Gateway/MDR fees'),
        ('5210','Bank Charges','EXPENSE',false,false,''),
        ('5211','Repair & Maintenance','EXPENSE',false,false,''),
        ('5212','Depreciation','EXPENSE',false,true,'Depreciation charge'),
        ('5290','Other Expenses','EXPENSE',false,true,'Miscellaneous operating expenses'),
        ('5990','Rounding Differences','EXPENSE',false,true,'Rounding adjustments')
    ) AS a(code,name,atype,is_group,is_sys,descr)
WHERE c.code = 'MC'
ON CONFLICT (company_id, code) DO NOTHING;

-- parent links (codes → group parents)
UPDATE chart_of_accounts ch
SET parent_id = p.id
FROM chart_of_accounts p
WHERE ch.company_id = p.company_id
  AND ch.parent_id IS NULL AND NOT ch.is_group
  AND (
       (p.code='1000' AND ch.code IN ('1010','1011','1021','1030','1040','1050','1060','1090','1091'))
    OR (p.code='1020' AND ch.code='1021')
    OR (p.code='1070' AND ch.code IN ('1071','1072','1073'))
    OR (p.code='1080' AND ch.code IN ('1081','1082','1083','1089'))
    OR (p.code='2000' AND ch.code IN ('2010','2015','2020','2030','2050','2060'))
    OR (p.code='2040' AND ch.code IN ('2041','2042','2043'))
    OR (p.code='3000' AND ch.code IN ('3100','3200','3300','3400'))
    OR (p.code='4000' AND ch.code IN ('4100','4110','4120','4200','4300','4900','4910'))
    OR (p.code='5000' AND ch.code IN ('5100','5110','5201','5202','5203','5204','5205','5206','5207','5208','5209','5210','5211','5212','5290','5990'))
  );

-- ------------------------------------------------------------ finance settings
INSERT INTO finance_settings (
    company_id, default_cash_account, default_bank_account,
    default_sales_retail, default_sales_wholesale, default_sales_online,
    default_inventory_account, default_ar_account, default_ap_account,
    default_expense_account, default_cogs_account, default_rounding_account,
    grn_clearing_account, pg_clearing_account, marketplace_receivable_account,
    marketplace_fee_account, gateway_fee_account, customer_advances_account,
    accumulated_dep_account, output_cgst_account, output_sgst_account, output_igst_account,
    input_cgst_account, input_sgst_account, input_igst_account,
    sales_returns_account, sales_discounts_account, owner_capital_account, drawings_account)
SELECT c.id, '1010','1021','4100','4110','4120','1040','1030','2010',
       '5290','5100','5990','2015','1091','1090','5208','5209','2020',
       '1089','2041','2042','2043','1071','1072','1073','4200','4300','3100','3200'
FROM companies c WHERE c.code = 'MC'
ON CONFLICT (company_id) DO NOTHING;

-- -------------------------------------------------- source mapping defaults
-- The engine resolves each slot from finance_settings first; these rows make
-- the chosen defaults explicit and remappable by ACCOUNTING_SETTINGS_MANAGE.
INSERT INTO accounting_source_mappings (company_id, source_type, event_type, slot, account_code)
SELECT c.id, m.source_type, m.event_type, m.slot, m.code FROM companies c, (VALUES
    ('POS_SALE','COMPLETED','CASH','1010'),
    ('POS_SALE','COMPLETED','SALES','4100'),
    ('POS_SALE','COMPLETED','GATEWAY','1091'),
    ('POS_SALE','COGS','COGS','5100'),
    ('POS_SALE','COGS','INVENTORY','1040'),
    ('POS_SALE','PAYMENT_VERIFIED','BANK','1021'),
    ('POS_SALE','RETURN_POSTED','SALES','4100'),
    ('WHOLESALE_INVOICE','COMPLETED','AR','1030'),
    ('WHOLESALE_INVOICE','COMPLETED','SALES','4110'),
    ('WHOLESALE_FULFILLMENT','COGS','COGS','5100'),
    ('WHOLESALE_FULFILLMENT','COGS','INVENTORY','1040'),
    ('CUSTOMER_RECEIPT','VERIFIED','CASH','1010'),
    ('CUSTOMER_RECEIPT','VERIFIED','BANK','1021'),
    ('CUSTOMER_RECEIPT','ALLOCATED','ADVANCES','2020'),
    ('WHOLESALE_CREDIT_NOTE','POSTED','RETURNS','4200'),
    ('GRN','POSTED','INVENTORY','1040'),
    ('GRN','POSTED','CLEARING','2015'),
    ('LANDED_COST','POSTED','INVENTORY','1040'),
    ('SUPPLIER_INVOICE','RECORDED','CLEARING','2015'),
    ('SUPPLIER_INVOICE','RECORDED','AP','2010'),
    ('SUPPLIER_PAYMENT','RECORDED','AP','2010'),
    ('EXPENSE','POSTED','AP','2010'),
    ('DEPRECIATION','POSTED','EXPENSE','5212'),
    ('DEPRECIATION','POSTED','ACCUMULATED','1089'),
    ('MARKETPLACE_SETTLEMENT','RECORDED','BANK','1021'),
    ('MARKETPLACE_SETTLEMENT','RECORDED','MP_FEE','5208'),
    ('MARKETPLACE_SETTLEMENT','RECORDED','GW_FEE','5209'),
    ('MARKETPLACE_SETTLEMENT','RECORDED','MP_RECEIVABLE','1090')
) AS m(source_type,event_type,slot,code)
WHERE c.code = 'MC'
ON CONFLICT (company_id, source_type, event_type, slot) DO NOTHING;

-- -------------------------------------------- document numbering prefixes
UPDATE companies
SET doc_numbering = doc_numbering || jsonb_build_object(
        'JV',  jsonb_build_object('prefix','MC-JV','padding',6),
        'PV',  jsonb_build_object('prefix','MC-PV','padding',6),
        'RV',  jsonb_build_object('prefix','MC-RV','padding',6),
        'CV',  jsonb_build_object('prefix','MC-CV','padding',6),
        'OB',  jsonb_build_object('prefix','MC-OB','padding',6),
        'EX',  jsonb_build_object('prefix','MC-EX','padding',6),
        'DEP', jsonb_build_object('prefix','MC-DEP','padding',6))
WHERE code = 'MC';
