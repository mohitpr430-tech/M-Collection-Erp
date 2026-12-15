-- =============================================================================
-- M COLLECTION ERP — Phase 1 seed data
-- V2__phase1_seed.sql
-- Master-data setup only. No fabricated business transactions (per §21):
-- no products, no stock, no sales. Categories/attributes are starter master
-- data the business can archive or extend from the UI.
-- =============================================================================

-- ---------------------------------------------------------------- company ---
INSERT INTO companies (code, name, legal_name, currency, timezone, fy_start_month, country_code, state, city)
VALUES ('MC', 'M Collection', 'M Collection', 'INR', 'Asia/Kolkata', 4, 'IN', NULL, NULL);

-- -------------------------------------------------------------- permissions --
INSERT INTO permissions (code, module, description) VALUES
    -- IDENTITY
    ('USER_VIEW','IDENTITY','View user list and details'),
    ('USER_CREATE','IDENTITY','Create users'),
    ('USER_UPDATE','IDENTITY','Edit users and assign roles'),
    ('USER_DEACTIVATE','IDENTITY','Activate/deactivate users'),
    ('USER_PASSWORD_RESET','IDENTITY','Reset another user''s password'),
    ('ROLE_VIEW','IDENTITY','View roles and permissions'),
    ('ROLE_CREATE','IDENTITY','Create roles'),
    ('ROLE_UPDATE','IDENTITY','Edit roles and their permission sets'),
    ('ROLE_PERMISSION_ASSIGN','IDENTITY','Assign/revoke role permissions'),
    -- COMPANY
    ('COMPANY_VIEW','COMPANY','View company configuration'),
    ('COMPANY_UPDATE','COMPANY','Edit company configuration'),
    -- CATALOG
    ('CATEGORY_VIEW','CATALOG','View category tree'),
    ('CATEGORY_CREATE','CATALOG','Create categories'),
    ('CATEGORY_UPDATE','CATALOG','Edit categories'),
    ('CATEGORY_ARCHIVE','CATALOG','Archive/restore categories'),
    ('BRAND_VIEW','CATALOG','View brands'),
    ('BRAND_CREATE','CATALOG','Create brands'),
    ('BRAND_UPDATE','CATALOG','Edit brands'),
    ('BRAND_ARCHIVE','CATALOG','Archive/restore brands'),
    ('ATTRIBUTE_VIEW','CATALOG','View dynamic attribute definitions'),
    ('ATTRIBUTE_CREATE','CATALOG','Create attribute definitions and options'),
    ('ATTRIBUTE_UPDATE','CATALOG','Edit attribute definitions and options'),
    ('ATTRIBUTE_ARCHIVE','CATALOG','Archive attributes'),
    ('ATTRIBUTE_BIND','CATALOG','Bind attributes to categories'),
    -- PRODUCT
    ('PRODUCT_VIEW','PRODUCT','View products'),
    ('PRODUCT_CREATE','PRODUCT','Create products'),
    ('PRODUCT_UPDATE','PRODUCT','Edit products'),
    ('PRODUCT_ARCHIVE','PRODUCT','Archive products'),
    ('PRODUCT_HISTORY_VIEW','PRODUCT','View product change history (audit)'),
    ('VARIANT_VIEW','PRODUCT','View product variants'),
    ('VARIANT_CREATE','PRODUCT','Create variants and variant matrix'),
    ('VARIANT_UPDATE','PRODUCT','Edit variants, sizes, packaging, prices'),
    ('SKU_GENERATE','PRODUCT','Generate SKUs for variants'),
    ('BARCODE_VIEW','PRODUCT','View barcodes and QR previews'),
    ('BARCODE_GENERATE','PRODUCT','Generate/regenerate barcodes'),
    ('MEDIA_UPLOAD','PRODUCT','Upload product images'),
    ('MEDIA_DELETE','PRODUCT','Delete/reorder product images'),
    ('PRODUCT_IMPORT','PRODUCT','Import products from CSV'),
    ('PRODUCT_EXPORT','PRODUCT','Export products to CSV'),
    ('IMPORT_JOB_VIEW','PRODUCT','View import/export job history'),
    -- PRICING
    ('PRICE_UPDATE','PRICING','Change variant selling prices'),
    ('PRICE_HISTORY_VIEW','PRICING','View price history'),
    ('COST_VIEW','PRICING','View purchase cost and margin data (restricted)'),
    -- AUDIT
    ('AUDIT_VIEW','AUDIT','View audit log'),
    -- SYSTEM
    ('SETTINGS_VIEW','SYSTEM','View system settings'),
    ('SETTINGS_UPDATE','SYSTEM','Edit system settings (SKU template, barcode strategy, media limits)'),
    ('SECURITY_EVENT_VIEW','SYSTEM','View security events'),
    -- CORE
    ('DASHBOARD_VIEW','CORE','View business dashboard'),
    ('PROFILE_SELF_UPDATE','CORE','Update own profile and password');

