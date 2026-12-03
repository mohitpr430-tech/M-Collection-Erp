# MC Channel Sales — sales grouped by mc_sales_channel across submitted
# Sales Invoices and (not yet consolidated) POS Invoices.

import frappe
from frappe import _


def execute(filters=None):
    filters = filters or {}
    conditions = ["docstatus = 1"]
    params = {}
    if filters.get("sales_channel"):
        conditions.append("mc_sales_channel = %(channel)s")
        params["channel"] = filters["sales_channel"]
    if filters.get("from_date"):
        conditions.append("posting_date >= %(from)s")
        params["from"] = filters["from_date"]
    if filters.get("to_date"):
        conditions.append("posting_date <= %(to)s")
        params["to"] = filters["to_date"]
    where = " and ".join(conditions)

    si = frappe.db.sql(
        f"""
        select mc_sales_channel as channel, count(name) as invoices,
               coalesce(sum(total_qty), 0) as qty,
               coalesce(sum(net_total), 0) as net_total,
               coalesce(sum(base_grand_total), 0) as grand_total
        from `tabSales Invoice`
        where {where}
        group by mc_sales_channel
        """,
        params,
        as_dict=True,
    )
    pos = frappe.db.sql(
        f"""
        select mc_sales_channel as channel, count(name) as invoices,
               coalesce(sum(total_qty), 0) as qty,
               coalesce(sum(net_total), 0) as net_total,
               coalesce(sum(base_grand_total), 0) as grand_total
        from `tabPOS Invoice`
        where {where} and ifnull(consolidated_invoice, '') = ''
        group by mc_sales_channel
        """,
        params,
        as_dict=True,
    )
    agg = {}
    for r in list(si) + list(pos):
        key = r.channel or "Unspecified"
        row = agg.setdefault(
            key, frappe._dict(channel=key, invoices=0, qty=0.0, net_total=0.0, grand_total=0.0)
        )
        row.invoices += r.invoices
        row.qty = flt_sum(row.qty, r.qty)
        row.net_total = flt_sum(row.net_total, r.net_total)
        row.grand_total = flt_sum(row.grand_total, r.grand_total)

    data = sorted(agg.values(), key=lambda r: r.channel)
    columns = [
        {"label": _("Sales Channel"), "fieldname": "channel", "fieldtype": "Data", "width": 200},
        {"label": _("Invoices"), "fieldname": "invoices", "fieldtype": "Int", "width": 100},
        {"label": _("Qty"), "fieldname": "qty", "fieldtype": "Float", "width": 100},
        {"label": _("Net Total"), "fieldname": "net_total", "fieldtype": "Currency", "width": 150},
        {"label": _("Grand Total"), "fieldname": "grand_total", "fieldtype": "Currency", "width": 150},
    ]
    return columns, data


def flt_sum(a, b):
    return (a or 0) + (b or 0)


class mc_channel_sales:
    """Script Report wrapper (audit imports the class; frappe calls module execute)."""

    @staticmethod
    def execute(filters=None):
        return execute(filters)
