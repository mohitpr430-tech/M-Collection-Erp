package com.mcollection.erp.identity;

/**
 * Permission codes used with @PreAuthorize. Codes exist as data in the
 * permissions table (seeded in V2); new modules add codes there — never
 * hardcode checks outside this file.
 */
public final class Permissions {
    private Permissions() {}

    // IDENTITY
    public static final String USER_VIEW = "USER_VIEW";
    public static final String USER_CREATE = "USER_CREATE";
    public static final String USER_UPDATE = "USER_UPDATE";
    public static final String USER_DEACTIVATE = "USER_DEACTIVATE";
    public static final String USER_PASSWORD_RESET = "USER_PASSWORD_RESET";
    public static final String ROLE_VIEW = "ROLE_VIEW";
    public static final String ROLE_CREATE = "ROLE_CREATE";
    public static final String ROLE_UPDATE = "ROLE_UPDATE";
    public static final String ROLE_PERMISSION_ASSIGN = "ROLE_PERMISSION_ASSIGN";
    // COMPANY
    public static final String COMPANY_VIEW = "COMPANY_VIEW";
    public static final String COMPANY_UPDATE = "COMPANY_UPDATE";
    // CATALOG
    public static final String CATEGORY_VIEW = "CATEGORY_VIEW";
    public static final String CATEGORY_CREATE = "CATEGORY_CREATE";
    public static final String CATEGORY_UPDATE = "CATEGORY_UPDATE";
    public static final String CATEGORY_ARCHIVE = "CATEGORY_ARCHIVE";
    public static final String BRAND_VIEW = "BRAND_VIEW";
    public static final String BRAND_CREATE = "BRAND_CREATE";
    public static final String BRAND_UPDATE = "BRAND_UPDATE";
    public static final String BRAND_ARCHIVE = "BRAND_ARCHIVE";
    public static final String ATTRIBUTE_VIEW = "ATTRIBUTE_VIEW";
    public static final String ATTRIBUTE_CREATE = "ATTRIBUTE_CREATE";
    public static final String ATTRIBUTE_UPDATE = "ATTRIBUTE_UPDATE";
    public static final String ATTRIBUTE_ARCHIVE = "ATTRIBUTE_ARCHIVE";
    public static final String ATTRIBUTE_BIND = "ATTRIBUTE_BIND";
    // PRODUCT
    public static final String PRODUCT_VIEW = "PRODUCT_VIEW";
    public static final String PRODUCT_CREATE = "PRODUCT_CREATE";
    public static final String PRODUCT_UPDATE = "PRODUCT_UPDATE";
    public static final String PRODUCT_ARCHIVE = "PRODUCT_ARCHIVE";
    public static final String PRODUCT_HISTORY_VIEW = "PRODUCT_HISTORY_VIEW";
    public static final String VARIANT_VIEW = "VARIANT_VIEW";
    public static final String VARIANT_CREATE = "VARIANT_CREATE";
    public static final String VARIANT_UPDATE = "VARIANT_UPDATE";
    public static final String SKU_GENERATE = "SKU_GENERATE";
    public static final String BARCODE_VIEW = "BARCODE_VIEW";
    public static final String BARCODE_GENERATE = "BARCODE_GENERATE";
    public static final String MEDIA_UPLOAD = "MEDIA_UPLOAD";
    public static final String MEDIA_DELETE = "MEDIA_DELETE";
    public static final String PRODUCT_IMPORT = "PRODUCT_IMPORT";
    public static final String PRODUCT_EXPORT = "PRODUCT_EXPORT";
    public static final String IMPORT_JOB_VIEW = "IMPORT_JOB_VIEW";
    // PRICING
    public static final String PRICE_UPDATE = "PRICE_UPDATE";
    public static final String PRICE_HISTORY_VIEW = "PRICE_HISTORY_VIEW";
    public static final String COST_VIEW = "COST_VIEW";
    // WAREHOUSE (Phase 2)
    public static final String WAREHOUSE_VIEW = "WAREHOUSE_VIEW";
    public static final String WAREHOUSE_CREATE = "WAREHOUSE_CREATE";
    public static final String WAREHOUSE_EDIT = "WAREHOUSE_EDIT";
    public static final String LOCATION_VIEW = "LOCATION_VIEW";
    public static final String LOCATION_CREATE = "LOCATION_CREATE";
    public static final String LOCATION_EDIT = "LOCATION_EDIT";
    public static final String LOCATION_CAPACITY_OVERRIDE = "LOCATION_CAPACITY_OVERRIDE";
    // INVENTORY (Phase 2)
    public static final String INVENTORY_VIEW = "INVENTORY_VIEW";
    public static final String INVENTORY_LEDGER_VIEW = "INVENTORY_LEDGER_VIEW";
    public static final String INVENTORY_OPENING_STOCK = "INVENTORY_OPENING_STOCK";
    public static final String INVENTORY_MOVEMENT_CREATE = "INVENTORY_MOVEMENT_CREATE";
    public static final String INVENTORY_MOVEMENT_REVERSE = "INVENTORY_MOVEMENT_REVERSE";
    public static final String INVENTORY_ADJUSTMENT_CREATE = "INVENTORY_ADJUSTMENT_CREATE";
    public static final String INVENTORY_ADJUSTMENT_APPROVE = "INVENTORY_ADJUSTMENT_APPROVE";
    public static final String INVENTORY_STOCK_COUNT = "INVENTORY_STOCK_COUNT";
    public static final String INVENTORY_STOCK_COUNT_APPROVE = "INVENTORY_STOCK_COUNT_APPROVE";
    public static final String INVENTORY_RESERVATION_MANAGE = "INVENTORY_RESERVATION_MANAGE";
    public static final String INVENTORY_THRESHOLD_EDIT = "INVENTORY_THRESHOLD_EDIT";
    // BARCODE (Phase 2)
    public static final String BARCODE_SCAN = "BARCODE_SCAN";
    public static final String BARCODE_LOOKUP_SETTINGS = "BARCODE_LOOKUP_SETTINGS";
    // SUPPLIER (Phase 3)
    public static final String SUPPLIER_VIEW = "SUPPLIER_VIEW";
    public static final String SUPPLIER_CREATE = "SUPPLIER_CREATE";
    public static final String SUPPLIER_EDIT = "SUPPLIER_EDIT";
    public static final String SUPPLIER_BLOCK = "SUPPLIER_BLOCK";
    // PURCHASE (Phase 3)
    public static final String PURCHASE_VIEW = "PURCHASE_VIEW";
    public static final String PURCHASE_CREATE = "PURCHASE_CREATE";
    public static final String PURCHASE_EDIT = "PURCHASE_EDIT";
    public static final String PURCHASE_SUBMIT = "PURCHASE_SUBMIT";
    public static final String PURCHASE_APPROVE = "PURCHASE_APPROVE";
    public static final String PURCHASE_CANCEL = "PURCHASE_CANCEL";
    // GRN (Phase 3)
    public static final String GRN_VIEW = "GRN_VIEW";
    public static final String GRN_CREATE = "GRN_CREATE";
    public static final String GRN_INSPECT = "GRN_INSPECT";
    public static final String GRN_POST = "GRN_POST";
    // LANDED COST (Phase 3)
    public static final String LANDED_COST_VIEW = "LANDED_COST_VIEW";
    public static final String LANDED_COST_CREATE = "LANDED_COST_CREATE";
    public static final String LANDED_COST_APPROVE = "LANDED_COST_APPROVE";
    // PURCHASE RETURN (Phase 3)
    public static final String PURCHASE_RETURN_VIEW = "PURCHASE_RETURN_VIEW";
    public static final String PURCHASE_RETURN_CREATE = "PURCHASE_RETURN_CREATE";
    public static final String PURCHASE_RETURN_APPROVE = "PURCHASE_RETURN_APPROVE";
    public static final String PURCHASE_RETURN_POST = "PURCHASE_RETURN_POST";
    // PAYABLE / COSTING (Phase 3)
    public static final String SUPPLIER_BALANCE_VIEW = "SUPPLIER_BALANCE_VIEW";
    public static final String PURCHASE_COST_VIEW = "PURCHASE_COST_VIEW";
    // POS (Phase 4)
    public static final String POS_ACCESS = "POS_ACCESS";
    public static final String POS_CREATE_SALE = "POS_CREATE_SALE";
    public static final String POS_HOLD_SALE = "POS_HOLD_SALE";
    public static final String POS_RESUME_SALE = "POS_RESUME_SALE";
    public static final String POS_APPLY_DISCOUNT = "POS_APPLY_DISCOUNT";
    public static final String POS_APPROVE_DISCOUNT = "POS_APPROVE_DISCOUNT";
    public static final String POS_PROCESS_PAYMENT = "POS_PROCESS_PAYMENT";
    public static final String POS_VERIFY_UPI = "POS_VERIFY_UPI";
    public static final String POS_CANCEL_SALE = "POS_CANCEL_SALE";
    public static final String POS_REPRINT_INVOICE = "POS_REPRINT_INVOICE";
    public static final String POS_CREATE_RETURN = "POS_CREATE_RETURN";
    public static final String POS_APPROVE_RETURN = "POS_APPROVE_RETURN";
    public static final String POS_PROCESS_REFUND = "POS_PROCESS_REFUND";
    public static final String POS_OPEN_SHIFT = "POS_OPEN_SHIFT";
    public static final String POS_CLOSE_SHIFT = "POS_CLOSE_SHIFT";
    public static final String POS_VIEW_SALES_REPORT = "POS_VIEW_SALES_REPORT";
    public static final String POS_VIEW_CASHIER_REPORT = "POS_VIEW_CASHIER_REPORT";
    public static final String POS_MANAGE_SETTINGS = "POS_MANAGE_SETTINGS";
    // AUDIT / SYSTEM / CORE
    public static final String AUDIT_VIEW = "AUDIT_VIEW";
    public static final String SETTINGS_VIEW = "SETTINGS_VIEW";
    public static final String SETTINGS_UPDATE = "SETTINGS_UPDATE";
    public static final String SECURITY_EVENT_VIEW = "SECURITY_EVENT_VIEW";
    public static final String DASHBOARD_VIEW = "DASHBOARD_VIEW";
    public static final String PROFILE_SELF_UPDATE = "PROFILE_SELF_UPDATE";
}
