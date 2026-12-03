app_name = "m_collection_erp"
app_title = "M Collection ERP"
app_publisher = "M Collection"
app_description = "M Collection ERP — footwear retail ERP on ERPNext (no AI, native UI preserved, no core patches)"
app_email = "erp@m-collection.local"
app_license = "mit"

# ---------------------------------------------------------------------------
# Ground rules (project MASTER PROMPT):
#   * No AI / LLM / chatbot / external AI services anywhere in this app — all
#     automation is deterministic (Python hooks, validation rules, workflows,
#     scheduled jobs).
#   * Native ERPNext UI is preserved — only custom fields, reports, print
#     formats and shortcuts are added.
#   * ERPNext / Frappe core is never modified.
# ---------------------------------------------------------------------------

required_apps = ["frappe/erpnext"]

before_install = ["m_collection_erp.setup.before_install_check.run"]
after_install = ["m_collection_erp.setup.demo_data.seed_all"]

fixtures = [
    "custom_field.json",
    "property_setter.json",
]

# ---------------------------------------------------------------------------
# DocType lifecycle hooks — all logic lives in m_collection_erp.setup.*
# ---------------------------------------------------------------------------
doc_events = {
    "MC Shoe Series": {
        "validate": "m_collection_erp.setup.naming.validate_series",
        "on_submit": "m_collection_erp.setup.naming.on_series_submit",
    },
    "MC Footwear Intake": {
        "validate": "m_collection_erp.setup.naming.validate_intake",
        "on_submit": "m_collection_erp.setup.naming.on_intake_submit",
        "on_cancel": "m_collection_erp.setup.naming.on_intake_cancel",
    },
    "MC Naming Code": {
        "validate": "m_collection_erp.setup.naming.validate_naming_code",
    },
    "MC Shelf Row": {
        "validate": "m_collection_erp.setup.shelf_rows.validate_row_doc",
    },
    "MC Return Request": {
        "on_update": "m_collection_erp.setup.returns.handle_state_change",
    },
    "Item": {
        "validate": "m_collection_erp.setup.naming.guard_variant_attributes",
    },
    "Stock Entry": {
        "validate": [
            "m_collection_erp.setup.returns.inspection_gate",
            "m_collection_erp.setup.automation.writeoff_gate",
            "m_collection_erp.setup.shelf_rows.validate_rows",
        ],
    },
    "Sales Invoice": {
        "validate": "m_collection_erp.setup.sales_channel.require_channel",
        "before_submit": [
            "m_collection_erp.setup.gst_control.validate_gst_mode",
            "m_collection_erp.setup.gst_control.validate_return_mode",
        ],
    },
    "POS Invoice": {
        "validate": "m_collection_erp.setup.sales_channel.require_channel",
        "before_submit": [
            "m_collection_erp.setup.gst_control.validate_gst_mode",
            "m_collection_erp.setup.gst_control.validate_return_mode",
        ],
    },
    "Delivery Note": {
        "validate": "m_collection_erp.setup.sales_channel.require_channel_dn",
    },
    "Payment Entry": {
        "validate": "m_collection_erp.setup.sales_channel.require_channel_pe",
    },
}

# ---------------------------------------------------------------------------
# Scheduled automation (Module: daily operations) — five deterministic jobs
# ---------------------------------------------------------------------------
scheduler_events = {
    "cron": {
        "0 1 * * *": [
            "m_collection_erp.setup.automation.mc_release_expired_reservations",
        ],
        "0 6 * * *": [
            "m_collection_erp.setup.automation.mc_low_stock_scan",
        ],
        "30 6 * * *": [
            "m_collection_erp.setup.automation.mc_cod_mismatch_alert",
        ],
        "0 8 * * *": [
            "m_collection_erp.setup.automation.mc_daily_channel_sales",
        ],
        "0 10 * * *": [
            "m_collection_erp.setup.automation.mc_pending_payment_reminders",
        ],
    },
}

# Vendored scanner asset (no runtime CDN): served from app public assets.
web_include_assets = [
    {"type": "js", "src": "/assets/m_collection_erp/js/html5-qrcode.min.js"},
]
