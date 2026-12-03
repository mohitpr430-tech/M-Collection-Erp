# Named footwear SKU system (Module 2 + Quality Category addendum).
# BRAND-MODEL-EDITION-QUALITY-COLOUR-SOLE-PROFILE-UKSIZE, configurable
# abbreviations in MC Naming Code, one variant + SKU per combination,
# QR/barcode labels whose QR carries the internal variant ID only.

import os
import re

import frappe
from frappe import _

ATTRIBUTES = {
    "quality": "MC Quality",
    "colour": "MC Colour",
    "sole_colour": "MC Sole Colour",
    "ankle_profile": "MC Ankle Profile",
    "uk_size": "MC UK Size",
}

APP_PATH = "m_collection_erp"
PUBLIC_LABELS = os.path.join(
    frappe.get_app_path(APP_PATH), "public", "images", "variant-labels"
)


# ---------------------------------------------------------------------------
# MC Naming Code helpers (configurable abbreviations, never guessed)
# ---------------------------------------------------------------------------
def code_for(entity, value):
    """Return the configurable code for (entity, value); auto-suggests (and
    records) a code on first use — the code stays editable afterwards."""
    if not value:
        return None
    existing = frappe.db.get_value(
        "MC Naming Code", {"entity": entity, "value": value}, "code"
    )
    if existing:
        return existing
    base = re.sub(r"[^A-Za-z0-9]", "", value).upper()[:3] or "XX0"
    code = base
    i = 1
    while frappe.db.exists("MC Naming Code", {"entity": entity, "code": code}):
        code = f"{base}{i}"
        i += 1
    frappe.get_doc(
        {
            "doctype": "MC Naming Code",
            "entity": entity,
            "value": value,
            "code": code,
        }
    ).insert(ignore_permissions=True)
    return code


def validate_naming_code(doc, method=None):
    dup = frappe.db.get_value(
        "MC Naming Code",
        {"entity": doc.entity, "code": doc.code, "name": ["!=", doc.name]},
        "name",
    )
    if dup:
        frappe.throw(
            _("Abbreviation code {0} already exists for entity {1} ({2})").format(
                doc.code, doc.entity, dup
            )
        )
    dup = frappe.db.get_value(
        "MC Naming Code",
        {"entity": doc.entity, "value": doc.value, "name": ["!=", doc.name]},
        "name",
    )
    if dup:
        frappe.throw(
            _("Value {0} already coded for entity {1} ({2})").format(
                doc.value, doc.entity, dup
            )
        )


def ensure_naming_codes():
    """Seed the requirement's example abbreviations (idempotent)."""
    seeds = [
        ("Brand", "Nike", "NK"),
        ("Model", "Jordan Fragment", "JR"),
        ("Edition", "Fragment", "FRG"),
        ("Quality", "Indian", "IND"),
        ("Quality", "Vietnam", "VNM"),
        ("Colour", "Black", "BLK"),
        ("Colour", "Red", "RED"),
        ("Sole Colour", "Red", "RED"),
        ("Ankle Profile", "High", "HI"),
        ("Ankle Profile", "Low", "LO"),
    ]
    for entity, value, code in seeds:
        if not frappe.db.exists("MC Naming Code", {"entity": entity, "value": value}):
            frappe.get_doc(
                {
                    "doctype": "MC Naming Code",
                    "entity": entity,
                    "value": value,
                    "code": code,
                }
            ).insert(ignore_permissions=True)


# ---------------------------------------------------------------------------
# UK size slugs: 3 -> UK03, 8 -> UK08, 8.5 -> UK08.5
# ---------------------------------------------------------------------------
def uk_slug(size):
    try:
        val = float(size)
    except (TypeError, ValueError):
        frappe.throw(_("UK size must be a number in half steps (3, 3.5, 4, …)"))
    if val % 1 not in (0, 0.5) or val < 0:
        frappe.throw(_("UK size must be a whole or half size (3, 3.5, 4, …)"))
    slug = f"UK{int(val):02d}"
    if val % 1 == 0.5:
        slug += ".5"
    return slug


