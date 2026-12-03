# Demo/bootstrap data for M Collection ERP (idempotent). The authoritative
# site database is restored from the recovery dump; this seeder exists so a
# fresh install reaches the same deterministic starting point. Everything is
# plain configuration — no AI anywhere.

import frappe
from frappe import _
from frappe.utils import add_days, nowdate, today

COMPANY = "M Collection"
GSTIN = "24ABCDE1234F1Z6"

SHELF_LABEL_HTML = """<div style="border: 3px solid #000; padding: 12px; width: 340px; text-align: center; font-family: Arial, sans-serif; page-break-inside: avoid;">
  <div style="font-size: 15px; letter-spacing: 2px; font-weight: bold;">M COLLECTION</div>
  <div style="font-size: 30px; font-weight: bold; margin: 8px 0;">{{ doc.name }}</div>
  <div style="font-size: 14px; color: #333;">{{ doc.warehouse_name }}</div>
  <img src="/assets/m_collection_erp/images/shelf-labels/{{ doc.name.split(' - ')[0] }}.png" alt="{{ doc.name }}"
       style="width: 270px; margin-top: 10px;">
</div>"""


def seed_all():
    ensure_company()
    from m_collection_erp.setup import customers, inventory, naming, pos, shelf_rows

    inventory.ensure_item_groups()
    inventory.ensure_attributes()
    inventory.ensure_hsn_codes()
    inventory.ensure_warehouses()
    shelf_rows.ensure_rows()
    naming.ensure_naming_codes()
    customers.ensure_price_lists()
    customers.ensure_customers()
    ensure_gst_config()
    ensure_gst_templates()
    inventory.ensure_templates_and_variants()
    inventory.ensure_shelf_labels()
    ensure_item_tax_rows()
    ensure_workflows()
    ensure_notifications()
    ensure_print_formats()
    pos.ensure_pos_profile()
    pos.ensure_pos_opening_entry()
    ensure_cod_demo()
    ensure_credit_sale_demo()
    inventory.seed_opening_stock()
    pos.replenish_shop_floor()
    frappe.db.commit()
    return True


def ensure_company():
    if frappe.db.exists("Company", COMPANY):
        company = frappe.get_doc("Company", COMPANY)
        changed = False
        if not company.gstin:
            company.gstin = GSTIN
            changed = True
        if not company.gst_category:
            company.gst_category = "Registered Regular"
            changed = True
        if changed:
            company.flags.ignore_permissions = True
            company.save()
        return company.name
    company = frappe.get_doc(
        {
            "doctype": "Company",
            "company_name": COMPANY,
            "country": "India",
            "default_currency": "INR",
            "gstin": GSTIN,
            "gst_category": "Registered Regular",
            "company_email": "erp@m-collection.local",
            "abbr": "MC",
        }
    )
    company.flags.ignore_permissions = True
    company.insert()
    return company.name


def ensure_gst_config():
    if not frappe.db.exists("MC GST Settings", "MC GST Settings"):
        frappe.get_doc(
            {
                "doctype": "MC GST Settings",
                "settings_name": "MC GST Settings",
                "exempt_hsn_codes": "",
                "allow_gst_off_without_gstin": 1,
                "notify_email": "erp@m-collection.local",
            }
        ).insert(ignore_permissions=True)


def ensure_gst_templates():
    company = frappe.db.get_value("Company", COMPANY, "name")
    if not frappe.db.exists("Sales Taxes and Charges Template", "Output GST In-state - MC"):
        doc = frappe.get_doc(
            {
                "doctype": "Sales Taxes and Charges Template",
                "title": "Output GST In-state - MC",
                "company": company,
                "gst_template_type": "In-State",
                "taxes": [
                    {"charge_type": "On Net Total", "account_head": "Output Tax CGST - MC", "rate": 2.5},
                    {"charge_type": "On Net Total", "account_head": "Output Tax SGST - MC", "rate": 2.5},
                ],
            }
        )
        doc.flags.ignore_permissions = True
        try:
            doc.insert()
        except Exception:
            pass
    if not frappe.db.exists("Item Tax Template", "GST 5% - MC"):
        doc = frappe.get_doc(
            {
                "doctype": "Item Tax Template",
                "title": "GST 5%",
                "company": company,
                "tax_rate": 5,
                "taxes": [
                    {"tax_type": "Output Tax CGST - MC", "tax_rate": 2.5},
                    {"tax_type": "Output Tax SGST - MC", "tax_rate": 2.5},
                ],
            }
        )
        doc.flags.ignore_permissions = True
        try:
            doc.insert()
        except Exception:
            pass


