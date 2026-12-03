# Next.js / storefront order API (Phase 9). Idempotent order creation keyed
# by the storefront's external_order_id; optional native stock reservation
# with the nightly release sweep. "Never deduct the same stock twice" is
# delegated to the native Stock Ledger: orders reserve, invoices deduct.

import json

import frappe
from frappe import _
from frappe.utils import add_days, nowdate

DEFAULT_WAREHOUSE = "Shop Floor - MC"


def _log(status, ext, payload, reference=None, message=None):
    frappe.get_doc(
        {
            "doctype": "MC Integration Log",
            "integration_type": "Order API",
            "status": status,
            "external_order_id": ext,
            "payload": json.dumps(payload, indent=1, default=str),
            "reference_doctype": "Sales Order" if reference else None,
            "reference_name": reference,
            "message": message,
        }
    ).insert(ignore_permissions=True)


def create_order(payload):
    """Create (or idempotently replay) a storefront Sales Order.

    payload keys: external_order_id (required), customer, sales_channel,
    items [{item_code, qty}], warehouse (optional), reserve (optional bool),
    company (optional)."""
    ext = payload.get("external_order_id")
    if not ext:
        frappe.throw(_("external_order_id is required for idempotent orders"))
    customer = payload.get("customer")
    if not customer or not frappe.db.exists("Customer", customer):
        frappe.throw(_("Unknown customer {0}").format(customer))

    existing = frappe.get_all(
        "Sales Order", filters={"mc_external_order_id": ext}, pluck="name", order_by="creation desc"
    )
    if existing:
        _log("Replayed", ext, payload, reference=existing[0], message="Idempotent replay")
        reserved = bool(frappe.db.exists(
            "Stock Reservation Entry",
            {"voucher_type": "Sales Order", "voucher_no": existing[0], "docstatus": 1},
        ))
        return {"idempotent_replay": True, "order": existing[0], "reserved": reserved}

    company = payload.get("company") or frappe.db.get_value("Company", {}, "name")
    warehouse = payload.get("warehouse") or DEFAULT_WAREHOUSE
    items = payload.get("items") or []
    if not items:
        frappe.throw(_("Order needs at least one item"))
    so = frappe.get_doc(
        {
            "doctype": "Sales Order",
            "company": company,
            "customer": customer,
            "transaction_date": nowdate(),
            "delivery_date": add_days(nowdate(), 7),
            "selling_price_list": payload.get("price_list") or "Standard Selling",
            "mc_sales_channel": payload.get("sales_channel") or "Website",
            "mc_external_order_id": ext,
            "items": [
                {"item_code": it["item_code"], "qty": it.get("qty", 1),
                 "warehouse": it.get("warehouse") or warehouse}
                for it in items
            ],
        }
    )
    so.flags.ignore_permissions = True
    so.insert()
    so.submit()

    reserved = False
    if payload.get("reserve"):
        for it in so.get("items") or []:
            sre = frappe.get_doc(
                {
                    "doctype": "Stock Reservation Entry",
                    "item_code": it.item_code,
                    "warehouse": it.warehouse,
                    "voucher_type": "Sales Order",
                    "voucher_no": so.name,
                    "reserved_qty": it.qty,
                    "from_date": nowdate(),
                    "to_date": add_days(nowdate(), 7),
                }
            )
            sre.flags.ignore_permissions = True
            sre.insert()
            sre.submit()
        reserved = True

    _log("Created", ext, payload, reference=so.name, message=f"Order {so.name} created")
    frappe.db.commit()
    return {"idempotent_replay": False, "order": so.name, "reserved": reserved}


def order_status(payload):
    """Resolve an external_order_id to an order summary for the storefront."""
    ext = payload.get("external_order_id")
    if not ext:
        frappe.throw(_("external_order_id is required"))
    so = frappe.db.get_value(
        "Sales Order", {"mc_external_order_id": ext},
        ["name", "customer", "status"], as_dict=True,
    )
    if not so:
        frappe.throw(_("No order found for external_order_id {0}").format(ext))
    paid = frappe.db.sql(
        """
        select 1 from `tabSales Invoice Item` sii
        join `tabSales Invoice` si on si.name = sii.parent
        where sii.sales_order = %(order)s and si.docstatus = 1 and si.status = 'Paid'
        limit 1
        """,
        {"order": so.name},
    )
    return {
        "order": so.name,
        "customer": so.customer,
        "status": so.status,
        "payment_status": "Paid" if paid else "Unpaid",
    }
