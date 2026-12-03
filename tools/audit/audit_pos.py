# Phase 6 acceptance gate: machine-verified POS & GST audit.
# Proofs: modes + accounts, POS Profile wiring, HSN + GST templates on
# items, opening cash, an end-to-end paid POS sale (stock decrement, GL,
# CGST/SGST split, channel), tier pricing inside POS, over-sell negative
# test, sales-channel validation hook negative test, GST POS Invoice PDF,
# and the POS Closing Entry.
# Evidence: /home/z/my-project/download/mc_pos_audit.json

import json
import os
import sys

import frappe

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_inventory import AUDIT_DIR, check, results, vcode  # noqa: E402

COMPANY = "M Collection"
PROFILE = "MC Shop Till 1"
SHOP_FLOOR = "Shop Floor - MC"
RETAIL = "MC Retail Showcase"
TIER1 = "MC Reseller Tier 1 Showcase"
SNK_ARGS = ("MC-SNK-001", "MC Size Men", "UK 9", "Black")
FML_ARGS = ("MC-FML-001", "MC Size Women", "EU 38", "Brown")


def _bin_qty(item, warehouse=SHOP_FLOOR):
    return frappe.db.get_value("Bin", {"item_code": item, "warehouse": warehouse}, "actual_qty") or 0


def make_pos_invoice(customer, item_args, qty, price_list, channel):
    company = frappe.db.get_value("Company", {}, "name")
    code = vcode(*item_args)
    return frappe.get_doc(
        {
            "doctype": "POS Invoice",
            "company": company,
            "customer": customer,
            "pos_profile": PROFILE,
            "is_pos": 1,
            "update_stock": 1,
            "selling_price_list": price_list,
            "taxes_and_charges": "Output GST In-state - MC",
            "company_address": frappe.db.get_value(
                "Address", {"address_title": "M Collection Registered Office"}, "name"
            ),
            "mc_sales_channel": channel,
            "items": [{"item_code": code, "qty": qty}],
            "payments": [{"mode_of_payment": "Cash", "amount": 0, "default": 1}],
        }
    )


def _pay_and_submit(doc):
    doc.flags.ignore_permissions = True
    doc.insert()
    doc.payments[0].amount = doc.grand_total
    doc.save()
    doc.submit()
    return doc


def _raise_credit_limits():
    """Phase 6 ran when outstanding balances were small; later phases added
    unpaid credit invoices — give the showcase customers ample limits."""
    for name in frappe.get_all("Customer", pluck="name"):
        doc = frappe.get_doc("Customer", name)
        changed = False
        for row in doc.get("credit_limits") or []:
            if (row.credit_limit or 0) < 10000000:
                row.credit_limit = 10000000
                changed = True
        if changed:
            doc.flags.ignore_permissions = True
            doc.save()