-- ------------------------------------------------------------------- roles ---
INSERT INTO roles (code, name, description, is_system) VALUES
    ('SUPER_ADMIN','Super Admin','Unrestricted access including system settings and security', true),
    ('ADMINISTRATOR','Administrator','Full operational administration of the ERP', true),
    ('PRODUCT_MANAGER','Product Manager','Catalog, products, variants, media, import/export and pricing', true),
    ('INVENTORY_MANAGER','Inventory Manager','Variants, SKU/barcode operations and stock readiness', true),
    ('SALES_USER','Sales User','Retail/wholesale sales operations (Phase 2 POS readiness)', true),
    ('WAREHOUSE_USER','Warehouse User','Warehouse operations and product identification', true),
    ('FINANCE_USER','Finance User','Prices, costs and finance reporting', true),
    ('READ_ONLY_USER','Read-only User','View-only access to catalog data', true);

-- ------------------------------------------------------------ role grants ---
-- SUPER_ADMIN / ADMINISTRATOR: everything
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.code IN ('SUPER_ADMIN','ADMINISTRATOR');

-- PRODUCT_MANAGER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','CATEGORY_CREATE','CATEGORY_UPDATE','CATEGORY_ARCHIVE',
    'BRAND_VIEW','BRAND_CREATE','BRAND_UPDATE','BRAND_ARCHIVE',
    'ATTRIBUTE_VIEW','ATTRIBUTE_CREATE','ATTRIBUTE_UPDATE','ATTRIBUTE_ARCHIVE','ATTRIBUTE_BIND',
    'PRODUCT_VIEW','PRODUCT_CREATE','PRODUCT_UPDATE','PRODUCT_ARCHIVE','PRODUCT_HISTORY_VIEW',
    'VARIANT_VIEW','VARIANT_CREATE','VARIANT_UPDATE',
    'SKU_GENERATE','BARCODE_VIEW','BARCODE_GENERATE',
    'MEDIA_UPLOAD','MEDIA_DELETE',
    'PRODUCT_IMPORT','PRODUCT_EXPORT','IMPORT_JOB_VIEW',
    'PRICE_UPDATE','PRICE_HISTORY_VIEW'])
WHERE r.code = 'PRODUCT_MANAGER';

-- INVENTORY_MANAGER: no selling-price or cost authority
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','BRAND_VIEW','ATTRIBUTE_VIEW',
    'PRODUCT_VIEW','PRODUCT_HISTORY_VIEW',
    'VARIANT_VIEW','VARIANT_CREATE','VARIANT_UPDATE',
    'SKU_GENERATE','BARCODE_VIEW','BARCODE_GENERATE',
    'MEDIA_UPLOAD','MEDIA_DELETE',
    'PRODUCT_IMPORT','PRODUCT_EXPORT','IMPORT_JOB_VIEW'])
WHERE r.code = 'INVENTORY_MANAGER';

-- SALES_USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','BRAND_VIEW',
    'PRODUCT_VIEW','VARIANT_VIEW','BARCODE_VIEW'])
WHERE r.code = 'SALES_USER';

-- WAREHOUSE_USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','BRAND_VIEW',
    'PRODUCT_VIEW','VARIANT_VIEW','BARCODE_VIEW','BARCODE_GENERATE','MEDIA_UPLOAD'])
WHERE r.code = 'WAREHOUSE_USER';

-- FINANCE_USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','BRAND_VIEW',
    'PRODUCT_VIEW','VARIANT_VIEW','PRODUCT_EXPORT',
    'PRICE_UPDATE','PRICE_HISTORY_VIEW','COST_VIEW'])
WHERE r.code = 'FINANCE_USER';