def ensure_item_tax_rows():
    """Every seeded variant carries its HSN + the GST 5% item tax template."""
    if not frappe.db.exists("Item Tax Template", "GST 5% - MC"):
        return
    for item in frappe.get_all("Item", filters={"is_stock_item": 1}, pluck="name"):
        has_tax = frappe.db.get_value(
            "Item Tax", {"parent": item, "parenttype": "Item", "item_tax_template": "GST 5% - MC"}, "name"
        )
        if not has_tax:
            doc = frappe.get_doc("Item", item)
            doc.append("taxes", {"item_tax_template": "GST 5% - MC"})
            doc.flags.ignore_permissions = True
            try:
                doc.save()
            except Exception:
                pass


def ensure_workflows():
    states_r = [
        {"state": "Requested", "doc_status": 0, "allow_edit": "Stock User"},
        {"state": "Approved", "doc_status": 0, "allow_edit": "Stock Manager"},
        {"state": "Received", "doc_status": 0, "allow_edit": "Stock Manager"},
        {"state": "Inspected", "doc_status": 0, "allow_edit": "Stock Manager"},
        {"state": "Resolved", "doc_status": 0, "allow_edit": "Stock Manager"},
    ]
    transitions_r = [
        {"state": "Requested", "action": "Approve", "next_state": "Approved", "allowed": "Stock Manager"},
        {"state": "Approved", "action": "Receive Goods", "next_state": "Received", "allowed": "Stock Manager"},
        {"state": "Approved", "action": "Receive Goods", "next_state": "Received", "allowed": "Stock User"},
        {"state": "Received", "action": "Record Inspection", "next_state": "Inspected", "allowed": "Stock Manager"},
        {"state": "Inspected", "action": "Resolve", "next_state": "Resolved", "allowed": "Stock Manager"},
    ]
    _ensure_workflow("MC Return Approval", "MC Return Request", states_r, transitions_r)
    states_w = [
        {"state": "Proposed", "doc_status": 0, "allow_edit": "Stock User"},
        {"state": "Approved", "doc_status": 0, "allow_edit": "Stock Manager"},
        {"state": "Cleared", "doc_status": 0, "allow_edit": "Stock Manager"},
    ]
    transitions_w = [
        {"state": "Proposed", "action": "Approve", "next_state": "Approved", "allowed": "Stock Manager"},
        {"state": "Approved", "action": "Clear", "next_state": "Cleared", "allowed": "Stock Manager"},
    ]
    _ensure_workflow("MC Stock Write-off Approval", "MC Write-off Request", states_w, transitions_w)


def _ensure_workflow(name, document_type, states, transitions):
    if frappe.db.exists("Workflow", name):
        return
    doc = frappe.get_doc(
        {
            "doctype": "Workflow",
            "workflow_name": name,
            "document_type": document_type,
            "workflow_state_field": "workflow_state",
            "is_active": 1,
            "override_status": 1,
            "states": [
                {"state": s["state"], "doc_status": s["doc_status"], "allow_edit": s["allow_edit"]}
                for s in states
            ],
            "transition_rules": [
                {"state": t["state"], "action": t["action"], "next_state": t["next_state"],
                 "allowed": t["allowed"]} for t in transitions
            ],
        }
    )
    doc.flags.ignore_permissions = True
    try:
        doc.insert()
    except Exception:
        pass


def ensure_notifications():
    rules = [
        ("MC Return Approved - Receive Goods", "MC Return Request", "workflow_state", "Received"),
        ("MC Write-off Approval Needed", "MC Write-off Request", "workflow_state", "Proposed"),
        ("MC Write-off Cleared", "MC Write-off Request", "workflow_state", "Cleared"),
    ]
    for name, dt, field, value in rules:
        if frappe.db.exists("Notification", name):
            continue
        doc = frappe.get_doc(
            {
                "doctype": "Notification",
                "name": name,
                "subject": name,
                "document_type": dt,
                "event": "Value Change",
                "value_changed": field,
                "condition": f"doc.{field} == {value!r}",
                "channel": "Email",
                "enabled": 1,
                "recipients": [{"receiver_by_document_field": "owner"}],
            }
        )
        doc.flags.ignore_permissions = True
        try:
            doc.insert()
        except Exception:
            pass