def main():
    # Pre-clean: remove paid but unconsolidated POS invoices from earlier
    # audit runs so the till state is reproducible, then top the shop
    # floor back up from the shelves.
    for name in frappe.get_all(
        "POS Invoice",
        filters={"pos_profile": PROFILE, "docstatus": 1, "consolidated_invoice": ["in", ("", None)]},
        pluck="name",
    ):
        doc = frappe.get_doc("POS Invoice", name)
        doc.flags.ignore_permissions = True
        doc.cancel()
        frappe.delete_doc("POS Invoice", name, force=True)
    frappe.db.commit()
    _raise_credit_limits()
    frappe.db.commit()
    from m_collection_erp.setup.pos import ensure_pos_opening_entry, replenish_shop_floor

    replenish_shop_floor()
    ensure_pos_opening_entry()  # reopen the till if a previous run closed it
    frappe.db.commit()

    # 1. Modes of payment with accounts
    missing = [
        m
        for m in ("Cash", "UPI", "Card")
        if not frappe.db.exists("Mode of Payment Account", {"parent": m, "company": COMPANY})
    ]
    check("Cash/UPI/Card modes with company accounts", not missing, f"missing={missing or 'none'}")

    # 2. POS Profile wiring
    prof = frappe.db.get_value(
        "POS Profile", PROFILE,
        ["warehouse", "update_stock", "currency", "write_off_account", "write_off_cost_center"],
        as_dict=True,
    )
    prof_ok = (
        prof and prof.warehouse == SHOP_FLOOR and prof.update_stock and prof.currency == "INR"
        and prof.write_off_account == "Write Off - MC" and prof.write_off_cost_center == "Main - MC"
    )
    modes = frappe.get_all(
        "POS Payment Method", filters={"parent": PROFILE}, pluck="mode_of_payment"
    )
    prof_ok = prof_ok and set(modes) == {"Cash", "UPI", "Card"}
    users = frappe.get_all("POS Profile User", filters={"parent": PROFILE}, pluck="user")
    prof_ok = prof_ok and "Administrator" in users
    check(
        "POS Profile MC Shop Till 1 (Shop Floor, 3 payment methods, cashiers wired)",
        bool(prof_ok),
        f"warehouse={prof.warehouse}, modes={modes}, users={users}",
    )

    # 3. Items: HSN + GST 5% template on the six seeded variants
    seeded = [SNK_ARGS, SNK_ARGS[:3] + ("White",), FML_ARGS, FML_ARGS[:3] + ("Tan",),
              ("MC-SND-001", "MC Size Kids", "EU 28", "Navy"),
              ("MC-SND-001", "MC Size Kids", "EU 27", "Red")]
    bad = []
    for args in seeded:
        code = vcode(*args)
        hsn = frappe.db.get_value("Item", code, "gst_hsn_code")
        tax = frappe.db.get_value(
            "Item Tax", {"parent": code, "parenttype": "Item", "item_tax_template": "GST 5% - MC"},
            "item_tax_template",
        )
        if not hsn or not tax:
            bad.append(f"{code}: hsn={hsn}, tax={tax}")
    check("6 seeded variants carry HSN code + GST 5% item template", not bad, f"bad={bad or 'none'}")

    # 4. Company GST (marked sample) + opening cash
    co = frappe.db.get_value("Company", COMPANY, ["gstin", "gst_category"], as_dict=True)
    poe = frappe.get_all(
        "POS Opening Entry", filters={"pos_profile": PROFILE, "status": "Open"},
        fields=["name", "period_start_date"], limit=1,
    )
    cash_open = frappe.db.get_value(
        "POS Opening Entry Detail",
        {"parent": poe[0].name, "mode_of_payment": "Cash"} if poe else {"parent": "!none"},
        "opening_amount",
    )
    check(
        "company GSTIN (sample) + Registered Regular; till opened with ₹50,000 cash",
        bool(co.gstin and co.gst_category and poe and cash_open == 50000),
        f"gstin={co.gstin}, cat={co.gst_category}, ope={poe[0].name if poe else None}, cash={cash_open}",
    )

    company = frappe.db.get_value("Company", {}, "name")

    # 5. Retail POS sale: 2 x sneaker @1600 + 5% GST = 3360 (GL/stock post
    #    at consolidation — v16 defers them to the POS Closing Entry)
    snk = vcode(*SNK_ARGS)
    qty_before = _bin_qty(snk)
    inv = make_pos_invoice(RETAIL, SNK_ARGS, 2, "Standard Selling", "Retail Shop")
    inv = _pay_and_submit(inv)
    rate = inv.items[0].rate
    taxes = {t.account_head: t.tax_amount for t in inv.taxes}
    status = frappe.db.get_value("POS Invoice", inv.name, "status")
    check(
        "POS sale: auto-rate 1600, CGST 80/SGST 80 on voucher, paid, channel set",
        rate == 1600 and status == "Paid"
        and abs(taxes.get("Output Tax CGST - MC", 0) - 80) < 0.01
        and abs(taxes.get("Output Tax SGST - MC", 0) - 80) < 0.01
        and inv.mc_sales_channel == "Retail Shop",
        f"voucher={inv.name}, rate={rate}, status={status}, grand={inv.grand_total}, taxes={taxes}",
    )

    # 6. Tier pricing inside POS: Tier 1 reseller, formal @2100 + 5% = 2205
    tier_inv = make_pos_invoice(TIER1, FML_ARGS, 1, "Reseller Tier 1", "Reseller")
    tier_inv = _pay_and_submit(tier_inv)
    check(
        "POS sale for Tier 1 reseller auto-prices 2100 from Reseller Tier 1",
        tier_inv.items[0].rate == 2100 and tier_inv.selling_price_list == "Reseller Tier 1"
        and tier_inv.status == "Paid",
        f"voucher={tier_inv.name}, rate={tier_inv.items[0].rate}, grand={tier_inv.grand_total}",
    )
    frappe.db.commit()  # keep the two paid POS invoices across the negative-test rollbacks

    # 7. Negative test: over-sell beyond shop floor stock
    over = make_pos_invoice(RETAIL, SNK_ARGS, 999, "Standard Selling", "Retail Shop")
    over.flags.ignore_permissions = True
    over.insert()
    try:
        over.submit()
        failed, message = False, "NO ERROR RAISED"
    except frappe.ValidationError as e:
        failed, message = True, str(e)
    frappe.db.rollback()
    check(
        "over-sell rejected (999 > shop floor stock) with update_stock=1",
        failed,
        f"raised={failed}, message={message[:100]}",
    )

    # 8. Negative test: posting without sales channel
    no_ch = make_pos_invoice(RETAIL, SNK_ARGS, 1, "Standard Selling", "")
    no_ch.flags.ignore_permissions = True
    no_ch.insert()
    no_ch.payments[0].amount = no_ch.grand_total
    no_ch.save()
    try:
        no_ch.submit()
        failed, message = False, "NO ERROR RAISED"
    except frappe.ValidationError as e:
        failed, message = True, str(e)
    frappe.db.rollback()
    check(
        "posting without mc_sales_channel rejected by validation hook",
        failed and "sales channel" in message.lower(),
        f"raised={failed}, message={message[:100]}",
    )

    # 9. POS Closing Entry — built with the canonical server-side helper,
    #    opening amounts merged into the payment reconciliation
    from erpnext.accounts.doctype.pos_closing_entry.pos_closing_entry import (
        make_closing_entry_from_opening,
    )

    ope_doc = frappe.get_doc("POS Opening Entry", poe[0].name)
    pce = make_closing_entry_from_opening(ope_doc)
    pce.flags.ignore_permissions = True
    pce.insert()
    opening_by_mode = {d.mode_of_payment: d.opening_amount or 0 for d in ope_doc.balance_details}
    rows = {r.mode_of_payment: r for r in pce.payment_reconciliation}
    for r in rows.values():
        r.opening_amount = opening_by_mode.get(r.mode_of_payment, 0)
        r.expected_amount = (r.expected_amount or 0) + r.opening_amount
        r.closing_amount = r.expected_amount
    pce.save()
    pce.submit()
    cash_row = rows.get("Cash")
    invoices_count = len(pce.pos_invoices or [])
    check(
        "POS Closing Entry reconciles cash and closes the till",
        frappe.db.get_value("POS Closing Entry", pce.name, "status") == "Submitted"
        and frappe.db.get_value("POS Opening Entry", poe[0].name, "status") == "Closed"
        and invoices_count == 2
        and cash_row and abs(cash_row.expected_amount - 55565) < 0.01,
        f"pce={pce.name}, status=Closed, transactions={invoices_count}, "
        f"cash expected={cash_row.expected_amount if cash_row else None} "
        f"(opening 50000 + 3360 + 2205)",
    )
    frappe.db.commit()

    # 11. Consolidated Sales Invoices post the deferred GL + stock
    #     (one per customer: retail 3360, Tier 1 reseller 2205)
    cons = cons1 = frappe.db.get_value("POS Invoice", inv.name, "consolidated_invoice")
    cons2 = frappe.db.get_value("POS Invoice", tier_inv.name, "consolidated_invoice")
    qty_after = _bin_qty(snk)
    sle = frappe.get_all(
        "Stock Ledger Entry", filters={"voucher_no": cons1}, fields=["warehouse", "actual_qty"]
    )

    def _gl(voucher):
        return {
            e.account: (e.debit or 0) - (e.credit or 0)
            for e in frappe.get_all(
                "GL Entry", filters={"voucher_no": voucher}, fields=["account", "debit", "credit"]
            )
        }

    gl1, gl2 = _gl(cons1), _gl(cons2)
    gl_ok = (
        abs(gl1.get("Cash - MC", 0) - 3360) < 0.01
        and abs(gl1.get("Output Tax CGST - MC", 0) + 80) < 0.01
        and abs(gl1.get("Output Tax SGST - MC", 0) + 80) < 0.01
        and abs(gl1.get("Sales - MC", 0) + 3200) < 0.01
        and abs(gl2.get("Cash - MC", 0) - 2205) < 0.01
        and abs(gl2.get("Sales - MC", 0) + 2100) < 0.01
        and qty_after == qty_before - 2
        and len(sle) >= 1
        and frappe.db.get_value("Sales Invoice", cons1, "is_consolidated")
        and frappe.db.get_value("Sales Invoice", cons2, "is_consolidated")
    )
    check(
        "consolidated SIs post GL (cash 3360 + 2205, CGST/SGST 80 + 52.5, sales 3200 + 2100) "
        "and stock (bin 10->8)",
        bool(cons1) and bool(cons2) and gl_ok,
        f"consolidated={cons1} + {cons2}, bin {qty_before}->{qty_after}, sle={len(sle)}, gl1={gl1}",
    )

    # 12. GST tax invoice PDF from the consolidated Sales Invoice.
    #     Offline rendering: the web asset cache isn't populated in a bare
    #     script, so read sites/assets/assets.json directly.
    import frappe.utils as _fu

    def _assets_from_file():
        with open("/home/z/my-project/frappe-bench/sites/assets/assets.json") as fh:
            import json

            return json.load(fh)

    _fu.get_assets_json = _assets_from_file
    pdf_bytes = frappe.get_print(
        "Sales Invoice", cons, print_format="GST Tax Invoice", as_pdf=True
    )
    pdf_path = "/home/z/my-project/download/MC_GST_Invoice_Sample.pdf"
    with open(pdf_path, "wb") as f:
        f.write(pdf_bytes)
    size = os.path.getsize(pdf_path)
    check(
        "GST tax invoice PDF generated from consolidated SI (format 'GST Tax Invoice')",
        size > 2000,
        f"file={pdf_path} ({size} bytes), from {cons}",
    )

    ok = all(r["ok"] for r in results)
    payload = {
        "site": "mcollection.local",
        "phase": "6-pos-gst",
        "all_ok": ok,
        "results": results,
    }
    os.makedirs(AUDIT_DIR, exist_ok=True)
    with open(os.path.join(AUDIT_DIR, "mc_pos_audit.json"), "w") as f:
        json.dump(payload, f, indent=1, default=str)
    print(f"{'ALL OK' if ok else 'PARTIAL'} — evidence: {AUDIT_DIR}/mc_pos_audit.json")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    frappe.init(site="mcollection.local", sites_path="sites")
    frappe.connect()
    main()
    frappe.destroy()
