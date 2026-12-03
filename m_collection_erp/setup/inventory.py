# Inventory foundation (Phase 1-4 seed): item-group tree, item attributes
# (incl. the footwear add-on attributes), HSN codes, warehouse tree (60
# shelves + aux + shop floor), shelf labels, variant templates + variants.

import frappe
from frappe import _

from m_collection_erp.setup.pos import ensure_shop_floor

COLOR_CODES = {"Black": "BLK", "Brown": "BRN", "Navy": "NVY", "White": "WHT", "Tan": "TAN", "Red": "RED"}


def ensure_item_groups():
    if frappe.db.exists("Item Group", "M Collection"):
        return
    root = frappe.get_doc({"doctype": "Item Group", "item_group_name": "M Collection", "parent_item_group": "All Item Groups", "is_group": 1})
    root.insert(ignore_permissions=True)
    footwear = frappe.get_doc({"doctype": "Item Group", "item_group_name": "Footwear", "parent_item_group": "M Collection", "is_group": 1})
    footwear.insert(ignore_permissions=True)
    for kind in ("Men", "Women", "Kids"):
        kind_doc = frappe.get_doc({"doctype": "Item Group", "item_group_name": kind, "parent_item_group": "Footwear", "is_group": 1})
        kind_doc.insert(ignore_permissions=True)
        for style in ("Casual Shoes", "Formal Shoes", "Sandals", "Sneakers", "Sports Shoes"):
            frappe.get_doc({"doctype": "Item Group", "item_group_name": f"{kind} {style}", "parent_item_group": kind, "is_group": 0}).insert(ignore_permissions=True)


def ensure_attributes():
    seeds = [
        ("MC Colour", ["Black", "Brown", "Navy", "White", "Tan", "Red"]),
        ("MC Size Men", ["UK 6", "UK 7", "UK 8", "UK 9", "UK 10", "UK 11", "UK 12"]),
        ("MC Size Women", ["EU 36", "EU 37", "EU 38", "EU 39", "EU 40", "EU 41"]),
        ("MC Size Kids", ["EU 26", "EU 27", "EU 28", "EU 29", "EU 30"]),
        ("MC Quality", ["Indian", "Vietnam"]),
        ("MC Sole Colour", ["Black", "Red", "White"]),
        ("MC Ankle Profile", ["Low", "High"]),
        ("MC UK Size", ["UK03", "UK04", "UK05", "UK06", "UK07", "UK08", "UK08.5", "UK09", "UK10", "UK11", "UK12"]),
    ]
    for name, values in seeds:
        if not frappe.db.exists("Item Attribute", name):
            frappe.get_doc(
                {
                    "doctype": "Item Attribute",
                    "attribute_name": name,
                    "item_attribute_values": [{"attribute_value": v, "abbr": v.replace(" ", "")} for v in values],
                }
            ).insert(ignore_permissions=True)


def ensure_hsn_codes():
    for code in ("640411", "640419", "640399", "640299"):
        if frappe.db.exists("GST HSN Code", code):
            continue
        if frappe.db.exists("DocType", "GST HSN Code"):
            doc = frappe.get_doc({"doctype": "GST HSN Code", "hsn_code": code, "description": "Footwear"})
            doc.flags.ignore_permissions = True
            try:
                doc.insert()
            except Exception:
                pass


def ensure_warehouses():
    company = frappe.db.get_value("Company", {}, "name")
    store = frappe.db.get_value("Warehouse", {"warehouse_name": "M Collection Store", "company": company}, "name")
    if not store:
        parent = frappe.db.get_value("Warehouse", {"warehouse_name": "All Warehouses", "company": company}, "name")
        root = frappe.get_doc({"doctype": "Warehouse", "warehouse_name": "M Collection Store", "company": company, "parent_warehouse": parent, "is_group": 1})
        root.insert(ignore_permissions=True)
        store = root.name
    aux = ["In Transit", "Damaged Goods", "Returns Holding"]
    existing = frappe.get_all("Warehouse", filters={"parent_warehouse": store}, pluck="warehouse_name")
    for name in aux:
        if name not in existing:
            frappe.get_doc({"doctype": "Warehouse", "warehouse_name": name, "company": company, "parent_warehouse": store}).insert(ignore_permissions=True)
    for s in range(1, 61):
        shelf = f"MC-SH-{s:02d}"
        if shelf not in existing:
            frappe.get_doc({"doctype": "Warehouse", "warehouse_name": shelf, "company": company, "parent_warehouse": store}).insert(ignore_permissions=True)
    ensure_shop_floor()
    frappe.db.commit()


