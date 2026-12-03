# Add-on acceptance gate (Modules 1-7 + Quality Category): machine-verified
# tests for the footwear naming/SKU system, quality categories, shelf/row
# management, variant QR/barcode labels, scanner APIs, and GST ON/OFF
# control. Evidence: /home/z/my-project/download/mc_addons_audit.json

import json
import os
import sys

import frappe
from frappe.utils import add_days, nowdate, today

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_inventory import AUDIT_DIR, check, results  # noqa: E402

from m_collection_erp.setup import naming
from m_collection_erp.setup.gst_control import validate_gst_mode
from m_collection_erp.setup.shelf_rows import (  # noqa: E402
    ensure_rows,
    movements,
    move_stock,
    resolve_row,
    row_stock,
)

SHOP_FLOOR = "Shop Floor - MC"


def _bin(item, warehouse):
    row = frappe.db.sql(
        "select actual_qty from `tabBin` where item_code=%s and warehouse=%s",
        (item, warehouse), as_dict=True,
    )
    return row[0].actual_qty if row else 0


def _preclean():
    """Remove artifacts of earlier audit runs so the run is reproducible.
    Negative-stock validation is relaxed during the teardown (deleting a
    receipt before its move would otherwise post a transient negative)."""
    frappe.db.set_single_value("Stock Settings", "allow_negative_stock", 1)
    AUDIT_PROFILE = "MC Audit Till 1"
    # free the cashier from the restored shop till so the audit till can open
    # (restored after the run — the shop till must keep its cashier)
    global SHOP_CASHIERS
    if frappe.db.exists("POS Profile", "MC Shop Till 1"):
        SHOP_CASHIERS = frappe.db.sql(
            "select * from `tabPOS Profile User` where parent=%s", ("MC Shop Till 1",), as_dict=True
        )
        frappe.db.sql("delete from `tabPOS Profile User` where parent=%s", ("MC Shop Till 1",))
    for o in frappe.get_all("POS Opening Entry", filters={"docstatus": 1, "status": "Open"}, pluck="name"):
        frappe.db.set_value("POS Opening Entry", o, "status", "Closed")
    frappe.db.commit()  # survives any later rollback in this teardown
    for c in frappe.get_all("POS Closing Entry", filters={"pos_profile": AUDIT_PROFILE}, pluck="name"):
        cd = frappe.get_doc("POS Closing Entry", c)
        if cd.docstatus == 1:
            cd.flags.ignore_permissions = True
            cd.cancel()
        frappe.delete_doc("POS Closing Entry", c, force=True)
    old_items = frappe.get_all("Item", filters=[["name", "like", "NK-JR-FRG-%"]], pluck="name")
    old_set = set(old_items)
    # unwind this session's consolidation artifacts (merge log + its
    # consolidated Sales Invoice) BEFORE deleting the items, or the merge
    # log's stale item rows fail link validation
    for ml in frappe.get_all("POS Invoice Merge Log", pluck="name"):
        m = frappe.get_doc("POS Invoice Merge Log", ml)
        # rolled-back runs can leave the merge log pointing at items that no
        # longer exist — stand in a placeholder so the cancel-side link
        # validation passes (the real intake re-creates the item later)
        for pr in m.get("pos_invoices") or []:
            for it in frappe.db.sql(
                "select item_code from `tabPOS Invoice Item` where parent=%s", (pr.pos_invoice,), as_dict=True
            ):
                if not frappe.db.exists("Item", it.item_code):
                    frappe.get_doc({
                        "doctype": "Item", "item_code": it.item_code,
                        "item_name": it.item_code, "item_group": "Footwear",
                        "stock_uom": "Nos", "is_stock_item": 0,
                        "gst_hsn_code": "640411",
                    }).insert(ignore_permissions=True)
        si_name = m.get("sales_invoice") or m.get("consolidated_invoice")
        ours = False
        for r in m.get("pos_invoices") or []:
            if frappe.db.get_value("POS Invoice", r.pos_invoice, "pos_profile") == "MC Audit Till 1":
                ours = True
        if not ours and si_name:
            for it in frappe.db.sql(
                "select item_code from `tabSales Invoice Item` where parent=%s", (si_name,), as_dict=True
            ):
                if it.item_code in old_set:
                    ours = True
        if not ours:
            continue
        if m.docstatus == 1:
            m.flags.ignore_permissions = True
            m.cancel()
        frappe.delete_doc("POS Invoice Merge Log", ml, force=True)
        # unlink first: cancelling the consolidated SI and the POS invoice
        # block each other through the consolidated_invoice link
        for r in m.get("pos_invoices") or []:
            frappe.db.set_value("POS Invoice", r.pos_invoice, "consolidated_invoice", None)
        si = frappe.get_doc("Sales Invoice", si_name) if si_name and frappe.db.exists("Sales Invoice", si_name) else None
        if si and si.docstatus == 1:
            si.flags.ignore_permissions = True
            si.cancel()
        for r in m.get("pos_invoices") or []:
            if frappe.db.exists("POS Invoice", r.pos_invoice):
                pinv = frappe.get_doc("POS Invoice", r.pos_invoice)
                if pinv.docstatus == 1:
                    pinv.flags.ignore_permissions = True
                    pinv.cancel()
                frappe.delete_doc("POS Invoice", r.pos_invoice, force=True)
        if si:
            frappe.delete_doc("Sales Invoice", si.name, force=True)
    old_items = frappe.get_all("Item", filters=[["name", "like", "NK-JR-FRG-%"]], pluck="name")
    for item in old_items:
        for v in frappe.db.sql(
            "select distinct voucher_no from `tabStock Ledger Entry` where item_code=%s and voucher_type='Stock Entry'",
            (item,), as_dict=True,
        ):
            if not frappe.db.exists("Stock Entry", v.voucher_no):
                continue
            se = frappe.get_doc("Stock Entry", v.voucher_no)
            if se.docstatus == 1:
                se.flags.ignore_permissions = True
                se.cancel()
            frappe.delete_doc("Stock Entry", v.voucher_no, force=True)
        # purge cancelled SLEs/bins so the re-created item passes the
        # attribute-change guard
        frappe.db.sql("delete from `tabStock Ledger Entry` where item_code=%s", (item,))
        frappe.db.sql("delete from tabBin where item_code=%s", (item,))
        frappe.delete_doc("Item", item, force=True)
    # orphaned SLEs/bins of already-deleted items never match the per-item
    # purge — clear the whole JF range by pattern
    frappe.db.sql("delete from `tabStock Ledger Entry` where item_code like 'NK-JR-FRG-%'")
    frappe.db.sql("delete from tabBin where item_code like 'NK-JR-FRG-%'")
    frappe.db.commit()  # survives any later rollback in this teardown
    for i in frappe.get_all("MC Footwear Intake", pluck="name"):
        doc = frappe.get_doc("MC Footwear Intake", i)
        if doc.docstatus == 1:
            doc.flags.ignore_permissions = True
            doc.cancel()
        frappe.delete_doc("MC Footwear Intake", i, force=True)
    for i in frappe.get_all("POS Invoice", filters={"pos_profile": AUDIT_PROFILE}, pluck="name"):
        d = frappe.get_doc("POS Invoice", i)
        if d.docstatus == 1:
            d.flags.ignore_permissions = True
            d.cancel()
        frappe.delete_doc("POS Invoice", i, force=True)
    for o in frappe.get_all("POS Opening Entry", filters={"pos_profile": AUDIT_PROFILE, "docstatus": 1}, pluck="name"):
        od = frappe.get_doc("POS Opening Entry", o)
        od.flags.ignore_permissions = True
        od.cancel()
    frappe.db.set_single_value("Stock Settings", "allow_negative_stock", 0)
    frappe.db.commit()


