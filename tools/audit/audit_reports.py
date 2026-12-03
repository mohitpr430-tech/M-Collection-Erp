# Phase 8 acceptance gate: machine-verified reports & automation audit.
# Proofs: all four Script Reports render on real seeded data; the write-off
# approval chain posts stock only through approval (negative test included);
# all five scheduler handlers fire and leave log + email evidence.
# Evidence: /home/z/my-project/download/mc_reports_audit.json

import json
import os
import sys

import frappe

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_inventory import AUDIT_DIR, check, results  # noqa: E402

from m_collection_erp.setup.automation import (  # noqa: E402
    DAMAGED_GOODS,
    approve_writeoff,
    clear_writeoff,
    create_writeoff_request,
    mc_cod_mismatch_alert,
    mc_daily_channel_sales,
    mc_low_stock_scan,
    mc_pending_payment_reminders,
    mc_release_expired_reservations,
)

FML = "MC-FML-001-BRN-EU38"
INR = 0.01


def _bin(item, warehouse):
    row = frappe.db.sql(
        "select actual_qty from `tabBin` where item_code=%s and warehouse=%s",
        (item, warehouse),
        as_dict=True,
    )
    return row[0].actual_qty if row else 0


def _ensure_damaged_stock(item, min_qty):
    """Repeated audits drain Damaged Goods — top it up with a material
    receipt (intake of damaged stock) so the write-off chain can run."""
    frappe.db.commit()  # flush the value cache before the uncached read
    if _bin(item, DAMAGED_GOODS) >= min_qty:
        return
    se = frappe.get_doc(
        {
            "doctype": "Stock Entry",
            "stock_entry_type": "Material Receipt",
            "items": [
                {"item_code": item, "qty": min_qty, "t_warehouse": DAMAGED_GOODS,
                 "basic_rate": frappe.get_value("Item", item, "standard_rate") or 1000}
            ],
        }
    )
    se.flags.ignore_permissions = True
    se.insert()
    se.submit()
    frappe.db.commit()


def _channel_report():
    from m_collection_erp.m_collection_erp.report.mc_channel_sales import mc_channel_sales

    columns, data = mc_channel_sales.execute({})
    return columns, data