def ensure_shelf_labels():
    """63 Code128 PNGs (60 shelves + 3 aux) under the app's public assets."""
    import os

    try:
        import python_barcode
    except Exception:
        return []
    out_dir = os.path.join(frappe.get_app_path("m_collection_erp"), "public", "images", "shelf-labels")
    os.makedirs(out_dir, exist_ok=True)
    names = [f"MC-SH-{s:02d}" for s in range(1, 61)] + ["In Transit", "Damaged Goods", "Returns Holding"]
    written = []
    for name in names:
        target = os.path.join(out_dir, f"{name}.png")
        if os.path.exists(target):
            continue
        try:
            python_barcode.get("code128", name, writer=python_barcode.writer.ImageWriter()).save(
                os.path.join(out_dir, name)
            )
            written.append(name)
        except Exception:
            pass
    return written


TEMPLATES = [
    {"code": "MC-SNK-001", "group": "Men Sneakers", "attr": "MC Size Men",
     "sizes": ["UK 6", "UK 7", "UK 8", "UK 9", "UK 10", "UK 11", "UK 12"],
     "colors": ["Black", "White"], "hsn": "640411", "rate": 1600},
    {"code": "MC-FML-001", "group": "Women Formal Shoes", "attr": "MC Size Women",
     "sizes": ["EU 36", "EU 37", "EU 38", "EU 39", "EU 40", "EU 41"],
     "colors": ["Brown", "Tan"], "hsn": "640399", "rate": 1900},
    {"code": "MC-SND-001", "group": "Kids Sandals", "attr": "MC Size Kids",
     "sizes": ["EU 26", "EU 27", "EU 28", "EU 29", "EU 30"],
     "colors": ["Navy", "Red"], "hsn": "640299", "rate": 900},
]


def ensure_templates_and_variants():
    ensure_item_groups()
    ensure_attributes()
    created = 0
    for t in TEMPLATES:
        if not frappe.db.exists("Item", t["code"]):
            frappe.get_doc(
                {
                    "doctype": "Item", "item_code": t["code"], "item_name": t["code"],
                    "item_group": t["group"], "stock_uom": "Nos", "is_stock_item": 1,
                    "has_variants": 1, "gst_hsn_code": "640419",
                    "attributes": [
                        {"attribute": "MC Colour"},
                        {"attribute": t["attr"]},
                        {"attribute": "MC Quality"},
                    ],
                }
            ).insert(ignore_permissions=True)
        for color in t["colors"]:
            for size in t["sizes"]:
                code = variant_code(t["code"], color, size)
                if frappe.db.exists("Item", code):
                    continue
                frappe.get_doc(
                    {
                        "doctype": "Item", "item_code": code, "item_name": f"{t['code']} {color} {size}",
                        "item_group": t["group"], "stock_uom": "Nos", "is_stock_item": 1,
                        "gst_hsn_code": t["hsn"], "variant_of": t["code"],
                        "attributes": [
                            {"attribute": "MC Colour", "attribute_value": color},
                            {"attribute": t["attr"], "attribute_value": size},
                        ],
                    }
                ).insert(ignore_permissions=True)
                created += 1
    frappe.db.commit()
    return created


def variant_code(template, color, size):
    return f"{template}-{COLOR_CODES.get(color, color[:3].upper())}-{size.replace(' ', '')}"


def seed_opening_stock():
    """Open the demo bins via a native Stock Reconciliation (ledger + GL)."""
    if frappe.db.exists("Stock Reconciliation", {"docstatus": 1, "purpose": "Stock Reconciliation"}):
        return None
    ensure_templates_and_variants()
    rows = []
    seeds = [
        ("MC-SNK-001-BLK-UK9", "MC-SH-01 - MC", 11),
        ("MC-SNK-001-WHT-UK10", "MC-SH-01 - MC", 12),
        ("MC-FML-001-BRN-EU38", "MC-SH-02 - MC", 9),
        ("MC-FML-001-TAN-EU39", "MC-SH-02 - MC", 8),
        ("MC-SND-001-NVY-EU28", "MC-SH-03 - MC", 15),
        ("MC-SND-001-RED-EU27", "MC-SH-03 - MC", 11),
        ("MC-SNK-001-BLK-UK9", "MC-SH-60 - MC", 3),
    ]
    company = frappe.db.get_value("Company", {}, "name")
    for item, wh, qty in seeds:
        if not frappe.db.exists("Item", item):
            continue
        rows.append({
            "item_code": item, "warehouse": wh, "qty": qty, "valuation_rate": 800, "company": company,
        })
    if not rows:
        return None
    reco = frappe.get_doc({
        "doctype": "Stock Reconciliation", "company": company,
        "reconciliation_type": "Stock Reconciliation", "purpose": "Stock Reconciliation",
        "set_posting_time": 1, "posting_date": frappe.utils.add_days(frappe.utils.nowdate(), -30),
        "items": rows,
    })
    reco.flags.ignore_permissions = True
    reco.insert()
    reco.submit()
    frappe.db.commit()
    return reco.name
