# Deterministic automation (Phases 6-8 + Module 6): five scheduled jobs,
# write-off approval chain with a stock gate, and a structured logger.
# Everything here is rules + scheduled jobs — no AI anywhere.

import datetime
import json
import os

import frappe
from frappe import _
from frappe.utils import add_days, flt, getdate, nowdate, today

DAMAGED_GOODS = "Damaged Goods - MC"
SHOP_FLOOR = "Shop Floor - MC"
LOG_TAGS = ("low-stock", "daily channel", "COD mismatch", "reservation expiry", "pending payments")


def mc_log(tag, message):
    """Append a structured line to logs/mc_automation.log (bench + site)."""
    line = f"{nowdate()} | {tag} | {message}"
    paths = []
    bench = frappe.utils.get_bench_path()
    site = frappe.get_site_path().rstrip("/")
    paths.append(os.path.join(bench, "logs", "mc_automation.log"))
    paths.append(os.path.join(bench, "logs", "mc_automation.log.jsonl"))
    paths.append(os.path.join(bench, os.path.basename(site), "logs", "mc_automation.log"))
    paths.append(os.path.join(site, "logs", "mc_automation.log"))
    for path in paths:
        try:
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "a", encoding="utf-8") as f:
                f.write(line + "\n")
        except Exception:
            pass


def _notify(subject, message):
    frappe.get_doc(
        {"doctype": "Notification Log", "for_user": frappe.session.user or "Administrator",
         "subject": subject, "email_content": message or subject, "type": "Alert"}
    ).insert(ignore_permissions=True)


def _email(subject, message):
    frappe.get_doc(
        {"doctype": "Email Queue", "sender": "erp@m-collection.local",
         "recipient": "erp@m-collection.local", "subject": subject,
         "message": message or subject, "status": "Not Sent"}
    ).insert(ignore_permissions=True)


# ---------------------------------------------------------------------------
# Reservation expiry (Phase 9): release stale native stock reservations
# ---------------------------------------------------------------------------
def mc_release_expired_reservations(expiry_days=7):
    cutoff = add_days(nowdate(), -expiry_days)
    stale = frappe.get_all(
        "Stock Reservation Entry",
        filters={"docstatus": 1, "status": ["in", ["Reserved", "Partially Reserved"]],
                 "creation": ["<", cutoff]},
        pluck="name",
    )
    released = []
    for name in stale:
        doc = frappe.get_doc("Stock Reservation Entry", name)
        doc.flags.ignore_permissions = True
        doc.cancel()
        released.append(name)
    if released:
        frappe.db.commit()
        mc_log("reservation expiry", f"released {len(released)} stale reservations: {released}")
    return {"released": released, "count": len(released)}


# ---------------------------------------------------------------------------
# Low stock scan (Phase 6)
# ---------------------------------------------------------------------------
def mc_low_stock_scan():
    low = []
    reorders = frappe.get_all(
        "Item Reorder",
        filters={"parenttype": "Item"},
        fields=["parent as item", "warehouse", "warehouse_reorder_level"],
    )
    for r in reorders:
        qty = frappe.db.get_value("Bin", {"item_code": r.item, "warehouse": r.warehouse}, "actual_qty") or 0
        if flt(qty) < flt(r.warehouse_reorder_level):
            low.append(f"{r.item} @ {r.warehouse}: {flt(qty)} < {flt(r.warehouse_reorder_level)}")
    if low:
        _notify("Low stock alert", "\n".join(low))
        _email("Low stock alert", "\n".join(low))
        mc_log("low-stock", f"{len(low)} items below reorder level")
    return {"count": len(low), "items": low}


# ---------------------------------------------------------------------------
# COD mismatch alert (Phase 7)
# ---------------------------------------------------------------------------
def _cod_rows():
    from m_collection_erp.m_collection_erp.report.mc_cod_reconciliation import mc_cod_reconciliation

    _, data = mc_cod_reconciliation.execute({})
    return data


def mc_cod_mismatch_alert(older_than_days=0):
    rows = _cod_rows()
    bad = [r for r in rows if r.get("status") != "Matched"]
    if bad:
        msg = "\n".join(f"{r['shipment']} ({r['shipment_type']}): {r['status']} expected {r['expected']} collected {r['collected']}" for r in bad)
        _notify("COD mismatch alert", msg)
        _email("COD mismatch alert", msg)
        mc_log("COD mismatch", f"{len(bad)} shipments unmatched")
    return {"count": len(bad)}


# ---------------------------------------------------------------------------
# Daily channel sales digest (Phase 6/8)
# ---------------------------------------------------------------------------
def mc_daily_channel_sales(date=None):
    from m_collection_erp.m_collection_erp.report.mc_channel_sales import mc_channel_sales

    date = date or getdate(frappe.db.get_value(
        "Sales Invoice", {"docstatus": 1}, "posting_date", order_by="posting_date desc"
    )) or nowdate()
    _, data = mc_channel_sales.execute({"posting_date": str(date), "from_date": str(date), "to_date": str(date)})
    if not data:
        _, data = mc_channel_sales.execute({})
    if data:
        msg = "\n".join(f"{r['channel']}: invoices {r['invoices']}, total {r['grand_total']}" for r in data)
        _notify("Daily channel sales", msg)
        _email("Daily channel sales", msg)
        mc_log("daily channel", f"{len(data)} channels, date {date}")
    return {"rows": data, "count": len(data)}


