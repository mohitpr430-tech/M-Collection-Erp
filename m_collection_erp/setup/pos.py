# POS / shop-floor connection (Module 6 + Phase 6): till wiring, shop-floor
# replenishment and opening-entry guarantees. The native v16 flow is used —
# POS Invoice submit reserves stock; the consolidated Sales Invoice (created
# by the POS Closing Entry) posts stock and GL exactly once.

import frappe
from frappe import _
from frappe.utils import add_days, nowdate, today

SHOP_FLOOR = "Shop Floor - MC"
COMPANY = "M Collection"
POS_PROFILE = "MC Shop Till 1"
OPENING_CASH = 50000


def _company():
    return frappe.db.get_value("Company", COMPANY, "name") or frappe.db.get_value("Company", {}, "name")


def ensure_shop_floor():
    if not frappe.db.exists("Warehouse", SHOP_FLOOR):
        parent = frappe.db.get_value("Warehouse", {"warehouse_name": "M Collection Store", "company": _company()}, "name")
        frappe.get_doc(
            {
                "doctype": "Warehouse",
                "warehouse_name": "Shop Floor",
                "company": _company(),
                "parent_warehouse": parent,
                "create_checks": 0,
            }
        ).insert(ignore_permissions=True)


def ensure_modes_with_accounts():
    accounts = {
        "Cash": "M Collection Cash - MC",
        "UPI": "M Collection Primary Account - MC",
        "Card": "M Collection Primary Account - MC",
    }
    for mode, account in accounts.items():
        if not frappe.db.exists("Mode of Payment", mode):
            frappe.get_doc({"doctype": "Mode of Payment", "mode_of_payment": mode, "enabled": 1}).insert(
                ignore_permissions=True
            )
        if not frappe.db.exists("Mode of Payment Account", {"parent": mode, "company": _company()}):
            m = frappe.get_doc("Mode of Payment", mode)
            m.append("accounts", {"company": _company(), "default_account": account})
            m.flags.ignore_permissions = True
            m.save()


def ensure_pos_profile():
    ensure_shop_floor()
    ensure_modes_with_accounts()
    if frappe.db.exists("POS Profile", POS_PROFILE):
        return frappe.get_doc("POS Profile", POS_PROFILE)
    doc = frappe.get_doc(
        {
            "doctype": "POS Profile",
            "name": POS_PROFILE,
            "company": _company(),
            "warehouse": SHOP_FLOOR,
            "currency": "INR",
            "update_stock": 1,
            "write_off_account": "Write Off - MC",
            "write_off_cost_center": "Main - MC",
            "payments": [
                {"mode_of_payment": "Cash", "default": 1},
                {"mode_of_payment": "UPI"},
                {"mode_of_payment": "Card"},
            ],
            "applicable_for_users": [{"user": "Administrator", "default": 1}],
        }
    )
    doc.flags.ignore_permissions = True
    doc.insert()
    return doc


def ensure_pos_opening_entry():
    """Guarantee an Open till session on MC Shop Till 1 with ₹50,000 cash."""
    existing = frappe.get_all(
        "POS Opening Entry",
        filters={"pos_profile": POS_PROFILE, "status": "Open", "docstatus": 1},
        pluck="name",
    )
    if existing:
        return existing[0]
    ensure_pos_profile()
    doc = frappe.get_doc(
        {
            "doctype": "POS Opening Entry",
            "company": _company(),
            "pos_profile": POS_PROFILE,
            "user": "Administrator",
            "period_start_date": nowdate(),
            "balance_details": [{"mode_of_payment": "Cash", "opening_amount": OPENING_CASH}],
        }
    )
    doc.flags.ignore_permissions = True
    doc.insert()
    doc.submit()
    frappe.db.commit()
    return doc.name


def _bin_qty(item, warehouse):
    row = frappe.db.get_value("Bin", {"item_code": item, "warehouse": warehouse}, "actual_qty")
    return row or 0


def _reorder_level(item):
    row = frappe.db.get_value(
        "Item Reorder",
        {"parent": item, "warehouse": SHOP_FLOOR, "parenttype": "Item"},
        "warehouse_reorder_level",
    )
    return row or 0


def replenish_shop_floor(item_code=None):
    """Top the shop floor up from shelf stock so the till can sell."""
    ensure_shop_floor()
    items = [item_code] if item_code else [
        r.name for r in frappe.get_all(
            "Item",
            filters={"is_stock_item": 1, "name": ["like", "MC-%"]},
            fields=["name"],
        )
    ]
    moved = []
    for item in items:
        level = _reorder_level(item)
        have = _bin_qty(item, SHOP_FLOOR)
        need = max(level - have, 0)
        if not need:
            continue
        # find shelf stock, pick the first shelf bin with enough
        src = frappe.db.get_value(
            "Bin",
            {"item_code": item, "warehouse": ["like", "MC-SH-%"], "actual_qty": [">=", need]},
            ["warehouse", "actual_qty"],
            as_dict=True,
        )
        if not src:
            src = frappe.db.get_value(
                "Bin", {"item_code": item, "warehouse": ["like", "MC-SH-%"], "actual_qty": [">", 0]},
                ["warehouse", "actual_qty"], as_dict=True,
            )
            if not src:
                continue
            need = min(need, src.actual_qty)
        se = frappe.get_doc(
            {
                "doctype": "Stock Entry",
                "stock_entry_type": "Material Transfer",
                "items": [{"item_code": item, "qty": need, "s_warehouse": src.warehouse, "t_warehouse": SHOP_FLOOR}],
            }
        )
        se.flags.ignore_permissions = True
        se.insert()
        se.submit()
        moved.append(se.name)
    if moved:
        frappe.db.commit()
    return moved
