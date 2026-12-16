-- ============================================================================
-- M COLLECTION ERP — V9: Phase 3 seed
-- 23 procurement permissions, role grants (least privilege per the security
-- matrix), document numbering prefixes for procurement documents.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('SUPPLIER_VIEW','SUPPLIERS','View supplier masters and contacts'),
    ('SUPPLIER_CREATE','SUPPLIERS','Register new suppliers'),
    ('SUPPLIER_EDIT','SUPPLIERS','Edit supplier masters, contacts, invoice references'),
    ('SUPPLIER_BLOCK','SUPPLIERS','Block/hold suppliers'),
    ('PURCHASE_VIEW','PURCHASE','View requisitions and purchase orders'),
    ('PURCHASE_CREATE','PURCHASE','Create requisitions and purchase orders'),
    ('PURCHASE_EDIT','PURCHASE','Edit draft purchase documents'),
    ('PURCHASE_SUBMIT','PURCHASE','Submit documents for approval'),
    ('PURCHASE_APPROVE','PURCHASE','Approve/reject/hold purchase orders'),
    ('PURCHASE_CANCEL','PURCHASE','Cancel purchase orders'),
    ('GRN_VIEW','GRN','View goods receipts'),
    ('GRN_CREATE','GRN','Create goods receipts'),
    ('GRN_INSPECT','GRN','Record quality inspections'),
    ('GRN_POST','GRN','Post goods receipts (stock receipt + cost layers)'),
    ('LANDED_COST_VIEW','LANDED_COST','View purchase charges and allocations'),
    ('LANDED_COST_CREATE','LANDED_COST','Create purchase charges'),
    ('LANDED_COST_APPROVE','LANDED_COST','Allocate/post landed costs'),
    ('PURCHASE_RETURN_VIEW','PURCHASE_RETURN','View purchase returns'),
    ('PURCHASE_RETURN_CREATE','PURCHASE_RETURN','Create purchase returns'),
    ('PURCHASE_RETURN_APPROVE','PURCHASE_RETURN','Approve purchase returns'),
    ('PURCHASE_RETURN_POST','PURCHASE_RETURN','Post purchase returns (stock + credit)'),
    ('SUPPLIER_BALANCE_VIEW','SUPPLIERS','View supplier balances and statements'),
    ('PURCHASE_COST_VIEW','COSTING','View WAC costing and valuation data');

-- ------------------------------------------------------------- role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything procurement
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR')
  AND p.code IN ('SUPPLIER_VIEW','SUPPLIER_CREATE','SUPPLIER_EDIT','SUPPLIER_BLOCK',
                 'PURCHASE_VIEW','PURCHASE_CREATE','PURCHASE_EDIT','PURCHASE_SUBMIT','PURCHASE_APPROVE','PURCHASE_CANCEL',
                 'GRN_VIEW','GRN_CREATE','GRN_INSPECT','GRN_POST',
                 'LANDED_COST_VIEW','LANDED_COST_CREATE','LANDED_COST_APPROVE',
                 'PURCHASE_RETURN_VIEW','PURCHASE_RETURN_CREATE','PURCHASE_RETURN_APPROVE','PURCHASE_RETURN_POST',
                 'SUPPLIER_BALANCE_VIEW','PURCHASE_COST_VIEW')
ON CONFLICT DO NOTHING;

-- PRODUCT_MANAGER: supplier + purchasing ownership (create through approve)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'SUPPLIER_VIEW','SUPPLIER_CREATE','SUPPLIER_EDIT','SUPPLIER_BLOCK',
    'PURCHASE_VIEW','PURCHASE_CREATE','PURCHASE_EDIT','PURCHASE_SUBMIT','PURCHASE_APPROVE','PURCHASE_CANCEL',
    'GRN_VIEW','PURCHASE_COST_VIEW','SUPPLIER_BALANCE_VIEW'])
WHERE r.code = 'PRODUCT_MANAGER'
ON CONFLICT DO NOTHING;

-- INVENTORY_MANAGER: receiving authority (posts GRNs), returns authority, costing visibility
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'SUPPLIER_VIEW','PURCHASE_VIEW',
    'GRN_VIEW','GRN_CREATE','GRN_INSPECT','GRN_POST',
    'PURCHASE_RETURN_VIEW','PURCHASE_RETURN_CREATE','PURCHASE_RETURN_APPROVE','PURCHASE_RETURN_POST',
    'LANDED_COST_VIEW','PURCHASE_COST_VIEW'])
WHERE r.code = 'INVENTORY_MANAGER'
ON CONFLICT DO NOTHING;

-- WAREHOUSE_USER: receive and inspect, but cannot post GRNs or see costs
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'SUPPLIER_VIEW','PURCHASE_VIEW',
    'GRN_VIEW','GRN_CREATE','GRN_INSPECT',
    'PURCHASE_RETURN_VIEW','PURCHASE_RETURN_CREATE'])
WHERE r.code = 'WAREHOUSE_USER'
ON CONFLICT DO NOTHING;

-- FINANCE_USER: landed-cost authority, costing reads, supplier balances; no stock posting
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'SUPPLIER_VIEW','SUPPLIER_EDIT','SUPPLIER_BALANCE_VIEW',
    'PURCHASE_VIEW','PURCHASE_COST_VIEW',
    'LANDED_COST_VIEW','LANDED_COST_CREATE','LANDED_COST_APPROVE',
    'PURCHASE_RETURN_VIEW'])
WHERE r.code = 'FINANCE_USER'
ON CONFLICT DO NOTHING;

-- READ_ONLY_USER / SALES_USER: views only
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'SUPPLIER_VIEW','PURCHASE_VIEW','GRN_VIEW','PURCHASE_RETURN_VIEW'])
WHERE r.code IN ('READ_ONLY_USER','SALES_USER')
ON CONFLICT DO NOTHING;

-- ------------------------------------------------- document numbering prefixes
UPDATE companies
SET doc_numbering = doc_numbering || jsonb_build_object(
        'SUP',  jsonb_build_object('prefix','MC-SUP','padding',6),
        'REQ',  jsonb_build_object('prefix','MC-REQ','padding',6),
        'PO',   jsonb_build_object('prefix','MC-PO','padding',6),
        'GRN',  jsonb_build_object('prefix','MC-GRN','padding',6),
        'CHG',  jsonb_build_object('prefix','MC-CHG','padding',6),
        'PRET', jsonb_build_object('prefix','MC-PRET','padding',6),
        'SCN',  jsonb_build_object('prefix','MC-SCN','padding',6),
        'SINV', jsonb_build_object('prefix','MC-SINV','padding',6))
WHERE code = 'MC';
