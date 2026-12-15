-- ============================================================================
-- M COLLECTION ERP — V7: Phase 2 seed
-- Permissions (19 new), role grants, warehouse WH01 + starter location tree,
-- packaging capacity rules, document numbering prefixes, public-lookup policy.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('WAREHOUSE_VIEW','WAREHOUSE','View warehouses and location hierarchy'),
    ('WAREHOUSE_CREATE','WAREHOUSE','Create warehouses'),
    ('WAREHOUSE_EDIT','WAREHOUSE','Edit warehouse details and status'),
    ('LOCATION_VIEW','WAREHOUSE','View zones, racks and shelves'),
    ('LOCATION_CREATE','WAREHOUSE','Create zones, racks and shelves'),
    ('LOCATION_EDIT','WAREHOUSE','Edit locations, capacity and status'),
    ('LOCATION_CAPACITY_OVERRIDE','WAREHOUSE','Override shelf capacity with mandatory reason'),
    ('INVENTORY_VIEW','INVENTORY','View stock balances and inventory search'),
    ('INVENTORY_LEDGER_VIEW','INVENTORY','View the immutable stock ledger'),
    ('INVENTORY_OPENING_STOCK','INVENTORY','Post opening stock entries and imports'),
    ('INVENTORY_MOVEMENT_CREATE','INVENTORY','Post internal transfers and movements'),
    ('INVENTORY_MOVEMENT_REVERSE','INVENTORY','Post compensating reversals of movements'),
    ('INVENTORY_ADJUSTMENT_CREATE','INVENTORY','Create and submit stock adjustments'),
    ('INVENTORY_ADJUSTMENT_APPROVE','INVENTORY','Approve/reject/post stock adjustments'),
    ('INVENTORY_STOCK_COUNT','INVENTORY','Run physical stock counts'),
    ('INVENTORY_STOCK_COUNT_APPROVE','INVENTORY','Approve and post stock count variances'),
    ('INVENTORY_RESERVATION_MANAGE','INVENTORY','Create and release stock reservations'),
    ('INVENTORY_THRESHOLD_EDIT','INVENTORY','Configure variant stock thresholds'),
    ('BARCODE_SCAN','BARCODE','Use the in-app camera scanner and lookups'),
    ('BARCODE_LOOKUP_SETTINGS','BARCODE','Configure QR lookup policy and regenerate tokens');

-- ------------------------------------------------------------- role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything (same pattern as V2)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR')
  AND p.code IN ('WAREHOUSE_VIEW','WAREHOUSE_CREATE','WAREHOUSE_EDIT',
                 'LOCATION_VIEW','LOCATION_CREATE','LOCATION_EDIT','LOCATION_CAPACITY_OVERRIDE',
                 'INVENTORY_VIEW','INVENTORY_LEDGER_VIEW','INVENTORY_OPENING_STOCK',
                 'INVENTORY_MOVEMENT_CREATE','INVENTORY_MOVEMENT_REVERSE',
                 'INVENTORY_ADJUSTMENT_CREATE','INVENTORY_ADJUSTMENT_APPROVE',
                 'INVENTORY_STOCK_COUNT','INVENTORY_STOCK_COUNT_APPROVE',
                 'INVENTORY_RESERVATION_MANAGE','INVENTORY_THRESHOLD_EDIT',
                 'BARCODE_SCAN','BARCODE_LOOKUP_SETTINGS')
ON CONFLICT DO NOTHING;

-- INVENTORY_MANAGER: full inventory authority incl. approvals + overrides
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW','LOCATION_CREATE','LOCATION_EDIT','LOCATION_CAPACITY_OVERRIDE',
    'INVENTORY_VIEW','INVENTORY_LEDGER_VIEW','INVENTORY_OPENING_STOCK',
    'INVENTORY_MOVEMENT_CREATE','INVENTORY_MOVEMENT_REVERSE',
    'INVENTORY_ADJUSTMENT_CREATE','INVENTORY_ADJUSTMENT_APPROVE',
    'INVENTORY_STOCK_COUNT','INVENTORY_STOCK_COUNT_APPROVE',
    'INVENTORY_RESERVATION_MANAGE','INVENTORY_THRESHOLD_EDIT',
    'BARCODE_SCAN','BARCODE_VIEW'])
WHERE r.code = 'INVENTORY_MANAGER'
ON CONFLICT DO NOTHING;

-- WAREHOUSE_USER: operate stock, no approvals, no cost/price data
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW','LOCATION_CREATE','LOCATION_EDIT',
    'INVENTORY_VIEW','INVENTORY_OPENING_STOCK','INVENTORY_MOVEMENT_CREATE',
    'INVENTORY_ADJUSTMENT_CREATE','INVENTORY_STOCK_COUNT',
    'BARCODE_SCAN','BARCODE_VIEW','BARCODE_GENERATE'])
WHERE r.code = 'WAREHOUSE_USER'
ON CONFLICT DO NOTHING;

