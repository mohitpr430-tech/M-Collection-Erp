-- ============================================================================
-- M COLLECTION ERP — V15: Phase 6 seed
-- 17 integration permissions, INTEGRATION_MANAGER role + grants, the
-- M COLLECTION website channel (HMAC webhook connector, not connected until
-- its first successful connection test), default inventory sync schedule.
-- ============================================================================

-- ------------------------------------------------------------ new permissions
INSERT INTO permissions (code, module, description) VALUES
    ('INTEGRATION_ACCESS','INTEGRATIONS','Use the integrations module'),
    ('INTEGRATION_CHANNEL_VIEW','INTEGRATIONS','View channels and sync history'),
    ('INTEGRATION_CHANNEL_CREATE','INTEGRATIONS','Create channel configurations'),
    ('INTEGRATION_CHANNEL_EDIT','INTEGRATIONS','Edit channel configurations'),
    ('INTEGRATION_CHANNEL_CONNECT','INTEGRATIONS','Run connection tests, connect/disconnect channels'),
    ('INTEGRATION_CHANNEL_DISCONNECT','INTEGRATIONS','Disconnect channels'),
    ('INTEGRATION_CREDENTIAL_MANAGE','INTEGRATIONS','Set and rotate channel credentials'),
    ('INTEGRATION_PRODUCT_MAP','INTEGRATIONS','Map external SKUs to ERP variants'),
    ('INTEGRATION_PRODUCT_PUBLISH','INTEGRATIONS','Publish/update channel listings'),
    ('INTEGRATION_PRICE_SYNC','INTEGRATIONS','Manage channel price rules'),
    ('INTEGRATION_INVENTORY_SYNC','INTEGRATIONS','Manage allocations and run inventory sync'),
    ('INTEGRATION_ORDER_VIEW','INTEGRATIONS','View imported orders and payment references'),
    ('INTEGRATION_ORDER_RETRY','INTEGRATIONS','Retry/acknowledge imported orders'),
    ('INTEGRATION_WEBHOOK_VIEW','INTEGRATIONS','View webhook event history'),
    ('INTEGRATION_JOB_MANAGE','INTEGRATIONS','Manage scheduled sync jobs (run, retry, pause)'),
    ('INTEGRATION_ERROR_RESOLVE','INTEGRATIONS','Resolve integration errors, dead-letter recovery'),
    ('INTEGRATION_RECONCILIATION_VIEW','INTEGRATIONS','View reconciliation dashboards');

-- ------------------------------------------------------------------- role
INSERT INTO roles (code, name, description, is_system)
VALUES ('INTEGRATION_MANAGER', 'Integration Manager', 'Omnichannel operations: channels, mappings, pricing, allocations, sync jobs, error recovery', true)
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------- role grants ---
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR') AND p.module = 'INTEGRATIONS'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'INTEGRATION_ACCESS','INTEGRATION_CHANNEL_VIEW','INTEGRATION_CHANNEL_CREATE','INTEGRATION_CHANNEL_EDIT',
    'INTEGRATION_CHANNEL_CONNECT','INTEGRATION_CHANNEL_DISCONNECT','INTEGRATION_CREDENTIAL_MANAGE',
    'INTEGRATION_PRODUCT_MAP','INTEGRATION_PRODUCT_PUBLISH','INTEGRATION_PRICE_SYNC',
    'INTEGRATION_INVENTORY_SYNC','INTEGRATION_ORDER_VIEW','INTEGRATION_ORDER_RETRY',
    'INTEGRATION_WEBHOOK_VIEW','INTEGRATION_JOB_MANAGE','INTEGRATION_ERROR_RESOLVE',
    'INTEGRATION_RECONCILIATION_VIEW'])
WHERE r.code = 'INTEGRATION_MANAGER'
ON CONFLICT DO NOTHING;

-- Warehouse/ops staff: read-mostly visibility of orders and sync health
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'INTEGRATION_ACCESS','INTEGRATION_CHANNEL_VIEW','INTEGRATION_ORDER_VIEW','INTEGRATION_WEBHOOK_VIEW'])
WHERE r.code = 'INVENTORY_MANAGER'
ON CONFLICT DO NOTHING;

-- Finance: payment sync visibility
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'INTEGRATION_ACCESS','INTEGRATION_CHANNEL_VIEW','INTEGRATION_ORDER_VIEW',
    'INTEGRATION_RECONCILIATION_VIEW'])
WHERE r.code = 'FINANCE_USER'
ON CONFLICT DO NOTHING;

-- --------------------------------------------- M COLLECTION website channel
INSERT INTO sales_channels (company_id, code, name, channel_type, auth_method,
                            connection_status, sync_config, created_by,
                            last_sync_ok_at, last_sync_fail_at)
SELECT c.id, 'WEBSITE', 'M COLLECTION Official Website', 'WEBSITE', 'HMAC_WEBHOOK',
       'NOT_CONNECTED',
       '{"orderImport":"WEBHOOK","inventorySync":{"frequencyMinutes":60,"enabled":true},
         "priceSync":{"frequencyMinutes":360,"enabled":true}}'::jsonb,
       NULL, NULL, NULL
FROM companies c WHERE c.code = 'MC'
ON CONFLICT DO NOTHING;
