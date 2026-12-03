# In-app scanner APIs (Module 3): results come straight from the certified
# ERP database and are rendered inside the ERP — codes carry internal
# identifiers only, so nothing can redirect outside the ERP, and scanning
# never moves stock.

import frappe
from frappe import _

SHELF_PREFIX = "MC-SH-"


def _attr_value(item, attribute):
    return frappe.db.get_value(
        "Item Variant Attribute",
        {"parent": item, "attribute": attribute},
        "attribute_value",
    )


def _find_item(code):
    item = frappe.db.get_value("Item", code, "name")
    if item:
        return item
    barcode = frappe.db.get_value("Item Barcode", {"barcode": code}, "parent")
    return barcode


def _price(item_code):
    for pl in ("Standard Selling",):
        price = frappe.db.get_value(
            "Item Price",
            {"item_code": item_code, "price_list": pl, "selling": 1},
            "price_list_rate",
            order_by="valid_from desc",
        )
        if price:
            return price
    return frappe.db.get_value("Item Price", {"item_code": item_code}, "price_list_rate")


def _shelf_stock(item_code):
    rows = frappe.db.sql(
        """
        select warehouse, sum(actual_qty) as qty, sum(reserved_qty) as reserved
        from `tabBin`
        where item_code = %(item)s and (warehouse like 'MC-SH-%' or warehouse = 'Shop Floor - MC')
        group by warehouse
        """,
        {"item": item_code},
        as_dict=True,
    )
    return rows


@frappe.whitelist()
def scan_product(code):
    item = _find_item(code)
    if not item:
        frappe.throw(_("No product found for code {0}").format(code))
    doc = frappe.get_doc("Item", item)
    quality = doc.get("mc_quality_category") or _attr_value(item, "MC Quality")
    rows = _shelf_stock(item)
    available = sum(r.qty for r in rows)
    reserved = sum(r.reserved for r in rows)
    locations = []
    from m_collection_erp.setup.shelf_rows import row_stock

    for r in row_stock(item_code=item):
        shelf = r.row_code.split("-R")[0]
        locations.append(
            {
                "shelf": shelf,
                "row": r.row_code,
                "warehouse": r.warehouse,
                "qty": r.qty,
            }
        )
    if not locations:
        for r in rows:
            if r.qty > 0 and r.warehouse == "Shop Floor - MC":
                locations.append({"shelf": "SHOP FLOOR", "row": None, "warehouse": r.warehouse, "qty": r.qty})
    status = "In Stock" if available > 0 else "Out of Stock"
    return {
        "type": "product",
        "sku": doc.name,
        "variant_id": doc.name,
        "item_name": doc.item_name,
        "full_name": doc.get("mc_full_name") or doc.item_name,
        "brand": doc.get("mc_brand"),
        "model": doc.get("mc_model"),
        "edition": doc.get("mc_edition"),
        "quality": (quality or "").upper() if quality else None,
        "quality_raw": quality,
        "colour": _attr_value(item, "MC Colour"),
        "sole_colour": doc.get("mc_sole_colour") or _attr_value(item, "MC Sole Colour"),
        "ankle_profile": doc.get("mc_ankle_profile"),
        "uk_size": doc.get("mc_uk_size"),
        "image": doc.image,
        "price": _price(item) or 0,
        "available": available,
        "reserved": reserved,
        "total": available + reserved,
        "stock_status": status,
        "locations": locations,
    }


@frappe.whitelist()
def scan_shelf(code):
    code = (code or "").strip()
    if code.endswith(" - MC"):
        warehouse = code
        shelf = code.split(" - ")[0]
    else:
        shelf = code.split("-R")[0] if "-R" in code else code
        warehouse = f"{shelf} - MC"
    if not frappe.db.exists("Warehouse", warehouse):
        frappe.throw(_("Shelf {0} does not exist").format(code))
    rows = frappe.db.sql(
        """
        select b.item_code, b.actual_qty, i.item_name, i.mc_quality_category
        from `tabBin` b
        join tabItem i on i.name = b.item_code
        where b.warehouse = %(wh)s and b.actual_qty > 0
        order by b.item_code
        """,
        {"wh": warehouse},
        as_dict=True,
    )
    shelf_stock = [
        {
            "item_code": r.item_code,
            "item_name": r.item_name,
            "quality": (r.mc_quality_category or "").upper() if r.mc_quality_category else None,
            "qty": r.actual_qty,
        }
        for r in rows
    ]
    row_list = frappe.get_all(
        "MC Shelf Row",
        filters={"shelf": warehouse},
        fields=["row_code", "bin_label"],
        order_by="row_code",
    )
    per_row = {}
    for r in shelf_stock:
        pass
    return {
        "type": "shelf",
        "shelf": shelf,
        "warehouse": warehouse,
        "rows": row_list,
        "shelf_stock": shelf_stock,
    }


@frappe.whitelist()
def search_items(query):
    query = (query or "").strip()
    if not query:
        return []
    like = f"%{query}%"
    items = frappe.db.sql(
        """
        select name, item_name, image, mc_quality_category
        from tabItem
        where (name like %(q)s or item_name like %(q)s or ifnull(mc_full_name,'') like %(q)s)
          and ifnull(has_variants, 0) = 0
        order by modified desc
        limit 20
        """,
        {"q": like},
        as_dict=True,
    )
    out = []
    for r in items:
        rows = _shelf_stock(r.name)
        out.append(
            {
                "sku": r.name,
                "item_name": r.item_name,
                "quality": (r.mc_quality_category or "").upper() if r.mc_quality_category else None,
                "image": r.image,
                "available": sum(x.qty for x in rows),
                "price": _price(r.name) or 0,
            }
        )
    return out


@frappe.whitelist()
def move_stock(code, qty, src_row, tgt_row):
    """Authorized shelf-to-shelf move (Stock Manager / System Manager only).
    Scanning itself never moves stock — this is an explicit action."""
    allowed = {"System Manager", "Stock Manager"}
    if not (allowed & set(frappe.get_roles())):
        frappe.throw(_("Only authorized roles may move stock"))
    from m_collection_erp.setup.shelf_rows import move_stock as _move

    qty = float(qty)
    se = _move(code, qty, src_row, tgt_row, reason="Scanner move")
    return {"stock_entry": se.name}
