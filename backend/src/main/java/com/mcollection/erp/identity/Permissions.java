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
    // WHOLESALE (Phase 5)
    public static final String WHOLESALE_ACCESS = "WHOLESALE_ACCESS";
    public static final String CUSTOMER_CREATE = "CUSTOMER_CREATE";
    public static final String CUSTOMER_EDIT = "CUSTOMER_EDIT";
    public static final String CUSTOMER_BLOCK = "CUSTOMER_BLOCK";
    public static final String PRICE_LIST_VIEW = "PRICE_LIST_VIEW";
    public static final String PRICE_LIST_CREATE = "PRICE_LIST_CREATE";
    public static final String PRICE_LIST_EDIT = "PRICE_LIST_EDIT";
    public static final String PRICE_OVERRIDE = "PRICE_OVERRIDE";
    public static final String QUOTATION_CREATE = "QUOTATION_CREATE";
    public static final String QUOTATION_APPROVE = "QUOTATION_APPROVE";
    public static final String SALES_ORDER_CREATE = "SALES_ORDER_CREATE";
    public static final String SALES_ORDER_APPROVE = "SALES_ORDER_APPROVE";
    public static final String SALES_ORDER_CANCEL = "SALES_ORDER_CANCEL";
    public static final String ORDER_FULFILL = "ORDER_FULFILL";
    public static final String CREDIT_VIEW = "CREDIT_VIEW";
    public static final String CREDIT_LIMIT_EDIT = "CREDIT_LIMIT_EDIT";
    public static final String CREDIT_OVERRIDE_APPROVE = "CREDIT_OVERRIDE_APPROVE";
    public static final String PAYMENT_COLLECTION_CREATE = "PAYMENT_COLLECTION_CREATE";
    public static final String PAYMENT_VERIFY = "PAYMENT_VERIFY";
    public static final String PAYMENT_ALLOCATE = "PAYMENT_ALLOCATE";
    public static final String PAYMENT_REVERSE = "PAYMENT_REVERSE";
    public static final String CUSTOMER_STATEMENT_VIEW = "CUSTOMER_STATEMENT_VIEW";
    public static final String WHOLESALE_RETURN_CREATE = "WHOLESALE_RETURN_CREATE";
    public static final String WHOLESALE_RETURN_APPROVE = "WHOLESALE_RETURN_APPROVE";
    public static final String CREDIT_NOTE_CREATE = "CREDIT_NOTE_CREATE";
    public static final String WHOLESALE_REPORT_VIEW = "WHOLESALE_REPORT_VIEW";
    // INTEGRATIONS (Phase 6)
    public static final String INTEGRATION_ACCESS = "INTEGRATION_ACCESS";
    public static final String INTEGRATION_CHANNEL_VIEW = "INTEGRATION_CHANNEL_VIEW";
    public static final String INTEGRATION_CHANNEL_CREATE = "INTEGRATION_CHANNEL_CREATE";
    public static final String INTEGRATION_CHANNEL_EDIT = "INTEGRATION_CHANNEL_EDIT";
    public static final String INTEGRATION_CHANNEL_CONNECT = "INTEGRATION_CHANNEL_CONNECT";
    public static final String INTEGRATION_CHANNEL_DISCONNECT = "INTEGRATION_CHANNEL_DISCONNECT";
    public static final String INTEGRATION_CREDENTIAL_MANAGE = "INTEGRATION_CREDENTIAL_MANAGE";
    public static final String INTEGRATION_PRODUCT_MAP = "INTEGRATION_PRODUCT_MAP";
    public static final String INTEGRATION_PRODUCT_PUBLISH = "INTEGRATION_PRODUCT_PUBLISH";
    public static final String INTEGRATION_PRICE_SYNC = "INTEGRATION_PRICE_SYNC";
    public static final String INTEGRATION_INVENTORY_SYNC = "INTEGRATION_INVENTORY_SYNC";
    public static final String INTEGRATION_ORDER_VIEW = "INTEGRATION_ORDER_VIEW";
    public static final String INTEGRATION_ORDER_RETRY = "INTEGRATION_ORDER_RETRY";
    public static final String INTEGRATION_WEBHOOK_VIEW = "INTEGRATION_WEBHOOK_VIEW";
    public static final String INTEGRATION_JOB_MANAGE = "INTEGRATION_JOB_MANAGE";
    public static final String INTEGRATION_ERROR_RESOLVE = "INTEGRATION_ERROR_RESOLVE";
    public static final String INTEGRATION_RECONCILIATION_VIEW = "INTEGRATION_RECONCILIATION_VIEW";

    // ACCOUNTING (Phase 7)
    public static final String ACCOUNTING_VIEW = "ACCOUNTING_VIEW";
    public static final String ACCOUNTING_SETTINGS_MANAGE = "ACCOUNTING_SETTINGS_MANAGE";
    public static final String CHART_OF_ACCOUNTS_MANAGE = "CHART_OF_ACCOUNTS_MANAGE";
    public static final String JOURNAL_CREATE = "JOURNAL_CREATE";
    public static final String JOURNAL_APPROVE = "JOURNAL_APPROVE";
    public static final String JOURNAL_POST = "JOURNAL_POST";
    public static final String JOURNAL_REVERSE = "JOURNAL_REVERSE";
    public static final String BANK_VIEW = "BANK_VIEW";
    public static final String BANK_RECONCILE = "BANK_RECONCILE";
    public static final String EXPENSE_CREATE = "EXPENSE_CREATE";
    public static final String EXPENSE_APPROVE = "EXPENSE_APPROVE";
    public static final String EXPENSE_POST = "EXPENSE_POST";
    public static final String FINANCIAL_REPORT_VIEW = "FINANCIAL_REPORT_VIEW";
    public static final String ACCOUNTING_PERIOD_CLOSE = "ACCOUNTING_PERIOD_CLOSE";
    public static final String ACCOUNTING_PERIOD_REOPEN = "ACCOUNTING_PERIOD_REOPEN";

    // GST (Phase 8)
    public static final String GST_VIEW = "GST_VIEW";
    public static final String GST_CONFIGURATION_MANAGE = "GST_CONFIGURATION_MANAGE";
    public static final String GST_REGISTRATION_MANAGE = "GST_REGISTRATION_MANAGE";
    public static final String GST_HSN_MANAGE = "GST_HSN_MANAGE";
    public static final String GST_RATE_MANAGE = "GST_RATE_MANAGE";
    public static final String GST_RATE_APPROVE = "GST_RATE_APPROVE";
    public static final String GST_INVOICE_VIEW = "GST_INVOICE_VIEW";
    public static final String GST_RETURN_PREPARE = "GST_RETURN_PREPARE";
    public static final String GST_RETURN_APPROVE = "GST_RETURN_APPROVE";
    public static final String GST_RETURN_EXPORT = "GST_RETURN_EXPORT";
    public static final String GST_RETURN_FILE_STATUS_UPDATE = "GST_RETURN_FILE_STATUS_UPDATE";
    public static final String GST_RECONCILIATION_MANAGE = "GST_RECONCILIATION_MANAGE";
    public static final String GST_EINVOICE_MANAGE = "GST_EINVOICE_MANAGE";
    public static final String GST_EWAYBILL_MANAGE = "GST_EWAYBILL_MANAGE";
    public static final String GST_COMPLIANCE_VIEW = "GST_COMPLIANCE_VIEW";
    public static final String GST_COMPLIANCE_RESOLVE = "GST_COMPLIANCE_RESOLVE";
    // AUDIT / SYSTEM / CORE
    public static final String AUDIT_VIEW = "AUDIT_VIEW";
    public static final String SETTINGS_VIEW = "SETTINGS_VIEW";
    public static final String SETTINGS_UPDATE = "SETTINGS_UPDATE";
    public static final String SECURITY_EVENT_VIEW = "SECURITY_EVENT_VIEW";
    public static final String DASHBOARD_VIEW = "DASHBOARD_VIEW";
    public static final String PROFILE_SELF_UPDATE = "PROFILE_SELF_UPDATE";
}