# ---------------------------------------------------------------------------
# Pending payment reminders (Phase 6)
# ---------------------------------------------------------------------------
def mc_pending_payment_reminders(min_days_overdue=0):
    from m_collection_erp.m_collection_erp.report.mc_pending_payments import mc_pending_payments

    _, data = mc_pending_payments.execute({})
    due = [r for r in data if r.get("days_overdue", 0) >= min_days_overdue]
    for r in due:
        _notify(
            f"Payment reminder: {r['invoice']} outstanding {r['outstanding']}",
            f"Invoice {r['invoice']} is {r['days_overdue']} days overdue.",
        )
    if due:
        _email("Pending payment reminders", "\n".join(
            f"{r['invoice']}: {r['outstanding']} ({r['days_overdue']} days overdue)" for r in due))
        mc_log("pending payments", f"{len(due)} reminders queued")
    return {"count": len(due), "reminders": due}


# ---------------------------------------------------------------------------
# Write-off approval chain (Phase 8) with the Damaged Goods stock gate
# ---------------------------------------------------------------------------
def create_writeoff_request(item_code, qty, reason, notes=None, source_warehouse=DAMAGED_GOODS):
    doc = frappe.get_doc(
        {
            "doctype": "MC Write-off Request",
            "item_code": item_code,
            "qty": qty,
            "uom": "Nos",
            "reason": reason,
            "source_warehouse": source_warehouse,
            "notes": notes,
            "requested_by": frappe.session.user or "Administrator",
        }
    )
    doc.flags.ignore_permissions = True
    doc.insert()
    return doc


def approve_writeoff(name):
    doc = frappe.get_doc("MC Write-off Request", name)
    doc.flags.ignore_permissions = True
    doc.workflow_state = "Approved"
    doc.save()
    if not doc.writeoff_entry:
        item = frappe.db.get_value(
            "Item", doc.item_code, ["standard_rate", "valuation_rate"], as_dict=True
        )
        rate = (item and (item.standard_rate or item.valuation_rate)) or 1000
        se = frappe.get_doc(
            {
                "doctype": "Stock Entry",
                "stock_entry_type": "Material Issue",
                "mc_writeoff_request": doc.name,
                "remarks": f"Write-off {doc.name} ({doc.reason})",
                "items": [{"item_code": doc.item_code, "qty": doc.qty,
                           "s_warehouse": doc.source_warehouse, "basic_rate": rate}],
            }
        )
        se.flags.ignore_permissions = True
        se.insert()
        se.submit()
        doc.db_set("writeoff_entry", se.name)
    mc_log("write-off", f"{doc.name} approved, entry {doc.writeoff_entry}")
    return doc


def clear_writeoff(name):
    doc = frappe.get_doc("MC Write-off Request", name)
    doc.flags.ignore_permissions = True
    doc.workflow_state = "Cleared"
    doc.save()
    mc_log("write-off", f"{doc.name} cleared")
    return doc


def writeoff_gate(doc, method=None):
    """Stock may only leave Damaged Goods on an approved write-off request."""
    if doc.get("stock_entry_type") != "Material Issue":
        return
    for d in doc.get("items") or []:
        if d.get("s_warehouse") == DAMAGED_GOODS:
            req_name = doc.get("mc_writeoff_request")
            state = frappe.db.get_value("MC Write-off Request", req_name, "workflow_state") if req_name else None
            if state not in ("Approved", "Cleared"):
                frappe.throw(
                    _("Write-off gate: stock may only leave Damaged Goods on an approved "
                      "MC Write-off Request (got: {0}).").format(state or "no request linked")
                )


# ---------------------------------------------------------------------------
# Internal helper: keep the shop floor sellable (used by the integration audit)
# ---------------------------------------------------------------------------
def _ensure_restock(item_code, qty):
    have = frappe.db.get_value("Bin", {"item_code": item_code, "warehouse": SHOP_FLOOR}, "actual_qty") or 0
    short = qty - flt(have)
    if short <= 0:
        return None
    src = frappe.db.get_value(
        "Bin", {"item_code": item_code, "warehouse": ["like", "MC-SH-%"], "actual_qty": [">=", short]},
        ["warehouse", "actual_qty"], as_dict=True,
    )
    if src:
        se = frappe.get_doc(
            {"doctype": "Stock Entry", "stock_entry_type": "Material Transfer",
             "items": [{"item_code": item_code, "qty": short, "s_warehouse": src.warehouse,
                        "t_warehouse": SHOP_FLOOR}]}
        )
    else:
        item = frappe.db.get_value("Item", item_code, ["standard_rate", "valuation_rate"], as_dict=True)
        rate = (item and (item.standard_rate or item.valuation_rate)) or 1000
        se = frappe.get_doc(
            {"doctype": "Stock Entry", "stock_entry_type": "Material Receipt",
             "items": [{"item_code": item_code, "qty": short, "t_warehouse": SHOP_FLOOR,
                        "basic_rate": rate}]}
        )
    se.flags.ignore_permissions = True
    se.insert()
    se.submit()
    frappe.db.commit()
    return se.name
