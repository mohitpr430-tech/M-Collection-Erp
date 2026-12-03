# Shelf & row management (Module 5). SH01-R01 … SH60-R04 (240 rows) with an
# optional bin. Row stock is DERIVED from the native Stock Ledger (Stock
# Ledger Entry x Stock Entry Detail join) — there is no second inventory
# database. Scanning never moves stock; only move_stock posts one Stock Entry.

import re

import frappe
from frappe import _

SHELVES = 60
ROWS_PER_SHELF = 4


def shelf_warehouse(code):
    """Resolve 'MC-SH-01' (or an already-suffixed warehouse name) to the shelf
    Warehouse name, validating existence."""
    if code.endswith(" - MC"):
        name = code
    else:
        name = f"{code} - MC"
    if not frappe.db.exists("Warehouse", name):
        frappe.throw(_("Shelf warehouse {0} does not exist").format(name))
    return name


def ensure_rows():
    """Seed SH01-R01 … SH60-R04 (idempotent)."""
    created = 0
    for s in range(1, SHELVES + 1):
        shelf = f"MC-SH-{s:02d} - MC"
        if not frappe.db.exists("Warehouse", shelf):
            continue
        for r in range(1, ROWS_PER_SHELF + 1):
            row_code = f"SH{s:02d}-R{r:02d}"
            if frappe.db.exists("MC Shelf Row", row_code):
                continue
            frappe.get_doc(
                {
                    "doctype": "MC Shelf Row",
                    "row_code": row_code,
                    "shelf": shelf,
                    "row": str(r),
                }
            ).insert(ignore_permissions=True)
            created += 1
    frappe.db.commit()
    return created


def validate_row_doc(doc, method=None):
    if not re.fullmatch(r"SH\d{2}-R\d{2}", doc.row_code or ""):
        frappe.throw(_("Row code must look like SH01-R01"))
    shelf = doc.shelf or ""
    num = int(doc.row_code[2:4])
    if shelf and not shelf.startswith(f"MC-SH-{num:02d}"):
        frappe.throw(_("Row {0} does not belong to shelf warehouse {1}").format(doc.row_code, shelf))


def resolve_row(row_code):
    doc = frappe.db.get_value(
        "MC Shelf Row", row_code, ["row_code", "shelf", "bin_label"], as_dict=True
    )
    if not doc:
        frappe.throw(_("Shelf row {0} does not exist").format(row_code))
    return doc


def validate_rows(doc, method=None):
    """Row/shelf mismatch gate: a row tag must belong to the line's warehouse."""
    for d in doc.get("items") or []:
        if d.get("mc_src_row"):
            row = resolve_row(d.mc_src_row)
            if d.get("s_warehouse") and row.shelf != d.s_warehouse:
                frappe.throw(
                    _("Row/shelf mismatch: source row {0} belongs to {1}, not {2}").format(
                        d.mc_src_row, row.shelf, d.s_warehouse
                    )
                )
        if d.get("mc_tgt_row"):
            row = resolve_row(d.mc_tgt_row)
            if d.get("t_warehouse") and row.shelf != d.t_warehouse:
                frappe.throw(
                    _("Row/shelf mismatch: target row {0} belongs to {1}, not {2}").format(
                        d.mc_tgt_row, row.shelf, d.t_warehouse
                    )
                )


def _row_deltas(item_code=None):
    """Ledger-derived row quantities: target rows add, source rows subtract."""
    cond = "and sed.item_code = %(item)s" if item_code else ""
    params = {"item": item_code} if item_code else {}
    plus = frappe.db.sql(
        f"""
        select sed.mc_tgt_row as row_code, sum(sed.qty) as qty
        from `tabStock Entry Detail` sed
        join `tabStock Entry` se on se.name = sed.parent
        where se.docstatus = 1 and sed.docstatus = 1
          and ifnull(sed.mc_tgt_row, '') <> ''
          {cond}
        group by sed.mc_tgt_row
        """,
        params,
        as_dict=True,
    )
    minus = frappe.db.sql(
        f"""
        select sed.mc_src_row as row_code, sum(sed.qty) as qty
        from `tabStock Entry Detail` sed
        join `tabStock Entry` se on se.name = sed.parent
        where se.docstatus = 1 and sed.docstatus = 1
          and ifnull(sed.mc_src_row, '') <> ''
          {cond}
        group by sed.mc_src_row
        """,
        params,
        as_dict=True,
    )
    agg = {}
    for r in plus:
        agg[r.row_code] = agg.get(r.row_code, 0.0) + float(r.qty)
    for r in minus:
        agg[r.row_code] = agg.get(r.row_code, 0.0) - float(r.qty)
    return agg


def row_stock(item_code=None, shelf=None):
    agg = _row_deltas(item_code)
    out = []
    for row_code, qty in sorted(agg.items()):
        if abs(qty) < 0.0001:
            continue
        try:
            row = resolve_row(row_code)
        except Exception:
            continue
        if shelf and not row.shelf.startswith(shelf):
            continue
        out.append(frappe._dict(row_code=row_code, qty=qty, warehouse=row.shelf))
    return out


def movements(item_code=None, row_code=None):
    cond_items = ["docstatus = 1"]
    params = {}
    if row_code:
        cond_items.append("(ifnull(sed.mc_src_row,'') = %(row)s or ifnull(sed.mc_tgt_row,'') = %(row)s)")
        params["row"] = row_code
    if item_code:
        cond_items.append("sed.item_code = %(item)s")
        params["item"] = item_code
    where = " and ".join(cond_items)
    return frappe.db.sql(
        f"""
        select se.name as voucher_no, se.posting_date, se.posting_time, se.remarks as reason,
               sed.item_code, sed.qty, sed.mc_src_row as from_row, sed.mc_tgt_row as to_row,
               sed.s_warehouse, sed.t_warehouse
        from `tabStock Entry Detail` sed
        join `tabStock Entry` se on se.name = sed.parent
        where {where}
        order by se.posting_date desc, se.creation desc
        """,
        params,
        as_dict=True,
    )


def move_stock(item_code, qty, src_row, tgt_row, reason=None):
    """Authorized shelf-to-shelf transfer — exactly one Stock Entry."""
    src = resolve_row(src_row)
    tgt = resolve_row(tgt_row)
    available = {r.row_code: r.qty for r in row_stock(item_code)}
    if available.get(src_row, 0) < qty:
        frappe.throw(
            _("Row {0} has only {1} of {2} (need {3})").format(
                src_row, available.get(src_row, 0), item_code, qty
            )
        )
    se = frappe.get_doc(
        {
            "doctype": "Stock Entry",
            "stock_entry_type": "Material Transfer",
            "remarks": reason or "Shelf move",
            "items": [
                {
                    "item_code": item_code,
                    "qty": qty,
                    "s_warehouse": src.shelf,
                    "t_warehouse": tgt.shelf,
                    "mc_src_row": src_row,
                    "mc_tgt_row": tgt_row,
                    "basic_rate": frappe.db.get_value("Item", item_code, "valuation_rate") or 0,
                }
            ],
        }
    )
    se.flags.ignore_permissions = True
    se.insert()
    se.submit()
    return se