-- READ_ONLY_USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = ANY(ARRAY[
    'DASHBOARD_VIEW','PROFILE_SELF_UPDATE',
    'CATEGORY_VIEW','BRAND_VIEW','ATTRIBUTE_VIEW',
    'PRODUCT_VIEW','VARIANT_VIEW','BARCODE_VIEW','PRODUCT_HISTORY_VIEW','IMPORT_JOB_VIEW'])
WHERE r.code = 'READ_ONLY_USER';

-- ----------------------------------------------- dynamic attribute engine ---
DO $$
DECLARE
    comp uuid;
    a_shoe_size uuid; a_cloth_size uuid; a_color uuid; a_gender uuid;
    a_material uuid; a_fabric uuid; a_fit uuid; a_pack uuid; a_origin uuid;
BEGIN
    SELECT id INTO comp FROM companies WHERE code = 'MC';

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'shoe_size_uk','Shoe Size (UK)','SIZE','VARIANT',true,true) RETURNING id INTO a_shoe_size;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_shoe_size,'UK 5','UK 5',10),(a_shoe_size,'UK 5.5','UK 5.5',15),
        (a_shoe_size,'UK 6','UK 6',20),(a_shoe_size,'UK 6.5','UK 6.5',25),
        (a_shoe_size,'UK 7','UK 7',30),(a_shoe_size,'UK 7.5','UK 7.5',35),
        (a_shoe_size,'UK 8','UK 8',40),(a_shoe_size,'UK 8.5','UK 8.5',45),
        (a_shoe_size,'UK 9','UK 9',50),(a_shoe_size,'UK 9.5','UK 9.5',55),
        (a_shoe_size,'UK 10','UK 10',60),(a_shoe_size,'UK 10.5','UK 10.5',65),
        (a_shoe_size,'UK 11','UK 11',70),(a_shoe_size,'UK 12','UK 12',80);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'clothing_size','Clothing Size','SIZE','VARIANT',true,true) RETURNING id INTO a_cloth_size;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_cloth_size,'XS','XS',10),(a_cloth_size,'S','S',20),(a_cloth_size,'M','M',30),
        (a_cloth_size,'L','L',40),(a_cloth_size,'XL','XL',50),(a_cloth_size,'XXL','XXL',60),
        (a_cloth_size,'3XL','3XL',70),(a_cloth_size,'FREE SIZE','Free Size',80);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'color','Colour','COLOR','VARIANT',true,true) RETURNING id INTO a_color;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_color,'White','White',10),(a_color,'Black','Black',20),(a_color,'Blue','Blue',30),
        (a_color,'Navy','Navy',40),(a_color,'Grey','Grey',50),(a_color,'Red','Red',60),
        (a_color,'Green','Green',70),(a_color,'Olive','Olive',80),(a_color,'Beige','Beige',90),
        (a_color,'Pink','Pink',100),(a_color,'Maroon','Maroon',110),(a_color,'Brown','Brown',120);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'gender','Gender / Segment','SELECT','PRODUCT',false,true) RETURNING id INTO a_gender;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_gender,'MEN','Men',10),(a_gender,'WOMEN','Women',20),
        (a_gender,'BOYS','Boys',30),(a_gender,'GIRLS','Girls',40),(a_gender,'UNISEX','Unisex',50);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'material','Material','TEXT','PRODUCT',false,true) RETURNING id INTO a_material;

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'fabric','Fabric','TEXT','PRODUCT',false,true) RETURNING id INTO a_fabric;

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'fit','Fit','SELECT','PRODUCT',false,true) RETURNING id INTO a_fit;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_fit,'REGULAR','Regular',10),(a_fit,'SLIM','Slim',20),(a_fit,'LOOSE','Loose',30);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'packaging_type','Packaging','SELECT','VARIANT',false,true) RETURNING id INTO a_pack;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_pack,'BOX','Box',10),(a_pack,'WITHOUT_BOX','Without Box',20);

    INSERT INTO attribute_definitions (company_id, code, name, data_type, level, is_variant_dimension, is_system)
    VALUES (comp,'origin','Origin','SELECT','PRODUCT',false,true) RETURNING id INTO a_origin;
    INSERT INTO attribute_options (attribute_id, value, label, sort_order) VALUES
        (a_origin,'CHINA','China',10),(a_origin,'INDIA','India',20);

    -- ---------------------------------------------------- starter categories --
    DECLARE
        cat_footwear uuid; cat_men_f uuid; cat_women_f uuid; cat_kids_f uuid;
        cat_clothing uuid; cat_men_c uuid; cat_women_c uuid; cat_kids_c uuid;
        cat_access uuid;
    BEGIN
        INSERT INTO categories (company_id, code, name, type, depth, sort_order)
            VALUES (comp,'FOOTWEAR','Footwear','SHOES',0,10) RETURNING id INTO cat_footwear;
        UPDATE categories SET path = '/' || id WHERE id = cat_footwear;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_footwear,'MENS-FOOTWEAR','Men''s Footwear','SHOES',1,10) RETURNING id INTO cat_men_f;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_footwear,'WOMENS-FOOTWEAR','Women''s Footwear','SHOES',1,20) RETURNING id INTO cat_women_f;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_footwear,'KIDS-FOOTWEAR','Kids'' Footwear','SHOES',1,30) RETURNING id INTO cat_kids_f;
        UPDATE categories SET path = (SELECT path FROM categories WHERE id = cat_footwear) || '/' || id
            WHERE id IN (cat_men_f, cat_women_f, cat_kids_f);

        INSERT INTO categories (company_id, code, name, type, depth, sort_order)
            VALUES (comp,'CLOTHING','Clothing','CLOTHING',0,20) RETURNING id INTO cat_clothing;
        UPDATE categories SET path = '/' || id WHERE id = cat_clothing;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_clothing,'MENS-CLOTHING','Men''s Clothing','CLOTHING',1,10) RETURNING id INTO cat_men_c;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_clothing,'WOMENS-CLOTHING','Women''s Clothing','CLOTHING',1,20) RETURNING id INTO cat_women_c;
        INSERT INTO categories (company_id, parent_id, code, name, type, depth, sort_order)
            VALUES (comp,cat_clothing,'KIDS-CLOTHING','Kids'' Clothing','CLOTHING',1,30) RETURNING id INTO cat_kids_c;
        UPDATE categories SET path = (SELECT path FROM categories WHERE id = cat_clothing) || '/' || id
            WHERE id IN (cat_men_c, cat_women_c, cat_kids_c);

        INSERT INTO categories (company_id, code, name, type, depth, sort_order)
            VALUES (comp,'ACCESSORIES','Accessories','GENERAL',0,30) RETURNING id INTO cat_access;
        UPDATE categories SET path = '/' || id WHERE id = cat_access;

        -- attribute bindings on top-level categories; children inherit at runtime
        INSERT INTO category_attributes (category_id, attribute_id, is_required, sort_order) VALUES
            (cat_footwear, a_shoe_size, true,  10),
            (cat_footwear, a_color,     true,  20),
            (cat_footwear, a_gender,    false, 30),
            (cat_footwear, a_material,  false, 40),
            (cat_footwear, a_origin,    false, 50),
            (cat_clothing, a_cloth_size, true, 10),
            (cat_clothing, a_color,      true, 20),
            (cat_clothing, a_gender,     false, 30),
            (cat_clothing, a_fabric,     false, 40),
            (cat_clothing, a_fit,        false, 50),
            (cat_access,   a_color,      false, 10);
    END;
END $$;

-- -------------------------------------------- SKU sequence + runtime config ---
INSERT INTO sku_sequences (pattern_key, next_value) VALUES ('SKU-DEFAULT', 1);

INSERT INTO system_settings (setting_key, setting_value, description) VALUES
    ('sku_generation', '{"template":"MC-{CAT}-{ORIGIN}-{BRAND}-{ARTICLE}-{COLOR}-{SIZE}","fallbackSequencePadding":3}',
     'SKU template. Tokens: {CAT} {ORIGIN} {BRAND} {ARTICLE} {COLOR} {SIZE} {SEQ}. Admin-configurable.'),
    ('barcode_generation', '{"defaultSymbology":"CODE128","qrContainsLookupUrl":true,"publicLookupBaseUrl":"https://erp.mcollection.in/l","code128Prefix":"MC"}',
     'Barcode/QR strategy. QR payload = publicLookupBaseUrl + "/" + barcode code.'),
    ('media_limits', '{"maxFileSizeMb":5,"allowedMimeTypes":["image/jpeg","image/png","image/webp"]}',
     'Product media upload constraints.'),
    ('import_limits', '{"maxRows":5000,"maxFileSizeMb":10}',
     'CSV import limits.');
