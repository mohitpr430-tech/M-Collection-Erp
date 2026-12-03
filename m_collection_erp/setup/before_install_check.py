# Pre-flight checks before install: native apps present, deterministic
# dependencies available. Fails loudly with exact instructions — never
# partially installs.

import frappe
from frappe import _


def run():
    installed = frappe.get_installed_apps()
    if "erpnext" not in installed:
        frappe.throw(_("ERPNext must be installed before m_collection_erp"))
    missing = []
    try:
        import qrcode  # noqa: F401
    except Exception:
        missing.append("qrcode")
    try:
        import python_barcode  # noqa: F401
    except Exception:
        missing.append("python-barcode")
    if missing:
        frappe.throw(
            _("Missing Python packages in the bench environment: {0}. "
              "Install with: bench/env/bin/pip install {1}").format(
                ", ".join(missing), " ".join(missing)
            )
        )
    return True