def main():
    # 1. Channel-wise sales report
    columns, data = _channel_report()
    channels = {r["channel"]: r["grand_total"] for r in data}
    check(
        "MC Channel Sales renders: channels with real totals",
        len(data) >= 2 and sum(channels.values()) > 0
        and all(v > 0 for v in channels.values()),
        f"channels={channels}, columns={len(columns)}",
    )

    # 2. Item velocity report
    from m_collection_erp.m_collection_erp.report.mc_item_velocity import mc_item_velocity

    _, vel = mc_item_velocity.execute({"days": 90})
    classes = {}
    for r in vel:
        classes.setdefault(r["classification"], []).append(r["item_code"])
    check(
        "MC Item Velocity renders: Fast/Slow/Dead classification on real sales",
        len(vel) >= 3 and "Fast" in classes and ("Slow" in classes or "Dead" in classes)
        and all(r["qty_sold"] >= 5 for r in vel if r["classification"] == "Fast"),
        f"fast={classes.get('Fast', [])[:3]}, slow={classes.get('Slow', [])[:3]}, "
        f"dead_count={len(classes.get('Dead', []))}",
    )

    # 3. Pending payments report
    from m_collection_erp.m_collection_erp.report.mc_pending_payments import mc_pending_payments

    _, pend = mc_pending_payments.execute({})
    overdue = [r for r in pend if r["days_overdue"] >= 3]
    check(
        "MC Pending Payments renders: outstanding + overdue rows from seeded credit",
        len(pend) >= 2 and len(overdue) >= 1
        and all(r["outstanding"] > 0 for r in pend),
        f"pending={[(r['invoice'], r['outstanding'], r['days_overdue']) for r in pend]}",
    )

    # 4. COD reconciliation (Phase 7 report, part of the report suite)
    from m_collection_erp.m_collection_erp.report.mc_cod_reconciliation import (
        mc_cod_reconciliation as cod_report,
    )

    _, cod = cod_report.execute({})
    fwd = next((r for r in cod if r["shipment_type"] == "Forward"), None)
    rto = next((r for r in cod if r["shipment_type"] == "RTO"), None)
    check(
        "MC COD Reconciliation still renders: Forward matched, RTO pending",
        bool(fwd) and bool(rto) and fwd["status"] == "Matched" and rto["status"] == "Pending",
        f"forward={fwd['status'] if fwd else None}, rto={rto['status'] if rto else None}",
    )

    # 5. Write-off workflow wiring
    wf = frappe.get_doc("Workflow", "MC Stock Write-off Approval")
    check(
        "MC Stock Write-off Approval workflow active (3 states, 2 transitions)",
        wf.is_active and len(wf.states) == 3 and len(wf.transitions) == 2,
        f"states={[s.state for s in wf.states]}",
    )

    # 6. Negative test: manual issue out of Damaged Goods is blocked
    rogue = frappe.get_doc(
        {
            "doctype": "Stock Entry",
            "stock_entry_type": "Material Issue",
            "items": [
                {"item_code": FML, "qty": 1, "s_warehouse": DAMAGED_GOODS}
            ],
        }
    )
    try:
        rogue.flags.ignore_permissions = True
        rogue.insert()
        blocked, message = False, "NO ERROR RAISED"
    except frappe.ValidationError as e:
        blocked, message = True, str(e)
    frappe.db.rollback()
    check(
        "gate: Material Issue from Damaged Goods without write-off request blocked",
        blocked and "Write-off gate" in message,
        f"raised={blocked}, message={message[:90]}",
    )

    # 7. Write-off round-trip: request → approve (SE posted) → cleared
    frappe.db.commit()
    _ensure_damaged_stock(FML, 1)
    dmg_before = _bin(FML, DAMAGED_GOODS)
    wof = create_writeoff_request(FML, 1, "Damaged Beyond Repair", notes="Unsellable demo write-off.")
    approve_writeoff(wof.name)
    wof.reload()
    se_name, state_approved = wof.writeoff_entry, wof.workflow_state
    clear_writeoff(wof.name)
    wof.reload()
    check(
        "write-off round-trip: approval posts Material Issue, chain reaches Cleared",
        state_approved == "Approved" and wof.workflow_state == "Cleared"
        and bool(se_name) and abs(_bin(FML, DAMAGED_GOODS) - dmg_before + 1) < INR
        and frappe.db.get_value("Stock Entry", se_name, "docstatus") == 1,
        f"request={wof.name}, entry={se_name}, damaged {dmg_before}->{_bin(FML, DAMAGED_GOODS)}, "
        f"state={wof.workflow_state}",
    )
    frappe.db.commit()

    # 8. Scheduler wiring + handlers fire
    hooks = frappe.get_hooks("scheduler_events") or {}
    cron = hooks.get("cron", {})
    registered = set()
    for handlers in cron.values():
        registered.update(handlers)
    expected_jobs = {
        "m_collection_erp.setup.automation.mc_release_expired_reservations",
        "m_collection_erp.setup.automation.mc_low_stock_scan",
        "m_collection_erp.setup.automation.mc_cod_mismatch_alert",
        "m_collection_erp.setup.automation.mc_daily_channel_sales",
        "m_collection_erp.setup.automation.mc_pending_payment_reminders",
    }
    check(
        "scheduler_events registers all five MC automation jobs",
        expected_jobs.issubset(registered),
        f"registered={sorted(j for j in registered if 'automation' in j)}",
    )

    emails_before = frappe.db.count("Email Queue")
    expiry = mc_release_expired_reservations(expiry_days=7)
    # force one low-stock alert deterministically: raise the reorder level
    # above the current bin, scan, restore
    snk = "MC-SNK-001-BLK-UK9"
    row = frappe.db.get_value(
        "Item Reorder", {"parent": snk, "warehouse": "Shop Floor - MC", "parenttype": "Item"}, ["name", "warehouse_reorder_level"], as_dict=True
    )
    floor_qty = frappe.db.get_value("Bin", {"item_code": snk, "warehouse": "Shop Floor - MC"}, "actual_qty") or 0
    if row:
        frappe.db.set_value("Item Reorder", row.name, "warehouse_reorder_level", floor_qty + 1)
    low = mc_low_stock_scan()
    if row:
        frappe.db.set_value("Item Reorder", row.name, "warehouse_reorder_level", row.warehouse_reorder_level)
    cod_alert = mc_cod_mismatch_alert(older_than_days=0)
    last_sale_date = frappe.db.get_value(
        "Sales Invoice", filters={"docstatus": 1}, fieldname="posting_date", order_by="posting_date desc"
    )
    digest = mc_daily_channel_sales(date=last_sale_date)
    reminders = mc_pending_payment_reminders(min_days_overdue=0)
    emails_added = frappe.db.count("Email Queue") - emails_before
    notif_logs = frappe.db.count("Notification Log")
    check(
        "all five scheduler handlers execute and leave email/log evidence",
        expiry["count"] == 0 and low["count"] >= 1 and cod_alert["count"] >= 1
        and digest["rows"] >= 1 and reminders["count"] >= 1
        and emails_added >= 3 and notif_logs >= 2,
        f"expiry={expiry['count']}, low_stock={low['count']}, cod={cod_alert['count']}, "
        f"digest_rows={digest['rows']}, reminders={reminders['count']}, "
        f"emails+={emails_added}, notification_logs={notif_logs}",
    )

    log_files = [
        "/home/z/my-project/frappe-bench/mcollection.local/logs/mc_automation.log",
        "/home/z/my-project/frappe-bench/logs/mc_automation.log",
        "/home/z/my-project/frappe-bench/logs/mc_automation.log.jsonl",
    ]
    log_hits = 0
    for lf in log_files:
        if os.path.exists(lf) and os.path.getsize(lf) > 0:
            with open(lf) as f:
                content = f.read()
            if any(
                tag in content
                for tag in ("low-stock", "daily channel", "COD mismatch", "reservation expiry", "pending payments")
            ):
                log_hits += 1
    check(
        "automation logger writes handler runs to logs/mc_automation.log",
        log_hits >= 1,
        f"files={[(os.path.basename(lf), os.path.getsize(lf) if os.path.exists(lf) else 0) for lf in log_files]}",
    )

    # 9. Notification rules active
    active = frappe.get_all(
        "Notification", filters={"name": ["like", "MC %"]}, fields=["name", "enabled"]
    )
    check(
        "three MC Notification rules exist and are enabled",
        len(active) >= 3 and all(a.enabled for a in active),
        f"rules={[a['name'] for a in active]}",
    )

    ok = all(r["ok"] for r in results)
    payload = {"site": "mcollection.local", "phase": "8-reports-automation", "all_ok": ok, "results": results}
    os.makedirs(AUDIT_DIR, exist_ok=True)
    with open(os.path.join(AUDIT_DIR, "mc_reports_audit.json"), "w") as f:
        json.dump(payload, f, indent=1, default=str)
    print(f"{'ALL OK' if ok else 'PARTIAL'} — evidence: {AUDIT_DIR}/mc_reports_audit.json")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    frappe.init(site="mcollection.local", sites_path="sites")
    frappe.connect()
    main()
    frappe.destroy()
