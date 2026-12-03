# MC COD Reconciliation — expected COD (from the shipment's mc_cod_amount)
# vs collected (Payment Entries tagged to the shipment via mc_shipment).

import frappe
from frappe import _
from frappe.utils import flt


def execute(filters=None):
    filters = filters or {}
    conditions = ["ifnull(docstatus, 0) < 2"]
    params = {}
    if filters.get("shipment_type"):
        conditions.append("mc_shipment_type = %(stype)s")
        params["stype"] = filters["shipment_type"]
    where = " and ".join(conditions)

    shipments = frappe.db.sql(
        f"""
        select name, mc_shipment_type, mc_cod_amount, grand_total, recipient_customer,
               creation
        from `tabShipment`
        where {where}
        order by creation asc, name asc
        """,
        params,
        as_dict=True,
    )
    collected = frappe.db.sql(
        """
        select mc_shipment as shipment, sum(paid_amount) as total
        from `tabPayment Entry`
        where docstatus = 1 and payment_type = 'Receive' and ifnull(mc_shipment, '') <> ''
        group by mc_shipment
        """,
        as_dict=True,
    )
    coll_map = {r.shipment: flt(r.total) for r in collected}

    data = []
    for s in shipments:
        expected = flt(s.mc_cod_amount) or flt(s.grand_total)
        got = coll_map.get(s.name, 0.0)
        if expected and got >= expected - 0.01:
            status = "Matched"
        elif got == 0:
            status = "Pending"
        else:
            status = "Mismatched"
        data.append(
            {
                "shipment": s.name,
                "shipment_type": s.mc_shipment_type or "Forward",
                "customer": s.recipient_customer,
                "status": status,
                "expected": expected,
                "collected": got,
            }
        )
    columns = [
        {"label": _("Shipment"), "fieldname": "shipment", "fieldtype": "Link",
         "options": "Shipment", "width": 180},
        {"label": _("Shipment Type"), "fieldname": "shipment_type", "fieldtype": "Data", "width": 120},
        {"label": _("Status"), "fieldname": "status", "fieldtype": "Data", "width": 110},
        {"label": _("Expected COD"), "fieldname": "expected", "fieldtype": "Currency", "width": 150},
        {"label": _("Collected"), "fieldname": "collected", "fieldtype": "Currency", "width": 150},
    ]
    return columns, data


class mc_cod_reconciliation:
    @staticmethod
    def execute(filters=None):
        return execute(filters)
