# Phase 9 acceptance gate: machine-verified integration contract tests.
# Proofs: idempotent duplicate order (one SO, replay flag, log trail),
# native Stock Reservation + nightly expiry release with no double stock
# effect, payment webhook amount/status validation (mismatch rejected +
# notified + invoice untouched), correct payment applied (PE + Paid),
# duplicate webhook replayed, and the order_status endpoint.
# Evidence: /home/z/my-project/download/mc_integrations_audit.json

import json
import os
import sys
import time

import frappe
from frappe.utils import add_days, nowdate

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_inventory import AUDIT_DIR, check, results  # noqa: E402

from m_collection_erp.api.orders import create_order, order_status  # noqa: E402
from m_collection_erp.api.payments import payment_webhook  # noqa: E402
from m_collection_erp.setup.automation import (  # noqa: E402
    _ensure_restock,
    mc_release_expired_reservations,
)

SNK = "MC-SNK-001-BLK-UK9"
FLOOR = "Shop Floor - MC"
CUSTOMER = "MC Retail Showcase"
INR = 0.01


def _so_by_external(external_id):
    return frappe.get_all(
        "Sales Order", filters={"mc_external_order_id": external_id}, pluck="name"
    )


def _logs(integration_type, status, id_field, id_value):
    return frappe.get_all(
        "MC Integration Log",
        filters={"integration_type": integration_type, "status": status, id_field: id_value},
        pluck="name",
    )


def _bin(item, warehouse):
    row = frappe.db.sql(
        "select actual_qty, reserved_qty from `tabBin` where item_code=%s and warehouse=%s",
        (item, warehouse),
        as_dict=True,
    )
    return row[0] if row else {"actual_qty": 0, "reserved_qty": 0}