def ensure_print_formats():
    if not frappe.db.exists("Print Format", "MC Shelf Label"):
        frappe.get_doc(
            {
                "doctype": "Print Format", "name": "MC Shelf Label", "doc_type": "Warehouse",
                "module": "Stock", "print_format_type": "Jinja", "custom_format": 1,
                "standard": "No", "html": SHELF_LABEL_HTML,
            }
        ).insert(ignore_permissions=True)
    if not frappe.db.exists("Print Format", "GST Tax Invoice"):
        # empty custom html -> renders on the native default layout (IC fields)
        frappe.get_doc(
            {
                "doctype": "Print Format", "name": "GST Tax Invoice", "doc_type": "Sales Invoice",
                "module": "M Collection ERP", "print_format_type": "Jinja",
                "custom_format": 0, "standard": "No", "html": "",
            }
        ).insert(ignore_permissions=True)


def ensure_cod_demo():
    """Two COD shipments: Forward collected in full, RTO pending."""
    company = frappe.db.get_value("Company", COMPANY, "name")
    seeds = [
        ("SHIPMENT-00001", "Forward", 2205.0, True),
        ("SHIPMENT-00002", "RTO", 2205.0, False),
    ]
    item = "MC-SNK-001-BLK-UK9"
    for name, stype, amount, collected in seeds:
        if frappe.db.exists("Shipment", name):
            created = True
        else:
            ship = frappe.get_doc(
                {
                    "doctype": "Shipment",
                    "company": company,
                    "shipment_type": "Delivery To Customer",
                    "mc_shipment_type": stype,
                    "mc_cod_amount": amount,
                    "recipient_customer": "MC Retail Showcase",
                    "pickup_from_type": "Company",
                    "delivery_to_type": "Customer",
                    "shipment_parcel": [{"parcel_type": "Shoe Box", "count": 1, "weight": 1.0}],
                }
            )
            ship.flags.ignore_permissions = True
            try:
                ship.insert()
                if ship.meta.is_submittable:
                    ship.submit()
                created = True
            except Exception:
                frappe.db.rollback()
                created = False
        if not created:
            continue
        if collected and not frappe.db.exists("Payment Entry", {"mc_shipment": name}):
            pe = frappe.get_doc(
                {
                    "doctype": "Payment Entry",
                    "payment_type": "Receive",
                    "company": company,
                    "party_type": "Customer",
                    "party": "MC Retail Showcase",
                    "paid_from": "Debtors - MC",
                    "paid_to": "Cash - MC",
                    "paid_amount": amount,
                    "received_amount": amount,
                    "reference_no": f"COD-{name}",
                    "reference_date": nowdate(),
                    "mc_shipment": name,
                }
            )
            pe.flags.ignore_permissions = True
            try:
                pe.insert()
                pe.submit()
            except Exception:
                pass


def ensure_credit_sale_demo():
    """Two credit-tagged invoices drive the pending payments report/reminder."""
    seeds = [
        ("MC Credit Sale Overdue", -20),
        ("MC Credit Sale Current", 3),
    ]
    item = "MC-SNK-001-BLK-UK9"
    company = frappe.db.get_value("Company", COMPANY, "name")
    for tag, offset in seeds:
        if frappe.db.exists("Sales Invoice", {"mc_credit_tag": tag, "docstatus": 1}):
            continue
        if not frappe.db.exists("Item", item):
            continue
        si = frappe.get_doc(
            {
                "doctype": "Sales Invoice",
                "company": company,
                "customer": "MC Reseller Tier 1 Showcase" if "Reseller" in tag else "MC Retail Showcase",
                "mc_sales_channel": "Wholesale",
                "mc_credit_tag": tag,
                "set_posting_time": 1,
                "posting_date": add_days(today(), offset - 10),
                "due_date": add_days(today(), offset),
                "items": [{"item_code": item, "qty": 2, "rate": 2100, "warehouse": "Shop Floor - MC"}],
            }
        )
        si.flags.ignore_permissions = True
        try:
            si.insert()
            si.submit()
        except Exception:
            frappe.db.rollback()
            continue
    frappe.db.commit()
