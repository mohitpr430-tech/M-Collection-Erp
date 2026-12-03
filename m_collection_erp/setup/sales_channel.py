# Sales channel tagging (Phase 6): every outward-facing document must carry
# mc_sales_channel so the channel report (retail / website / wholesale /
# reseller) is deterministic. Consolidated POS invoices and returns inherit
# their channel and are not blocked.

import frappe
from frappe import _

CHANNELS = ("Retail Shop", "Website", "Wholesale", "Reseller")


def require_channel(doc, method=None):
    if doc.get("mc_sales_channel"):
        return
    if doc.get("is_consolidated"):
        # POS Closing Entry consolidation inherits channels from the POS invoices
        return
    if doc.get("is_return"):
        return
    frappe.throw(
        _("{0} {1} cannot be posted without a sales channel (mc_sales_channel). "
          "Pick Retail Shop, Website, Wholesale or Reseller.").format(doc.doctype, doc.name)
    )


def require_channel_dn(doc, method=None):
    """Delivery Note: channel optional; when present it must be a valid one."""
    if doc.get("mc_sales_channel") and doc.mc_sales_channel not in CHANNELS:
        frappe.throw(_("Invalid sales channel {0}").format(doc.mc_sales_channel))


def require_channel_pe(doc, method=None):
    """Payment Entry: channel optional; when present it must be a valid one."""
    if doc.get("mc_sales_channel") and doc.mc_sales_channel not in CHANNELS:
        frappe.throw(_("Invalid sales channel {0}").format(doc.mc_sales_channel))