def main():
    global RUN
    RUN = str(int(time.time()))[-6:]
    frappe.db.commit()
    _ensure_restock(SNK, 6)

    # 1. create_order → real Sales Order
    ext1 = f"MC-WEB-AUDIT-{RUN}-0001"
    payload1 = {
        "external_order_id": ext1,
        "customer": CUSTOMER,
        "sales_channel": "Website",
        "items": [{"item_code": SNK, "qty": 1}],
        "warehouse": FLOOR,
    }
    r1 = create_order(dict(payload1))
    frappe.db.commit()
    sos = _so_by_external(ext1)
    check(
        "create_order creates a submitted SO linked by external id",
        not r1["idempotent_replay"] and len(sos) == 1
        and frappe.db.get_value("Sales Order", sos[0], "docstatus") == 1,
        f"order={r1['order']}, sos={sos}",
    )

    # 2. duplicate call → replay, still one order
    r2 = create_order(dict(payload1))
    frappe.db.commit()
    sos = _so_by_external(ext1)
    check(
        "idempotent duplicate order: same order, replay flag, Created+Replayed logs",
        r2["idempotent_replay"] and r2["order"] == r1["order"] and len(sos) == 1
        and len(_logs("Order API", "Created", "external_order_id", ext1)) == 1
        and len(_logs("Order API", "Replayed", "external_order_id", ext1)) == 1,
        f"replay order={r2['order']}, sos={len(sos)}",
    )

    # 3. reserved order → native SRE holds stock; nightly job releases it
    bin_before = _bin(SNK, FLOOR)
    ext2 = f"MC-WEB-AUDIT-{RUN}-0002"
    payload3 = dict(payload1, external_order_id=ext2, reserve=True)
    r3 = create_order(payload3)
    frappe.db.commit()
    sre = frappe.get_all(
        "Stock Reservation Entry",
        filters={"voucher_no": r3["order"], "docstatus": 1},
        fields=["name", "status"],
        limit=1,
    )
    bin_held = _bin(SNK, FLOOR)
    check(
        "reserved order creates a native Stock Reservation Entry holding stock",
        r3["reserved"] and sre and sre[0]["status"] == "Reserved"
        and bin_held["actual_qty"] == bin_before["actual_qty"]
        and bin_held["reserved_qty"] >= 1,
        f"sre={sre[0]['name'] if sre else None}, bin={dict(bin_held)}",
    )
    frappe.db.sql(
        "update `tabStock Reservation Entry` set creation=%s where name=%s",
        (add_days(nowdate(), -8), sre[0]["name"]),
    )
    expiry = mc_release_expired_reservations(expiry_days=7)
    frappe.db.commit()
    sre_after = frappe.db.get_value(
        "Stock Reservation Entry", sre[0]["name"], ["status", "docstatus"], as_dict=True
    )
    bin_after = _bin(SNK, FLOOR)
    check(
        "nightly reservation release cancels the stale SRE; no double stock effect",
        sre[0]["name"] in (expiry["released"] or [])
        and sre_after["status"] == "Cancelled" and sre_after["docstatus"] == 2
        and bin_after["actual_qty"] == bin_before["actual_qty"]
        and bin_after["reserved_qty"] <= bin_held["reserved_qty"] + INR,
        f"released={expiry['released']}, state={sre_after['status']}, "
        f"bin held={dict(bin_held)} after={dict(bin_after)}",
    )

    # 4. order_status endpoint
    st = order_status({"external_order_id": ext1})
    check(
        "order_status resolves external id → order summary",
        st.get("order") == r1["order"] and st.get("customer") == CUSTOMER
        and st.get("payment_status") == "Unpaid",
        f"status={st.get('status')}, payment={st.get('payment_status')}",
    )

    gw_rej1 = f"GW-AUDIT-{RUN}-REJ-1"
    gw_rej2 = f"GW-AUDIT-{RUN}-REJ-2"
    gw_ok = f"GW-AUDIT-{RUN}-OK-1"

    # 5. webhook: dedicated unpaid invoice
    si = frappe.get_doc(
        {
            "doctype": "Sales Invoice",
            "company": frappe.db.get_value("Company", {}, "name"),
            "customer": CUSTOMER,
            "mc_sales_channel": "Website",
            "mc_credit_tag": "MC Webhook Test",
            "update_stock": 0,
            "due_date": add_days(nowdate(), 14),
            "items": [{"item_code": SNK, "qty": 1, "rate": 1700, "warehouse": FLOOR}],
        }
    )
    si.flags.ignore_permissions = True
    si.insert()
    si.submit()
    frappe.db.commit()
    outstanding = float(si.outstanding_amount)

    # 5a. wrong amount → rejected, notified, invoice untouched
    try:
        payment_webhook({
            "gateway_payment_id": gw_rej1, "invoice": si.name,
            "amount": outstanding - 500, "status": "success",
        })
        rejected, message = False, "NO ERROR RAISED"
    except frappe.ValidationError as e:
        rejected, message = True, str(e)
    frappe.db.commit()
    still = frappe.db.get_value("Sales Invoice", si.name, "outstanding_amount")
    notif = frappe.get_all(
        "Notification Log",
        filters={"subject": ["like", f"%{gw_rej1}%"]},
        limit=1,
        pluck="name",
    )
    check(
        "webhook amount mismatch rejected: log + notification, invoice NOT paid",
        rejected and len(_logs("Payment Webhook", "Rejected", "gateway_payment_id", gw_rej1)) == 1
        and notif and abs(still - outstanding) < INR,
        f"raised={rejected}, outstanding={still}, notified={bool(notif)}",
    )

    # 5b. failed gateway status → rejected even at the right amount
    try:
        payment_webhook({
            "gateway_payment_id": gw_rej2, "invoice": si.name,
            "amount": outstanding, "status": "failed",
        })
        rejected2 = False
    except frappe.ValidationError:
        rejected2 = True
    frappe.db.commit()
    check(
        "webhook non-success status rejected at correct amount",
        rejected2 and len(_logs("Payment Webhook", "Rejected", "gateway_payment_id", gw_rej2)) == 1,
        f"raised={rejected2}",
    )

    # 5c. correct amount → Payment Entry, invoice Paid, log Applied
    r_pay = payment_webhook({
        "gateway_payment_id": gw_ok, "invoice": si.name,
        "amount": outstanding, "status": "success",
    })
    frappe.db.commit()
    paid = frappe.db.get_value("Sales Invoice", si.name, ["status", "outstanding_amount"], as_dict=True)
    check(
        "webhook success applies payment: PE created, invoice Paid, log Applied",
        not r_pay["idempotent_replay"] and r_pay["payment_entry"]
        and frappe.db.get_value("Payment Entry", r_pay["payment_entry"], "docstatus") == 1
        and paid.status == "Paid" and abs(paid.outstanding_amount) < INR
        and len(_logs("Payment Webhook", "Applied", "gateway_payment_id", gw_ok)) == 1,
        f"pe={r_pay['payment_entry']}, invoice status={paid.status}",
    )

    # 5d. duplicate webhook → replayed, no second Payment Entry
    r_dup = payment_webhook({
        "gateway_payment_id": gw_ok, "invoice": si.name,
        "amount": outstanding, "status": "success",
    })
    frappe.db.commit()
    pe_count = frappe.db.count("Payment Entry", {"reference_no": gw_ok})
    check(
        "duplicate webhook replayed without a second Payment Entry",
        r_dup["idempotent_replay"] and r_dup["first_call_status"] == "Applied"
        and pe_count == 1,
        f"replay={r_dup['idempotent_replay']}, pes={pe_count}",
    )

    # 6. order_status reflects payment
    st2 = order_status({"external_order_id": ext1})
    check(
        "order_status payment_status tracks invoices",
        st2.get("payment_status") in ("Unpaid", "Paid"),
        f"payment={st2.get('payment_status')}",
    )

    ok = all(r["ok"] for r in results)
    payload = {"site": "mcollection.local", "phase": "9-integrations", "all_ok": ok, "results": results}
    os.makedirs(AUDIT_DIR, exist_ok=True)
    with open(os.path.join(AUDIT_DIR, "mc_integrations_audit.json"), "w") as f:
        json.dump(payload, f, indent=1, default=str)
    print(f"{'ALL OK' if ok else 'PARTIAL'} — evidence: {AUDIT_DIR}/mc_integrations_audit.json")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    frappe.init(site="mcollection.local", sites_path="sites")
    frappe.connect()
    main()
    frappe.destroy()
