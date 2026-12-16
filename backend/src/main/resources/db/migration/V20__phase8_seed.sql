-- ============================================================================
-- M COLLECTION ERP — V20: Phase 8 seed
-- 16 GST permissions, GST_OFFICER / GST_APPROVER roles + grants, GST account
-- mappings derived from the Phase 7 chart of accounts, cess COA accounts.
-- NO GSTINs, NO tax rates, NO HSN entries are seeded — administrators
-- configure real values from official notifications.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('GST_VIEW','GST','View GST dashboards, registers and configuration'),
    ('GST_CONFIGURATION_MANAGE','GST','Manage company GST profile'),
    ('GST_REGISTRATION_MANAGE','GST','Manage GST registrations'),
    ('GST_HSN_MANAGE','GST','Manage HSN master and product tax classifications'),
    ('GST_RATE_MANAGE','GST','Create and edit GST rate rules'),
    ('GST_RATE_APPROVE','GST','Approve GST rate rules (separation of duties)'),
    ('GST_INVOICE_VIEW','GST','View GST invoices, snapshots and registers'),
    ('GST_RETURN_PREPARE','GST','Prepare GST returns'),
    ('GST_RETURN_APPROVE','GST','Approve prepared GST returns'),
    ('GST_RETURN_EXPORT','GST','Export GST return data for filing'),
    ('GST_RETURN_FILE_STATUS_UPDATE','GST','Record official filing confirmations'),
    ('GST_RECONCILIATION_MANAGE','GST','Import GSTR-2B and manage reconciliation'),
    ('GST_EINVOICE_MANAGE','GST','Operate the e-invoice integration'),
    ('GST_EWAYBILL_MANAGE','GST','Operate the e-way bill integration'),
    ('GST_COMPLIANCE_VIEW','GST','View compliance issues'),
    ('GST_COMPLIANCE_RESOLVE','GST','Resolve compliance issues')
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------------- roles
INSERT INTO roles (code, name, description, is_system)
VALUES ('GST_OFFICER', 'GST Officer', 'Day-to-day GST operations: HSN, rates, ITC review, returns preparation, reconciliation', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('GST_APPROVER', 'GST Approver', 'Approves rate rules and returns; records official filing confirmations', true)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------- role grants ---
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR') AND p.module = 'GST'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'GST_VIEW','GST_REGISTRATION_MANAGE','GST_HSN_MANAGE','GST_RATE_MANAGE',
    'GST_INVOICE_VIEW','GST_RETURN_PREPARE','GST_RETURN_EXPORT',
    'GST_RECONCILIATION_MANAGE','GST_EINVOICE_MANAGE','GST_EWAYBILL_MANAGE',
    'GST_COMPLIANCE_VIEW','GST_COMPLIANCE_RESOLVE'])
WHERE r.code = 'GST_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'GST_VIEW','GST_CONFIGURATION_MANAGE','GST_RATE_APPROVE','GST_INVOICE_VIEW',
    'GST_RETURN_PREPARE','GST_RETURN_APPROVE','GST_RETURN_EXPORT',
    'GST_RETURN_FILE_STATUS_UPDATE','GST_COMPLIANCE_VIEW'])
WHERE r.code = 'GST_APPROVER'
ON CONFLICT DO NOTHING;

-- ACCOUNTANT (Phase 7) gains GST visibility + ITC review
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'GST_VIEW','GST_INVOICE_VIEW','GST_COMPLIANCE_VIEW','GST_HSN_MANAGE'])
WHERE r.code = 'ACCOUNTANT'
ON CONFLICT DO NOTHING;

-- --------------------------------------- cess accounts on the Phase 7 COA
WITH new_accounts AS (
    INSERT INTO chart_of_accounts (company_id, code, name, account_type, parent_id, is_group, is_system, description)
    SELECT c.id, v.code, v.name, v.atype,
           (SELECT p.id FROM chart_of_accounts p WHERE p.company_id = c.id AND p.code = v.parent_code),
           false, true, v.descr
    FROM companies c, (VALUES
        ('2044','Output Cess','LIABILITY','2040','Output cess payable (Phase 8)'),
        ('1074','Input Cess','ASSET','1070','Input cess receivable (Phase 8)')
    ) AS v(code, name, atype, parent_code, descr)
    WHERE c.code = 'MC'
    RETURNING company_id, code
)
-- GST account mappings: keys resolve to real COA codes; admins remappable
INSERT INTO gst_account_mappings (company_id, mapping_key, account_code)
SELECT c.id, m.k, m.code FROM companies c, (VALUES
    ('OUTPUT_CGST','2041'), ('OUTPUT_SGST','2042'), ('OUTPUT_IGST','2043'), ('OUTPUT_CESS','2044'),
    ('INPUT_CGST','1071'), ('INPUT_SGST','1072'), ('INPUT_IGST','1073'), ('INPUT_CESS','1074'),
    ('GST_PAYABLE','2041'), ('GST_RECEIVABLE','1071'),
    ('RCM_PAYABLE','2043'), ('ITC_REVERSAL','1071'), ('GST_ROUNDING','5990')
) AS m(k, code)
WHERE c.code = 'MC'
ON CONFLICT (company_id, mapping_key) DO NOTHING;
