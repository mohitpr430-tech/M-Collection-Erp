-- ============================================================================
-- M COLLECTION ERP — V13: Phase 5 seed
-- 26 wholesale permissions, SALESPERSON / WHOLESALE_MANAGER / COLLECTION_STAFF
-- / FINANCE_MANAGER roles + grants, default customer categories, document
-- numbering prefixes (quotation, sales order, fulfillment, receipt, credit note).
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('WHOLESALE_ACCESS','WHOLESALE','Use the wholesale module'),
    ('CUSTOMER_CREATE','WHOLESALE','Create B2B customers'),
    ('CUSTOMER_EDIT','WHOLESALE','Edit B2B customers'),
    ('CUSTOMER_BLOCK','WHOLESALE','Block/hold/inactivate customers'),
    ('PRICE_LIST_VIEW','WHOLESALE','View wholesale price lists'),
    ('PRICE_LIST_CREATE','WHOLESALE','Create price lists'),
    ('PRICE_LIST_EDIT','WHOLESALE','Edit price lists and assignments'),
    ('PRICE_OVERRIDE','WHOLESALE','Manually override resolved prices on orders'),
    ('QUOTATION_CREATE','WHOLESALE','Create and send quotations'),
    ('QUOTATION_APPROVE','WHOLESALE','Record quotation acceptance/rejection'),
    ('SALES_ORDER_CREATE','WHOLESALE','Create wholesale sales orders'),
    ('SALES_ORDER_APPROVE','WHOLESALE','Confirm sales orders (runs credit checks)'),
    ('SALES_ORDER_CANCEL','WHOLESALE','Cancel sales orders'),
    ('ORDER_FULFILL','WHOLESALE','Reserve stock and fulfill orders'),
    ('CREDIT_VIEW','WHOLESALE','View customer credit profiles and exposure'),
    ('CREDIT_LIMIT_EDIT','WHOLESALE','Change credit limits, periods and credit status'),
    ('CREDIT_OVERRIDE_APPROVE','WHOLESALE','Approve credit-limit exceptions'),
    ('PAYMENT_COLLECTION_CREATE','WHOLESALE','Record customer payment collections'),
    ('PAYMENT_VERIFY','WHOLESALE','Verify pending collections'),
    ('PAYMENT_ALLOCATE','WHOLESALE','Allocate receipts to invoices'),
    ('PAYMENT_REVERSE','WHOLESALE','Reverse posted receipts'),
    ('CUSTOMER_STATEMENT_VIEW','WHOLESALE','View customer statements'),
    ('WHOLESALE_RETURN_CREATE','WHOLESALE','Create wholesale returns'),
    ('WHOLESALE_RETURN_APPROVE','WHOLESALE','Approve wholesale returns'),
    ('CREDIT_NOTE_CREATE','WHOLESALE','Issue credit notes for approved returns'),
    ('WHOLESALE_REPORT_VIEW','WHOLESALE','View wholesale and receivables reports');

-- ------------------------------------------------------------------- roles
INSERT INTO roles (code, name, description, is_system)
VALUES ('SALESPERSON', 'Salesperson', 'Field sales: assigned customers, quotations, sales orders', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('WHOLESALE_MANAGER', 'Wholesale Manager', 'B2B operations: customers, pricing, order approvals, fulfillment oversight', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('COLLECTION_STAFF', 'Collection Staff', 'Record and allocate customer collections, view outstanding', true)
ON CONFLICT (code) DO NOTHING;
INSERT INTO roles (code, name, description, is_system)
VALUES ('FINANCE_MANAGER', 'Finance Manager', 'Receivables oversight: verify collections, approve credit exceptions, aging and statements', true)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------- role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything wholesale
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR') AND p.module = 'WHOLESALE'
ON CONFLICT DO NOTHING;

-- SALESPERSON: quotation + order creation, view own customers
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WHOLESALE_ACCESS','CUSTOMER_CREATE','QUOTATION_CREATE','SALES_ORDER_CREATE',
    'PRICE_LIST_VIEW','CREDIT_VIEW','CUSTOMER_STATEMENT_VIEW'])
WHERE r.code = 'SALESPERSON'
ON CONFLICT DO NOTHING;

-- WHOLESALE_MANAGER: salesperson powers + approvals + fulfillment + pricing
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WHOLESALE_ACCESS','CUSTOMER_CREATE','CUSTOMER_EDIT','CUSTOMER_BLOCK',
    'PRICE_LIST_VIEW','PRICE_LIST_CREATE','PRICE_LIST_EDIT','PRICE_OVERRIDE',
    'QUOTATION_CREATE','QUOTATION_APPROVE','SALES_ORDER_CREATE','SALES_ORDER_APPROVE',
    'SALES_ORDER_CANCEL','ORDER_FULFILL','CREDIT_VIEW','CREDIT_LIMIT_EDIT',
    'WHOLESALE_RETURN_CREATE','WHOLESALE_RETURN_APPROVE','CREDIT_NOTE_CREATE',
    'WHOLESALE_REPORT_VIEW','CUSTOMER_STATEMENT_VIEW'])
WHERE r.code = 'WHOLESALE_MANAGER'
ON CONFLICT DO NOTHING;

-- COLLECTION_STAFF: collections + outstanding visibility
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WHOLESALE_ACCESS','CREDIT_VIEW','PAYMENT_COLLECTION_CREATE','PAYMENT_ALLOCATE',
    'CUSTOMER_STATEMENT_VIEW'])
WHERE r.code = 'COLLECTION_STAFF'
ON CONFLICT DO NOTHING;

-- FINANCE_MANAGER: receivables authority
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WHOLESALE_ACCESS','CREDIT_VIEW','CREDIT_LIMIT_EDIT','CREDIT_OVERRIDE_APPROVE',
    'SALES_ORDER_APPROVE',
    'PAYMENT_COLLECTION_CREATE','PAYMENT_VERIFY','PAYMENT_ALLOCATE','PAYMENT_REVERSE',
    'CUSTOMER_STATEMENT_VIEW','WHOLESALE_REPORT_VIEW'])
WHERE r.code = 'FINANCE_MANAGER'
ON CONFLICT DO NOTHING;

-- -------------------------------------------- document numbering prefixes
UPDATE companies
SET doc_numbering = doc_numbering || jsonb_build_object(
        'QUO', jsonb_build_object('prefix','MC-QUO','padding',6),
        'SO',  jsonb_build_object('prefix','MC-SO','padding',6),
        'FUL', jsonb_build_object('prefix','MC-FUL','padding',6),
        'RCP', jsonb_build_object('prefix','MC-RCP','padding',6),
        'CNT', jsonb_build_object('prefix','MC-CNT','padding',6))
WHERE code = 'MC';

-- ------------------------------------------------- default customer categories
INSERT INTO customer_categories (company_id, code, name, description, is_default)
SELECT c.id, x.code, x.name, x.description, x.is_default
FROM companies c
CROSS JOIN (VALUES
    ('RETAIL','Retail Customer','Walk-in / individual retail buyers', false),
    ('WHOLESALE','Wholesale Customer','Bulk-trade buyers at wholesale pricing', true),
    ('DISTRIBUTOR','Distributor','Regional distributors', false),
    ('DEALER','Dealer','Authorized dealers', false),
    ('RESELLER','Reseller','Resellers buying for resale', false),
    ('CORPORATE','Corporate Buyer','Corporate/institutional buyers', false),
    ('OTHER','Other Business Customer','Other B2B relationships', false)
) AS x(code, name, description, is_default)
WHERE c.code = 'MC'
ON CONFLICT DO NOTHING;