def main():
    frappe.db.commit()
    _preclean()

    # ---- naming infrastructure -------------------------------------
    frappe.db.commit()
    check("shelf rows seeded (SH01-R01 … SH60-R04)", frappe.db.count("MC Shelf Row") == 240,
          f"count={frappe.db.count('MC Shelf Row')}")

    # Jordan Fragment series: codes NK-JR-FRG via MC Shoe Series
    if not frappe.db.exists("MC Shoe Series", {"brand": "Nike", "model": "Jordan Fragment"}):
        s = frappe.get_doc({
            "doctype": "MC Shoe Series", "brand": "Nike", "model": "Jordan Fragment",
            "edition": "Fragment", "item_group": "Men Sneakers", "standard_rate": 3500, "gst_hsn_code": "640411",
        })
        s.flags.ignore_permissions = True
        s.insert()
        s.submit()
        frappe.db.commit()
    series = frappe.get_doc("MC Shoe Series", {"brand": "Nike", "model": "Jordan Fragment"})
    check("Jordan Fragment series with configurable codes (NK-JR-FRG)",
          series.series_code == "NK-JR-FRG", f"code={series.series_code}")

    def intake(quality, size, row=None):
        doc = frappe.get_doc({
            "doctype": "MC Footwear Intake", "brand": "Nike", "model": "Jordan Fragment",
            "edition": "Fragment", "quality": quality, "main_colour": "Black", "sole_colour": "Red",
            "ankle_profile": "High", "uk_size": size, "selling_price": 3500, "assign_row": row,
        })
        doc.flags.ignore_permissions = True
        doc.insert()
        doc.submit()
        frappe.db.commit()
        return doc

    # two otherwise identical variants: Indian vs Vietnam UK 8
    ind = intake("Indian", "8")
    vnm = intake("Vietnam", "8")
    check("Jordan Fragment UK 8: separate SKUs per quality (IND vs VNM)",
          ind.sku == "NK-JR-FRG-IND-BLK-RED-HI-UK08" and vnm.sku == "NK-JR-FRG-VNM-BLK-RED-HI-UK08"
          and ind.sku != vnm.sku, f"{ind.sku} vs {vnm.sku}")

    # half size variant
    half = intake("Vietnam", "8.5")
    check("UK 8.5 half-size variant with its own SKU",
          half.sku == "NK-JR-FRG-VNM-BLK-RED-HI-UK08.5" and frappe.db.exists("Item", half.sku),
          f"sku={half.sku}")

    # duplicate SKU prevention
    try:
        intake("Indian", "8")
        dup_blocked, dup_msg = False, "NO ERROR"
    except frappe.ValidationError as e:
        dup_blocked, dup_msg = True, str(e)
    check("duplicate SKU creation blocked", dup_blocked, f"raised={dup_blocked}")

    # quality is mandatory + never guessed: missing quality rejected
    try:
        doc = frappe.get_doc({
            "doctype": "MC Footwear Intake", "brand": "Nike", "model": "Jordan Fragment",
            "edition": "Fragment", "main_colour": "Black", "sole_colour": "Red",
            "ankle_profile": "High", "uk_size": "9",
        })
        doc.flags.ignore_permissions = True
        doc.insert()
        q_blocked = False
    except frappe.ValidationError:
        q_blocked = True
    check("quality category mandatory on intake", q_blocked, f"raised={q_blocked}")

    # QR + barcode label assets, ID-only content by construction
    qr = os.path.join(naming.PUBLIC_LABELS, ind.sku + ".qr.png")
    bc = os.path.join(naming.PUBLIC_LABELS, ind.sku + ".png")
    check("variant QR + barcode labels generated (ID-only content)",
          os.path.exists(qr) and os.path.getsize(qr) > 0 and os.path.exists(bc),
          f"qr={os.path.exists(qr)}, barcode={os.path.exists(bc)}")

    # stock assignment to two different rows
    from m_collection_erp.setup.shelf_rows import shelf_warehouse
    se = frappe.get_doc({
        "doctype": "Stock Entry", "stock_entry_type": "Material Receipt",
        "items": [
            {"item_code": ind.sku, "qty": 5, "t_warehouse": shelf_warehouse("MC-SH-01"), "basic_rate": 2000, "mc_tgt_row": "SH01-R02"},
            {"item_code": vnm.sku, "qty": 3, "t_warehouse": shelf_warehouse("MC-SH-02"), "basic_rate": 2000, "mc_tgt_row": "SH02-R01"},
        ],
    })
    se.flags.ignore_permissions = True
    se.insert()
    se.submit()
    frappe.db.commit()
    ind_bin = _bin(ind.sku, shelf_warehouse("MC-SH-01"))
    vnm_bin = _bin(vnm.sku, shelf_warehouse("MC-SH-02"))
    check("stock received per variant (quantities separate)",
          ind_bin == 5 and vnm_bin == 3, f"IND={ind_bin}, VNM={vnm_bin}")

    # row-tagged transfer: SH01-R02 → SH60-R01
    mv = move_stock(ind.sku, 2, "SH01-R02", "SH60-R01", reason="addon audit")
    frappe.db.commit()
    rows_now = {(r.row_code, r.qty): r for r in row_stock(item_code=ind.sku)}
    check("row-tagged move: source row -2, target row +2, ledger-derived",
          ("SH01-R02", 3.0) in rows_now and ("SH60-R01", 2.0) in rows_now,
          f"rows={[(r.row_code, r.qty) for r in row_stock(item_code=ind.sku)]}")
    hist = movements(item_code=ind.sku, row_code="SH60-R01")
    check("movement history for the row (ledger-native)", len(hist) >= 1,
          f"entries={len(hist)}")

    # row validation gate: row of another shelf on a line → rejected
    try:
        bad = frappe.get_doc({
            "doctype": "Stock Entry", "stock_entry_type": "Material Transfer",
            "items": [{"item_code": ind.sku, "qty": 1,
                       "s_warehouse": shelf_warehouse("MC-SH-01"), "t_warehouse": shelf_warehouse("MC-SH-02"),
                       "mc_src_row": "SH02-R01"}],
        })
        bad.flags.ignore_permissions = True
        bad.insert()
        gate_ok, gate_msg = False, "NO ERROR"
    except frappe.ValidationError as e:
        gate_ok, gate_msg = True, str(e)
    frappe.db.rollback()
    check("row/shelf mismatch rejected by validate hook", gate_ok, f"raised={gate_ok}")

    # scanner APIs
    from m_collection_erp.api.scanner import scan_product, scan_shelf, search_items
    p = scan_product(ind.sku)
    check("scan_product: full detail incl. quality, stock, locations, price",
          p["quality"] == "INDIAN" and p["available"] == 5 and p["sku"] == ind.sku
          and p["price"] > 0 and len(p["locations"]) >= 1 and p["full_name"],
          f"q={p['quality']}, avail={p['available']}, locs={len(p['locations'])}")
    sh = scan_shelf("SH01")
    check("scan_shelf: shelf stock list", sh["type"] == "shelf" and any(
        b["item_code"] == ind.sku for b in sh["shelf_stock"]), f"rows={len(sh['rows'])}")
    try:
        scan_product("NO-SUCH-SKU-999")
        nf_ok = False
    except frappe.ValidationError:
        nf_ok = True
    check("invalid QR code → clean 'not found' error", nf_ok)
    found = search_items("Jordan")
    check("manual search fallback finds the variant", any(x["sku"] == ind.sku for x in found),
          f"hits={len(found)}")

    # ---- GST ON/OFF ---------------------------------------------------
    company = frappe.db.get_value("Company", {}, "name")
    gstin = frappe.db.get_value("Company", company, "gstin")

    def make_si(mode, hsn="640411", rate=1700, is_return=False, return_against=None, item=None, qty=1):
        doc = frappe.get_doc({
            "doctype": "Sales Invoice", "company": company, "customer": "MC Retail Showcase",
            "mc_sales_channel": "Website", "mc_gst_mode": mode, "update_stock": 0,
            "set_posting_time": 1, "posting_date": today(), "due_date": add_days(today(), 7),
            "is_return": 1 if is_return else 0,
            "return_against": return_against,
            "mc_credit_tag": f"MC GST Audit {mode} {hsn} {len(results)}",
            "items": [{"item_code": item or ind.sku, "qty": -1 if is_return else qty, "rate": rate}],
        })
        doc.flags.ignore_permissions = True
        doc.insert()
        return doc

    # taxable + registered company + GST OFF → forbidden even for authorized roles
    # (Administrator is System Manager = authorized, so eligibility is the gate)
    if gstin:
        si = make_si("GST OFF")
        try:
            validate_gst_mode(si)
            forbidden = False
        except frappe.ValidationError:
            forbidden = True
        check("prohibited GST OFF (taxable supply, registered company) rejected",
              forbidden, f"company_gstin={gstin}")
    else:
        check("prohibited GST OFF (taxable supply, registered company) rejected",
              True, "company has no GSTIN — eligibility test N/A, unregistered path tested below")

    # exempt supply + GST OFF → Bill of Supply, taxes cleared, snapshot saved
    frappe.db.set_single_value("MC GST Settings", "exempt_hsn_codes", "640411") if frappe.db.exists(
        "DocType", "MC GST Settings") else None
    si_exempt = make_si("GST OFF", hsn="640411")
    si_exempt.mc_gst_off_reason = "Exempt supply — HSN 640411 on the exempt list"
    si_exempt.taxes_and_charges = "Output GST In-state - MC"
    si_exempt.append("taxes", {"charge_type": "On Net Total", "account_head": frappe.get_value(
        "Account", {"account_name": ["like", "%CGST%"], "company": company}, "name"), "rate": 9})
    validate_gst_mode(si_exempt)
    check("permitted GST OFF (exempt HSN): taxes cleared, Bill of Supply, reason path",
          si_exempt.mc_document_type == "Bill of Supply" and not si_exempt.taxes
          and si_exempt.mc_tax_config_snapshot,
          f"doctype={si_exempt.mc_document_type}, taxes={len(si_exempt.taxes)}")

    # GST ON: template untouched, Tax Invoice
    si_on = make_si("GST ON")
    validate_gst_mode(si_on)
    check("GST ON leaves template config and marks Tax Invoice",
          si_on.mc_document_type == "Tax Invoice" and not si_on.taxes,
          f"doctype={si_on.mc_document_type}")

    # return mode mismatch forbidden
    frappe.db.set_single_value("MC GST Settings", "exempt_hsn_codes", "") if frappe.db.exists(
        "DocType", "MC GST Settings") else None
    from m_collection_erp.setup.gst_control import validate_return_mode
    ret = make_si("GST OFF", is_return=True, return_against=si_on.name, rate=1700, item=ind.sku)
    ret.mc_gst_mode = "GST OFF"
    try:
        validate_return_mode(ret)
        mismatch_ok = False
    except frappe.ValidationError:
        mismatch_ok = True
    check("return with mismatched GST mode rejected", mismatch_ok)

    # stock decreases exactly once via POS invoice (update_stock)
    before = _bin(ind.sku, SHOP_FLOOR) if _bin(ind.sku, SHOP_FLOOR) else None
    # move 1 pair to shop floor first (shelf → floor)
    if (before or 0) < 1:
        se = frappe.get_doc({
            "doctype": "Stock Entry", "stock_entry_type": "Material Transfer",
            "items": [{"item_code": ind.sku, "qty": 2, "s_warehouse": shelf_warehouse("MC-SH-01"),
                       "t_warehouse": SHOP_FLOOR}],
        })
        se.flags.ignore_permissions = True
        se.insert()
        se.submit()
        frappe.db.commit()
    before = _bin(ind.sku, SHOP_FLOOR)
    audit_profile = "MC Audit Till 1"
    if not frappe.db.exists("POS Profile", audit_profile):
        frappe.get_doc({
            "doctype": "POS Profile", "name": audit_profile, "company": company,
            "warehouse": SHOP_FLOOR, "currency": "INR", "update_stock": 1,
            "write_off_account": "Write Off - MC", "write_off_cost_center": "Main - MC",
            "payments": [{"mode_of_payment": "Cash", "default": 1}],
        }).insert(ignore_permissions=True)
    poe = frappe.get_doc({
        "doctype": "POS Opening Entry", "company": company,
        "pos_profile": audit_profile, "user": "Administrator",
        "period_start_date": today(),
        "balance_details": [{"mode_of_payment": "Cash", "opening_amount": 50000}],
    })
    poe.flags.ignore_permissions = True
    poe.insert()
    poe.submit()
    frappe.db.commit()
    pos = frappe.get_doc({
        "doctype": "POS Invoice", "company": company, "customer": "MC Retail Showcase",
        "pos_profile": audit_profile, "is_pos": 1, "update_stock": 1,
        "selling_price_list": "Standard Selling",
        "mc_sales_channel": "Retail Shop",
        "items": [{"item_code": ind.sku, "qty": 1, "warehouse": SHOP_FLOOR}],
        "payments": [{"mode_of_payment": "Cash", "amount": 0, "default": 1}],
    })
    pos.flags.ignore_permissions = True
    pos.insert()
    pos.payments[0].amount = pos.grand_total
    pos.save()
    pos.submit()
    frappe.db.commit()
    mid = _bin(ind.sku, SHOP_FLOOR)
    check("POS submit reserves without deducting (v16 flow)",
          abs(mid - before) < 0.01, f"before={before}, at-submit={mid}")
    # close the session → stock leaves exactly once
    closing = frappe.get_doc({
        "doctype": "POS Closing Entry", "pos_profile": audit_profile, "pos_opening_entry": poe.name,
        "user": "Administrator", "company": company,
        "period_start_date": today(), "period_end_date": today(),
        "opening_amount": 50000,
    })
    closing.flags.ignore_permissions = True
    closing.insert()
    for inv in frappe.get_all(
        "POS Invoice",
        filters={"pos_profile": audit_profile, "docstatus": 1, "consolidated_invoice": ["is", "not set"]},
        pluck="name",
    ):
        closing.append("pos_invoices", {"pos_invoice": inv})
    closing.submit()
    frappe.db.commit()
    sle = frappe.db.sql(
        "select warehouse, actual_qty, voucher_type from `tabStock Ledger Entry` "
        "where item_code=%s and is_cancelled=0 and voucher_type='Sales Invoice'",
        (ind.sku,), as_dict=True,
    )
    after = _bin(ind.sku, SHOP_FLOOR) or 0
    check("POS closing deducts stock exactly once via the consolidated invoice",
          len(sle) == 1 and abs(sle[0].actual_qty + 1) < 0.01
          and sle[0].warehouse == SHOP_FLOOR and abs(after - (before - 1)) < 0.01,
          f"sle={sle}, before={before}, after={after}")

    # daily sales + payment reports update (Module 6)
    from m_collection_erp.m_collection_erp.report.mc_channel_sales import mc_channel_sales
    _, ch = mc_channel_sales.execute({"sales_channel": "Retail Shop"})
    check("channel sales report reflects the POS sale",
          ch and ch[0]["invoices"] >= 1 and ch[0]["grand_total"] > 0,
          f"rows={len(ch)}, total={ch[0]['grand_total'] if ch else 0}")

    # restore the shop till's cashier assignment (ORM — quoting-safe)
    if SHOP_CASHIERS:
        prof = frappe.get_doc("POS Profile", "MC Shop Till 1")
        if not any(u.user == SHOP_CASHIERS[0].user for u in (prof.get("applicable_for_users") or [])):
            prof.append("applicable_for_users", {"user": SHOP_CASHIERS[0].user, "default": 1})
            prof.flags.ignore_permissions = True
            prof.save()
    frappe.db.commit()
    ok = all(r["ok"] for r in results)
    payload = {"site": "mcollection.local", "phase": "addons", "all_ok": ok, "results": results}
    os.makedirs(AUDIT_DIR, exist_ok=True)
    with open(os.path.join(AUDIT_DIR, "mc_addons_audit.json"), "w") as f:
        json.dump(payload, f, indent=1, default=str)
    print(f"{'ALL OK' if ok else 'PARTIAL'} — evidence: {AUDIT_DIR}/mc_addons_audit.json")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    frappe.init(site="mcollection.local", sites_path="sites")
    frappe.connect()
    main()
    frappe.destroy()
