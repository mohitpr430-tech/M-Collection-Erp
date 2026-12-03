# GST ON/OFF (Module 1). GST ON uses the configured IC tax templates — rates
# are NEVER hardcoded. GST OFF is only allowed when the law permits it
# (unregistered company, or every HSN on the configurable exempt list) and
# only for authorized roles; every legitimate GST OFF stores a per-invoice
# snapshot (who/when/why/which configuration) and becomes a Bill of Supply.

import json

import frappe
from frappe import _
from frappe.utils import now_datetime

OFF_ROLES = {"System Manager", "Accounts Manager"}


def _company_gstin(company):
    return frappe.db.get_value("Company", company, "gstin")


def _item_hsns(doc):
    hsns = []
    for d in doc.get("items") or []:
        hsn = frappe.db.get_value("Item", d.item_code, "gst_hsn_code")
        hsns.append(hsn or "")
    return hsns


def _exempt_hsns():
    codes = frappe.db.get_single_value("MC GST Settings", "exempt_hsn_codes") or ""
    return {c.strip() for c in codes.replace(",", "\n").split() if c.strip()}


def _clear_taxes(doc):
    doc.set("taxes", [])


def _snapshot(doc, mode, reason):
    company = doc.get("company")
    payload = {
        "mode": mode,
        "reason": reason,
        "company": company,
        "company_gstin": _company_gstin(company),
        "gst_off_allowed_by": "company without GSTIN" if not _company_gstin(company) else "exempt HSN list",
        "items": [
            {"item_code": d.item_code, "hsn": hsn}
            for d, hsn in zip(doc.get("items") or [], _item_hsns(doc))
        ],
        "tax_template": doc.get("taxes_and_charges"),
        "user": frappe.session.user,
        "timestamp": now_datetime().isoformat(),
        "setting": frappe.get_single("MC GST Settings").as_dict()
        if frappe.db.exists("DocType", "MC GST Settings")
        else {},
    }
    doc.mc_tax_config_snapshot = json.dumps(payload, indent=1, default=str)


def validate_gst_mode(doc, method=None):
    """Deterministic GST ON/OFF gate. Callable directly and via before_submit."""
    mode = doc.get("mc_gst_mode") or "GST ON"
    if mode == "GST ON":
        doc.set("mc_document_type", "Tax Invoice")
        return
    # ---- GST OFF ----------------------------------------------------------
    if not (OFF_ROLES & set(frappe.get_roles())):
        frappe.throw(_("GST OFF may only be applied by authorized roles"))
    reason = doc.get("mc_gst_off_reason")
    if not reason:
        frappe.throw(_("A GST OFF reason is mandatory for the audit trail"))
    gstin = _company_gstin(doc.get("company"))
    hsns = _item_hsns(doc)
    exempt = _exempt_hsns()
    eligible = (not gstin) or all(h in exempt for h in hsns if h)
    if not eligible:
        frappe.throw(
            _(
                "GST cannot be suppressed on a taxable supply: company {0} is GST-registered "
                "and item HSN {1} is not on the exempt list. GST OFF rejected."
            ).format(doc.get("company"), hsns and hsns[0])
        )
    _clear_taxes(doc)
    doc.set("mc_document_type", "Bill of Supply")
    _snapshot(doc, mode, reason)


def validate_return_mode(doc, method=None):
    """A return's GST mode must match the original invoice (never convert a
    tax invoice refund into a bill-of-supply refund or vice versa)."""
    if not doc.get("is_return") or not doc.get("return_against"):
        return
    original_mode = None
    for dt in ("Sales Invoice", "POS Invoice"):
        if frappe.db.exists(dt, doc.return_against):
            original_mode = frappe.db.get_value(dt, doc.return_against, "mc_gst_mode")
            break
    if original_mode and doc.get("mc_gst_mode") and original_mode != doc.mc_gst_mode:
        frappe.throw(
            _("GST mode of the return ({0}) does not match the original invoice ({1})").format(
                doc.mc_gst_mode, original_mode
            )
        )
    if original_mode and not doc.get("mc_gst_mode"):
        doc.set("mc_gst_mode", original_mode)