# ---------------------------------------------------------------------------
# Series (Brand+Model+Edition -> series code, template auto-creation)
# ---------------------------------------------------------------------------
def build_sku(brand, model, edition, quality, colour, sole_colour, ankle_profile, size):
    parts = [
        code_for("Brand", brand),
        code_for("Model", model),
        code_for("Edition", edition) if edition else None,
        code_for("Quality", quality),
        code_for("Colour", colour),
        code_for("Sole Colour", sole_colour),
        code_for("Ankle Profile", ankle_profile),
        uk_slug(size),
    ]
    return "-".join(p for p in parts if p)


def validate_series(doc, method=None):
    parts = [
        code_for("Brand", doc.brand),
        code_for("Model", doc.model),
        code_for("Edition", doc.edition) if doc.edition else None,
    ]
    doc.series_code = "-".join(p for p in parts if p)
    dup = frappe.db.exists(
        "MC Shoe Series",
        {
            "brand": doc.brand,
            "model": doc.model,
            "edition": doc.edition,
            "name": ["!=", doc.name],
        },
    )
    if dup:
        frappe.throw(_("Series {0} already exists ({1})").format(doc.series_code, dup))


def on_series_submit(doc, method=None):
    """Auto-create the variant template (5 variant attributes) for the series."""
    if frappe.db.exists("Item", doc.series_code):
        return
    frappe.get_doc(
        {
            "doctype": "Item",
            "item_code": doc.series_code,
            "item_name": " ".join(p for p in [doc.brand, doc.model, doc.edition] if p),
            "item_group": doc.item_group or "Footwear",
            "stock_uom": "Nos",
            "is_stock_item": 1,
            "has_variants": 1,
            "gst_hsn_code": doc.gst_hsn_code,
            "standard_rate": doc.standard_rate,
            "variant_attributes": [
                {"attribute": ATTRIBUTES["quality"]},
                {"attribute": ATTRIBUTES["colour"]},
                {"attribute": ATTRIBUTES["sole_colour"]},
                {"attribute": ATTRIBUTES["ankle_profile"]},
                {"attribute": ATTRIBUTES["uk_size"]},
            ],
        }
    ).insert(ignore_permissions=True)


# ---------------------------------------------------------------------------
# Footwear Intake: the employee entry form -> SKU -> variant -> labels
# ---------------------------------------------------------------------------
def intake_full_name(doc):
    base = " ".join(p for p in [doc.brand, doc.model, doc.edition] if p)
    return _("{0} — {1} / {2} — {3} — UK {4}").format(
        base, doc.main_colour, doc.sole_colour, doc.ankle_profile, doc.uk_size
    )


def validate_intake(doc, method=None):
    if not doc.quality:
        frappe.throw(_("Quality Category is mandatory and is never guessed"))
    if doc.quality not in ("Indian", "Vietnam"):
        frappe.throw(_("Quality Category must be Indian or Vietnam"))
    doc.sku_preview = build_sku(
        doc.brand, doc.model, doc.edition, doc.quality,
        doc.main_colour, doc.sole_colour, doc.ankle_profile, doc.uk_size,
    )
    doc.full_name = intake_full_name(doc)
    if doc.sku_override:
        if not doc.override_reason:
            frappe.throw(_("An authorized SKU override requires a mandatory reason"))
        sku = doc.sku_override.strip()
    else:
        sku = doc.sku_preview
    doc.sku = sku
    if frappe.db.exists("Item", sku):
        frappe.throw(
            _("Duplicate SKU {0} — this variant already exists and stock is never merged").format(sku)
        )


