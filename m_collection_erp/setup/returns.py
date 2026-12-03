# Returns workflow (Phase 7): MC Return Approval drives deterministic stock
# and payment side effects on every state change; stock may leave the Returns
# Holding warehouse only on a linked, inspected MC Return Request.

import frappe
from frappe import _
from frappe.utils import add_days, today

RH = "Returns Holding - MC"
DAMAGED = "Damaged Goods - MC"


def inspection_gate(doc, method=None):
    """Stock may only leave Returns Holding on a linked, inspected request."""
    if doc.get("stock_entry_type") not in (
        "Material Transfer", "Material Issue", "Material Receipt",
    ):
        pass
    for d in doc.get("items") or []:
        leaving = d.get("s_warehouse")
        if leaving and leaving.endswith("Returns Holding - MC"):
            req_name = doc.get("mc_return_request")
            if not req_name or not frappe.db.exists("MC Return Request", req_name):
                frappe.throw(
                    _("Inspection gate: stock may only leave Returns Holding on a linked, "
                      "inspected MC Return Request. Link the request first.")
                )
            state = frappe.db.get_value("MC Return Request", req_name, "workflow_state")
            if state not in ("Inspected", "Resolved"):
                frappe.throw(
                    _("Inspection gate: stock may only leave Returns Holding on a linked, "
                      "inspected MC Return Request. {0} is still {1}.").format(req_name, state)
                )


def _pick_source_shelf(item, qty):
    """Find a shelf warehouse holding the item (ledger-derived)."""
    rows = frappe.db.sql(
        """
        select warehouse, sum(actual_qty) as qty
        from `tabStock Ledger Entry`
        where item_code = %(item)s and is_cancelled = 0
          and warehouse like 'MC-SH-%'
        group by warehouse
        having sum(actual_qty) >= %(qty)s
        order by warehouse
        limit 1
        """,
        {"item": item, "qty": qty},
        as_dict=True,
    )
    if rows:
        return rows[0].warehouse
    rows = frappe.db.sql(
        """
        select warehouse, sum(actual_qty) as qty
        from `tabStock Ledger Entry`
        where item_code = %(item)s and is_cancelled = 0 and warehouse like 'MC-SH-%'
        group by warehouse having sum(actual_qty) > 0 order by warehouse limit 1
        """,
        {"item": item},
        as_dict=True,
    )
    return rows[0].warehouse if rows else None


def _make_stock_entry(kind, item, qty, s_wh, t_wh, request, remarks):
    se = frappe.get_doc(
        {
            "doctype": "Stock Entry",
            "stock_entry_type": kind,
            "mc_return_request": request.name,
            "remarks": remarks,
            "items": [{"item_code": item, "qty": qty, "s_warehouse": s_wh, "t_warehouse": t_wh}],
        }
    )
    se.flags.ignore_permissions = True
    se.insert()
    se.submit()
    return se


def _make_refund(request, amount):
    company = request.get("company") or frappe.db.get_value("Company", {}, "name")
    inv = frappe.get_doc(request.invoice_type, request.invoice_name) if frappe.db.exists(
        request.invoice_type, request.invoice_name
    ) else None
    paid_to = frappe.db.get_value("Company", company, "default_cash_account") or "Cash - MC"
    pe = frappe.get_doc(
        {
            "doctype": "Payment Entry",
            "payment_type": "Pay",
            "company": company,
            "party_type": "Customer",
            "party": request.customer,
            "paid_from": "Debtors - MC",
            "paid_to": paid_to,
            "paid_amount": amount,
            "received_amount": amount,
            "reference_no": request.name,
            "reference_date": today(),
            "references": (
                [{"reference_doctype": "Sales Invoice", "reference_name": inv.name,
                  "allocated_amount": amount}]
                if inv and inv.doctype == "Sales Invoice" else []
            ),
        }
    )
    pe.flags.ignore_permissions = True
    pe.insert()
    pe.submit()
    return pe


def handle_state_change(doc, method=None):
    """Deterministic side effects for each workflow state of a return."""
    if doc.get("flags", {}).get("mc_return_in_transition"):
        return
    state = doc.workflow_state
    if state == "Received" and not doc.returns_holding_entry:
        # move the goods from the shelf (or shop floor) into Returns Holding
        rows = []
        for it in doc.get("items") or []:
            src = it.return_warehouse or _pick_source_shelf(it.item_code, it.qty)
            if not src:
                frappe.throw(_("No shelf stock found for {0} to receive into Returns Holding").format(it.item_code))
            rows.append({"item_code": it.item_code, "qty": it.qty, "s_warehouse": src, "t_warehouse": RH})
        se = frappe.get_doc(
            {"doctype": "Stock Entry", "stock_entry_type": "Material Transfer",
             "mc_return_request": doc.name, "remarks": f"Return {doc.name}: receive goods into Returns Holding",
             "items": rows}
        )
        se.flags.ignore_permissions = True
        se.insert()
        se.submit()
        doc.db_set("returns_holding_entry", se.name)
    elif state == "Resolved" and doc.returns_holding_entry and not doc.refund_payment_entry:
        inspection = frappe.get_doc("MC Return Inspection", doc.inspection) if doc.inspection else None
        classification = inspection.classification if inspection else "Resellable"
        rows = []
        for it in doc.get("items") or []:
            if classification == "Resellable":
                tgt = it.return_warehouse or _pick_source_shelf(it.item_code, it.qty) or _pick_source_shelf(it.item_code, 1)
            else:
                tgt = DAMAGED
            if tgt:
                rows.append({"item_code": it.item_code, "qty": it.qty,
                             "s_warehouse": RH, "t_warehouse": tgt})
        if rows:
            se = frappe.get_doc(
                {"doctype": "Stock Entry", "stock_entry_type": "Material Transfer",
                 "mc_return_request": doc.name,
                 "remarks": f"Return {doc.name}: resolve ({classification})", "items": rows}
            )
            se.flags.ignore_permissions = True
            se.insert()
            se.submit()
        if doc.resolution == "Refunded" or classification == "Damaged-Unsellable":
            amount = 0.0
            for it in doc.get("items") or []:
                rate = frappe.db.get_value(request_item_rate(doc, it))
                amount += (rate or 0) * it.qty
            if amount:
                pe = _make_refund(doc, amount)
                doc.db_set("refund_payment_entry", pe.name)


def request_item_rate(request, item_row):
    """(doctype, name) of the invoice item rate for a return line."""
    return frappe.db.get_value(
        f"tab{request.invoice_type} Item",
        {"parent": request.invoice_name, "item_code": item_row.item_code},
        "rate",
    )
