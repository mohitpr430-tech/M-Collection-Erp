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
    // AUDIT / SYSTEM / CORE
    public static final String AUDIT_VIEW = "AUDIT_VIEW";
    public static final String SETTINGS_VIEW = "SETTINGS_VIEW";
    public static final String SETTINGS_UPDATE = "SETTINGS_UPDATE";
    public static final String SECURITY_EVENT_VIEW = "SECURITY_EVENT_VIEW";
    public static final String DASHBOARD_VIEW = "DASHBOARD_VIEW";
    public static final String PROFILE_SELF_UPDATE = "PROFILE_SELF_UPDATE";
}
