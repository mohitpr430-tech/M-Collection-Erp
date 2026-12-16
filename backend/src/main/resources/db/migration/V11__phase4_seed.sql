-- ============================================================================
-- M COLLECTION ERP — V11: Phase 4 seed
-- POS permissions (18), CASHIER + STORE_MANAGER roles, grants, document
-- numbering prefixes (invoice, sales return), default register for WH01.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('POS_ACCESS','POS','Use the POS billing interface'),
    ('POS_CREATE_SALE','POS','Create and finalize POS sales'),
    ('POS_HOLD_SALE','POS','Hold bills and manage draft carts'),
    ('POS_RESUME_SALE','POS','Resume held bills'),
    ('POS_APPLY_DISCOUNT','POS','Apply discounts within configured limits'),
    ('POS_APPROVE_DISCOUNT','POS','Approve discounts above cashier limits'),
    ('POS_PROCESS_PAYMENT','POS','Record cash/UPI/card payments on sales'),
    ('POS_VERIFY_UPI','POS','Verify pending UPI/card payments'),
    ('POS_CANCEL_SALE','POS','Cancel completed sales (stock reversal)'),
    ('POS_REPRINT_INVOICE','POS','Reprint invoices (audited, no stock effect)'),
    ('POS_CREATE_RETURN','POS','Create sales returns'),
    ('POS_APPROVE_RETURN','POS','Approve sales returns'),
    ('POS_PROCESS_REFUND','POS','Record refunds on approved returns'),
    ('POS_OPEN_SHIFT','POS','Open cash register shifts'),
    ('POS_CLOSE_SHIFT','POS','Close cash register shifts'),
    ('POS_VIEW_SALES_REPORT','POS','View daily/product sales reports'),
    ('POS_VIEW_CASHIER_REPORT','POS','View cashier performance reports'),
    ('POS_MANAGE_SETTINGS','POS','Manage POS settings and terminals');

-- ------------------------------------------------------------------- roles
INSERT INTO roles (code, name, description, is_system)
VALUES ('CASHIER', 'Cashier', 'Counter billing: scan, bill, collect authorized payments, print invoices', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('STORE_MANAGER', 'Store Manager', 'Retail operations: discount/payment/return approvals, cancellations, shift and sales oversight', true)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------- role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything POS
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR') AND p.module = 'POS'
ON CONFLICT DO NOTHING;

-- CASHIER: counter operations without approvals
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'POS_ACCESS','POS_CREATE_SALE','POS_HOLD_SALE','POS_RESUME_SALE',
    'POS_APPLY_DISCOUNT','POS_PROCESS_PAYMENT','POS_REPRINT_INVOICE',
    'POS_CREATE_RETURN','POS_OPEN_SHIFT','POS_CLOSE_SHIFT'])
WHERE r.code = 'CASHIER'
ON CONFLICT DO NOTHING;

-- STORE_MANAGER: everything a cashier does plus approvals, verification, cancellation, reports
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'POS_ACCESS','POS_CREATE_SALE','POS_HOLD_SALE','POS_RESUME_SALE',
    'POS_APPLY_DISCOUNT','POS_APPROVE_DISCOUNT','POS_PROCESS_PAYMENT','POS_VERIFY_UPI',
    'POS_CANCEL_SALE','POS_REPRINT_INVOICE','POS_CREATE_RETURN','POS_APPROVE_RETURN',
    'POS_PROCESS_REFUND','POS_OPEN_SHIFT','POS_CLOSE_SHIFT',
    'POS_VIEW_SALES_REPORT','POS_VIEW_CASHIER_REPORT'])
WHERE r.code = 'STORE_MANAGER'
ON CONFLICT DO NOTHING;

-- INVENTORY_MANAGER: visibility of sales reports (stock context)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'POS_ACCESS','POS_VIEW_SALES_REPORT'])
WHERE r.code = 'INVENTORY_MANAGER'
ON CONFLICT DO NOTHING;

-- ------------------------------------------------- document numbering prefixes
UPDATE companies
SET doc_numbering = doc_numbering || jsonb_build_object(
        'INV', jsonb_build_object('prefix','MC-INV','padding',6),
        'SRET', jsonb_build_object('prefix','MC-SRET','padding',6))
WHERE code = 'MC';

-- ------------------------------------------------- default register for WH01
INSERT INTO pos_terminals (company_id, code, name, warehouse_id)
SELECT c.id, 'TILL-01', 'M Collection Main Counter', w.id
FROM companies c JOIN warehouses w ON w.code = 'WH01' AND w.company_id = c.id
WHERE c.code = 'MC'
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------- pos_settings row
INSERT INTO pos_settings (company_id, gst_enabled, prices_tax_inclusive,
                          default_gst_rate_percent, cashier_discount_percent_limit,
                          shift_variance_approval_limit,
                          return_policy_text, invoice_footer)
SELECT c.id, false, false, 0, 10, 200,
       'Returns accepted within 7 days with invoice. Damaged goods exchanged subject to inspection.',
       'Thank you for shopping at M COLLECTION!'
FROM companies c WHERE c.code = 'MC'
ON CONFLICT (company_id) DO NOTHING;