-- PRODUCT_MANAGER: view inventory, thresholds, scan
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW',
    'INVENTORY_VIEW','INVENTORY_LEDGER_VIEW','INVENTORY_THRESHOLD_EDIT','BARCODE_SCAN'])
WHERE r.code = 'PRODUCT_MANAGER'
ON CONFLICT DO NOTHING;

-- SALES_USER: availability visibility + scanning (reservations later via POS phase)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW','INVENTORY_VIEW','BARCODE_SCAN'])
WHERE r.code = 'SALES_USER'
ON CONFLICT DO NOTHING;

-- FINANCE_USER: read inventory + ledger
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW','INVENTORY_VIEW','INVENTORY_LEDGER_VIEW'])
WHERE r.code = 'FINANCE_USER'
ON CONFLICT DO NOTHING;

-- READ_ONLY_USER: views only
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'WAREHOUSE_VIEW','LOCATION_VIEW','INVENTORY_VIEW','INVENTORY_LEDGER_VIEW'])
WHERE r.code = 'READ_ONLY_USER'
ON CONFLICT DO NOTHING;

-- --------------------------------------------------- warehouse WH01 + locations
DO $$
DECLARE
    comp    uuid;
    wh      uuid;
    v_root  uuid;
    v_zone  uuid;
    v_rack  uuid;
    s       int;
BEGIN
    SELECT id INTO comp FROM companies WHERE code = 'MC';

    INSERT INTO warehouses (company_id, code, name, address_line1, city, state, status)
    VALUES (comp, 'WH01', 'M Collection Main Warehouse',
            'Main Storage Facility', 'Mumbai', 'Maharashtra', 'ACTIVE')
    RETURNING id INTO wh;

    -- warehouse root location (the scannable "whole warehouse" node)
    INSERT INTO warehouse_locations (company_id, warehouse_id, parent_id, code, name, location_type, sort_order)
    VALUES (comp, wh, NULL, 'WH01', 'M Collection Main Warehouse', 'WAREHOUSE', 0)
    RETURNING id INTO v_root;

    -- starter zone
    INSERT INTO warehouse_locations (company_id, warehouse_id, parent_id, code, name, location_type, sort_order)
    VALUES (comp, wh, v_root, 'Z01', 'General Storage Zone', 'ZONE', 10)
    RETURNING id INTO v_zone;

    -- starter rack R01 with 4 default shelves (capacity 24 pair-equivalents)
    INSERT INTO warehouse_locations (company_id, warehouse_id, parent_id, code, name, location_type, capacity_qty, capacity_unit, sort_order)
    VALUES (comp, wh, v_zone, 'R01', 'Rack R01', 'RACK', NULL, 'PAIR', 10)
    RETURNING id INTO v_rack;

    FOR s IN 1..4 LOOP
        INSERT INTO warehouse_locations
            (company_id, warehouse_id, parent_id, code, name, location_type,
             capacity_qty, capacity_unit, sort_order)
        VALUES
            (comp, wh, v_rack, 'R01-S0' || s, 'Rack R01 / Shelf 0' || s, 'SHELF',
             24.00, 'PAIR', s * 10);
    END LOOP;

    -- capacity consumption rules on each seeded shelf: boxed takes more space
    INSERT INTO location_capacity_rules (location_id, packaging, units_per_item)
    SELECT l.id, r.packaging, r.units
    FROM warehouse_locations l
    CROSS JOIN (VALUES ('BOX', 1.50), ('WITHOUT_BOX', 1.00), ('DEFAULT', 1.00)) AS r(packaging, units)
    WHERE l.warehouse_id = wh AND l.location_type = 'SHELF';
END $$;

-- ------------------------------------------------- document numbering prefixes
UPDATE companies
SET doc_numbering = jsonb_build_object(
        'MV',  jsonb_build_object('prefix','MC-MV','padding',6),
        'OS',  jsonb_build_object('prefix','MC-OS','padding',6),
        'ADJ', jsonb_build_object('prefix','MC-ADJ','padding',6),
        'CNT', jsonb_build_object('prefix','MC-CNT','padding',6))
WHERE code = 'MC' AND (doc_numbering IS NULL OR doc_numbering = '{}'::jsonb);

-- --------------------------------------------- public QR lookup visibility policy
-- Location visibility is OFF by default (explicit owner opt-in; documented
-- trade-off). Availability (total available qty, no location detail) is ON.
INSERT INTO system_settings (setting_key, setting_value, description) VALUES
    ('barcode_public_lookup',
     '{"showAvailability":true,"showLocation":false,"showProductImage":true,"allowCodeLookup":true}',
     'Public QR lookup field policy (Google Lens target). Never exposes cost, margin, customer or supplier data. showLocation reveals warehouse/rack/shelf publicly when enabled.'),
    ('inventory_defaults',
     '{"defaultShelvesPerRack":4,"reservationExpiryDays":14,"adjustmentSelfApprovalPolicy":"BLOCK"}',
     'Inventory engine defaults: rack shelf count, reservation expiry, self-approval policy (BLOCK|ALLOW_WITH_AUDIT).')
ON CONFLICT (setting_key) DO NOTHING;
