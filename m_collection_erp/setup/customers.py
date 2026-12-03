# Customer & reseller tiers (Phase 6): wholesale customers, tiered price
# lists and healthy credit limits for the showcases.

import frappe
from frappe.utils import flt

COMPANY = "M Collection"
CREDIT_LIMIT = 10000000


def ensure_customers():
    company = frappe.db.get_value("Company", COMPANY, "name") or frappe.db.get_value("Company", {}, "name")
    seeds = [
        {"name": "MC Retail Showcase", "customer_type": "Individual", "group": "Retail",
         "tier": None},
        {"name": "MC Reseller Tier 1 Showcase", "customer_type": "Company", "group": "Wholesale",
         "tier": "Tier 1"},
    ]
    for s in seeds:
        if not frappe.db.exists("Customer", s["name"]):
            frappe.get_doc(
                {
                    "doctype": "Customer",
                    "customer_name": s["name"],
                    "customer_type": s["customer_type"],
                    "customer_group": s["group"],
                    "territory": "India" if frappe.db.exists("Territory", "India") else None,
                    "credit_limits": [{"company": company, "credit_limit": CREDIT_LIMIT}],
                    "mc_is_reseller": 1 if s["tier"] else 0,
                    "mc_reseller_tier": s["tier"],
                }
            ).insert(ignore_permissions=True)
        else:
            cust = frappe.get_doc("Customer", s["name"])
            changed = False
            rows = cust.get("credit_limits") or []
            if not any(r.company == company for r in rows):
                cust.append("credit_limits", {"company": company, "credit_limit": CREDIT_LIMIT})
                changed = True
            for r in rows:
                if flt(r.credit_limit) < CREDIT_LIMIT:
                    r.credit_limit = CREDIT_LIMIT
                    changed = True
            if changed:
                cust.flags.ignore_permissions = True
                cust.save()


def ensure_price_lists():
    seeds = [
        {"name": "Standard Selling", "currency": "INR", "selling": 1, "buying": 0},
        {"name": "Reseller Tier 1", "currency": "INR", "selling": 1, "buying": 0},
    ]
    for s in seeds:
        if not frappe.db.exists("Price List", s["name"]):
            frappe.get_doc(
                {
                    "doctype": "Price List",
                    "price_list_name": s["name"],
                    "currency": s["currency"],
                    "selling": s["selling"],
                    "buying": s["buying"],
                }
            ).insert(ignore_permissions=True)


def set_item_price(item, price_list, rate):
    if not frappe.db.exists("Item Price", {"item_code": item, "price_list": price_list}):
        frappe.get_doc(
            {
                "doctype": "Item Price",
                "item_code": item,
                "price_list": price_list,
                "price_list_rate": rate,
            }
        ).insert(ignore_permissions=True)
