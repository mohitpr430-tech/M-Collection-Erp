# MC Item Velocity — sold quantity per item over the last N days, classified
# Fast / Slow / Dead on deterministic thresholds (Fast >= 5 pairs).

import frappe
from frappe import _
from frappe.utils import add_days, nowdate


def execute(filters=None):
    filters = filters or {}
    days = int(filters.get("days") or 90)
    from_date = add_days(nowdate(), -days)

    sold = frappe.db.sql(
        """
        select sii.item_code, sum(sii.qty) as qty_sold, sum(sii.amount) as revenue
        from `tabSales Invoice Item` sii
        join `tabSales Invoice` si on si.name = sii.parent
        where si.docstatus = 1 and si.is_return = 0 and si.posting_date >= %(from)s
        group by sii.item_code
        """,
        {"from": from_date},
        as_dict=True,
    )
    data = []
    for r in sold:
        qty = r.qty_sold or 0
        classification = "Fast" if qty >= 5 else "Slow"
        data.append(
            {"item_code": r.item_code, "qty_sold": qty, "revenue": r.revenue or 0,
             "classification": classification}
        )
    # Dead: stock on hand but nothing sold in the window
    sold_set = {r.item_code for r in sold}
    dead = frappe.db.sql(
        """
        select item_code, sum(actual_qty) as stock
        from `tabBin`
        where actual_qty > 0 and item_code not in %(sold)s
        group by item_code
        order by item_code
        limit 50
        """,
        {"sold": sold_set or {"__none__"}},
        as_dict=True,
    )
    for r in dead:
        data.append(
            {"item_code": r.item_code, "qty_sold": 0, "revenue": 0, "classification": "Dead"}
        )
    data.sort(key=lambda x: (-x["qty_sold"], x["item_code"]))
    columns = [
        {"label": _("Item"), "fieldname": "item_code", "fieldtype": "Link",
         "options": "Item", "width": 220},
        {"label": _("Qty Sold"), "fieldname": "qty_sold", "fieldtype": "Float", "width": 110},
        {"label": _("Revenue"), "fieldname": "revenue", "fieldtype": "Currency", "width": 140},
        {"label": _("Classification"), "fieldname": "classification", "fieldtype": "Data", "width": 120},
    ]
    return columns, data


class mc_item_velocity:
    @staticmethod
    def execute(filters=None):
        return execute(filters)