def on_intake_submit(doc, method=None):
    if frappe.db.exists("Item", doc.sku):
        frappe.throw(_("Duplicate SKU {0}").format(doc.sku))
    series = frappe.db.get_value(
        "MC Shoe Series",
        {"brand": doc.brand, "model": doc.model, "edition": doc.edition},
        ["series_code", "item_group", "gst_hsn_code", "standard_rate"],
        as_dict=True,
    )
    item_group = (series and series.item_group) or "Footwear"
    hsn = (series and series.gst_hsn_code) or None
    item = frappe.get_doc(
        {
            "doctype": "Item",
            "item_code": doc.sku,
            "item_name": doc.full_name,
            "item_group": item_group,
            "stock_uom": "Nos",
            "is_stock_item": 1,
            "gst_hsn_code": hsn,
            "standard_rate": doc.selling_price or (series and series.standard_rate),
            "image": doc.product_image,
            "variant_of": (series and series.series_code) or None,
            "attributes": [
                {"attribute": ATTRIBUTES["quality"], "attribute_value": doc.quality},
                {"attribute": ATTRIBUTES["colour"], "attribute_value": doc.main_colour},
                {"attribute": ATTRIBUTES["sole_colour"], "attribute_value": doc.sole_colour},
                {"attribute": ATTRIBUTES["ankle_profile"], "attribute_value": doc.ankle_profile},
                {"attribute": ATTRIBUTES["uk_size"], "attribute_value": uk_slug(doc.uk_size)},
            ],
            "mc_quality_category": doc.quality,
            "mc_brand": doc.brand,
            "mc_model": doc.model,
            "mc_edition": doc.edition,
            "mc_sole_colour": doc.sole_colour,
            "mc_ankle_profile": doc.ankle_profile,
            "mc_uk_size": uk_slug(doc.uk_size),
            "mc_full_name": doc.full_name,
        }
    )
    item.flags.ignore_permissions = True
    item.insert()
    if doc.assign_row:
        item.db_set("mc_default_row", doc.assign_row)
    rate = doc.selling_price or (series and series.standard_rate) or 0
    if rate:
        if not frappe.db.exists(
            "Item Price", {"item_code": doc.sku, "price_list": "Standard Selling"}
        ):
            frappe.get_doc(
                {
                    "doctype": "Item Price",
                    "item_code": doc.sku,
                    "price_list": "Standard Selling",
                    "price_list_rate": rate,
                }
            ).insert(ignore_permissions=True)
    doc.db_set("variant_id", item.name)
    doc.db_set("sku", doc.sku)
    make_variant_labels(doc.sku, item.name)


def on_intake_cancel(doc, method=None):
    # labels and the variant stay auditable; stock is handled by native cancels
    pass


def make_variant_labels(sku, variant_id):
    """QR content is the stable internal variant ID only — never a URL."""
    os.makedirs(PUBLIC_LABELS, exist_ok=True)
    try:
        import qrcode

        qr = qrcode.QRCode(box_size=4, border=2)
        qr.add_data(variant_id)
        qr.make(fit=True)
        qr.make_image().save(os.path.join(PUBLIC_LABELS, f"{sku}.qr.png"))
    except Exception as e:
        frappe.throw(_("QR generation failed ({0}). Install: pip install qrcode").format(e))
    try:
        import python_barcode

        writer = python_barcode.writer.ImageWriter()
        python_barcode.get("code128", sku, writer=writer).save(
            os.path.join(PUBLIC_LABELS, sku)
        )
    except Exception as e:
        frappe.throw(_("Barcode generation failed ({0}). Install: pip install python-barcode").format(e))


# ---------------------------------------------------------------------------
# Guard: variant attributes / identity never silently change once stock exists
# ---------------------------------------------------------------------------
def guard_variant_attributes(doc, method=None):
    if not (doc.name and frappe.db.exists("Item", doc.name)):
        return
    old = frappe.get_doc("Item", doc.name)
    if doc.variant_of:
        old_vals = sorted(a.attribute_value for a in old.get("attributes") or [])
        new_vals = sorted(a.attribute_value for a in doc.get("attributes") or [])
        if old_vals != new_vals and frappe.db.exists(
            "Stock Ledger Entry", {"item_code": doc.name, "is_cancelled": 0}
        ):
            frappe.throw(
                _("Variant attributes cannot be changed once stock exists for {0}").format(doc.name)
            )
    if old.mc_quality_category and doc.mc_quality_category and old.mc_quality_category != doc.mc_quality_category:
        frappe.throw(
            _("Quality Category is part of the variant identity and can never be merged or changed ({0})").format(doc.name)
        )


def correct_variant(item, updates=None, reason=None):
    """Authorized SKU/attribute correction with a mandatory reason, audited on
    the Item as a comment (spec: authorization + audit history)."""
    if not reason:
        frappe.throw(_("A correction requires a mandatory reason (audit history)"))
    allowed_roles = {"System Manager", "Stock Manager", "Accounts Manager"}
    if not (allowed_roles & set(frappe.get_roles())):
        frappe.throw(_("Only authorized roles may correct variants"))
    doc = frappe.get_doc("Item", item)
    updates = updates or {}
    for k, v in updates.items():
        if k.startswith("mc_"):
            doc.set(k, v)
    doc.flags.ignore_permissions = True
    doc.save()
    doc.add_comment("Comment", text=_("Authorized correction: {0}").format(reason))
    return doc
