# Payment gateway webhook (Phase 9). Deterministic, idempotent payment
# application: one gateway_payment_id -> one Payment Entry. Amount mismatches
# and non-success statuses are rejected with an integration log + notification
# and never touch the invoice.

import frappe
from frappe import _
from frappe.utils import flt, nowdate, today

INR_TOLERANCE = 0.01


def _log(status, payload, reference=None, message=None, error=None):
    frappe.get_doc(
        {
            "doctype": "MC Integration Log",
            "integration_type": "Payment Webhook",
            "status": status,
            "gateway_payment_id": payload.get("gateway_payment_id"),
            "payload": frappe.as_json(payload),
            "reference_doctype": "Payment Entry" if (reference and status == "Applied") else None,
            "reference_name": reference if status == "Applied" else None,
            "message": message,
            "error_detail": error,
        }
    ).insert(ignore_permissions=True)


def _reject(payload, message, invoice=None):
    _log("Rejected", payload, reference=invoice, message=message, error=message)
    _notify_payment_failure(payload.get("gateway_payment_id"), message)
    frappe.db.commit()
    frappe.throw(message)


def _notify_payment_failure(gateway_payment_id, message):
    frappe.get_doc(
        {
            "doctype": "Notification Log",
            "for_user": frappe.session.user or "Administrator",
            "subject": f"Payment webhook rejected ({gateway_payment_id}): {message}",
            "email_content": message,
            "type": "Alert",
        }
    ).insert(ignore_permissions=True)


def payment_webhook(payload):
    """Apply a gateway payment webhook.

    payload keys: gateway_payment_id, invoice (Sales Invoice name), amount,
    status ("success" required). Returns the applied payment entry; duplicate
    calls replay without a second Payment Entry."""
    gateway_payment_id = payload.get("gateway_payment_id")
    invoice = payload.get("invoice")
    amount = flt(payload.get("amount"))
    status = payload.get("status") or "success"

    if not gateway_payment_id or not invoice:
        frappe.throw(_("gateway_payment_id and invoice are required"))

    # ---- idempotency: one gateway payment id -> exactly one Payment Entry
    existing_pe = frappe.db.get_value(
        "Payment Entry", {"reference_no": gateway_payment_id, "docstatus": 1}, "name",
        order_by="creation desc",
    )
    if existing_pe:
        return {
            "idempotent_replay": True,
            "payment_entry": existing_pe,
            "first_call_status": "Applied",
        }

    if not frappe.db.exists("Sales Invoice", invoice) or frappe.db.get_value(
        "Sales Invoice", invoice, "docstatus"
    ) != 1:
        _reject(payload, _("Invoice {0} does not exist or is not submitted").format(invoice))

    if status != "success":
        _reject(payload, _("Payment status {0} cannot be applied — only 'success' can").format(status))

    outstanding = flt(frappe.db.get_value("Sales Invoice", invoice, "outstanding_amount"))
    if abs(amount - outstanding) > INR_TOLERANCE:
        _reject(
            payload,
            _("Payment amount {0} does not match outstanding {1} for {2}").format(
                amount, outstanding, invoice
            ),
        )

    inv = frappe.get_doc("Sales Invoice", invoice)
    cash_account = frappe.db.get_value("Company", inv.company, "default_cash_account") or "Cash - MC"
    pe = frappe.get_doc(
        {
            "doctype": "Payment Entry",
            "payment_type": "Receive",
            "company": inv.company,
            "party_type": "Customer",
            "party": inv.customer,
            "paid_from": "Debtors - MC",
            "paid_to": cash_account,
            "paid_amount": amount,
            "received_amount": amount,
            "reference_no": gateway_payment_id,
            "reference_date": nowdate(),
            "references": [
                {"reference_doctype": "Sales Invoice", "reference_name": inv.name,
                 "allocated_amount": amount}
            ],
        }
    )
    pe.flags.ignore_permissions = True
    pe.insert()
    pe.submit()

    _log("Applied", payload, reference=pe.name, message=f"Payment applied to {inv.name}")
    frappe.db.commit()
    return {
        "idempotent_replay": False,
        "payment_entry": pe.name,
        "first_call_status": "Applied",
    }
