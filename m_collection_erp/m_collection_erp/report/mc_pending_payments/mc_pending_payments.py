# MC Pending Payments — outstanding submitted invoices with deterministic
# overdue-day computation from the due date.

import frappe
from frappe import _
from frappe.utils import date_diff, today


def execute(filters=None):
    filters = filters or {}
    rows = frappe.db.sql(
        """
        select name, customer, customer_name, posting_date, due_date,
               outstanding_amount, mc_credit_tag
        from `tabSales Invoice`
        where docstatus = 1 and outstanding_amount > 0
          and ifnull(is_return, 0) = 0
        order by due_date asc, name asc
        """,
        as_dict=True,
    )
    data = []
    t = today()
    for r in rows:
        days = date_diff(t, r.due_date) if r.due_date else 0
        data.append(
            {
                "invoice": r.name,
                "customer": r.customer,
                "customer_name": r.customer_name,
                "posting_date": r.posting_date,
                "due_date": r.due_date,
                "outstanding": r.outstanding_amount,
                "days_overdue": max(days, 0),
                "credit_tag": r.mc_credit_tag,
            }
        )
    columns = [
        {"label": _("Invoice"), "fieldname": "invoice", "fieldtype": "Link",
         "options": "Sales Invoice", "width": 180},
        {"label": _("Customer"), "fieldname": "customer", "fieldtype": "Link",
         "options": "Customer", "width": 180},
        {"label": _("Due Date"), "fieldname": "due_date", "fieldtype": "Date", "width": 110},
        {"label": _("Outstanding"), "fieldname": "outstanding", "fieldtype": "Currency", "width": 140},
        {"label": _("Days Overdue"), "fieldname": "days_overdue", "fieldtype": "Int", "width": 120},
    ]
    return columns, data


class mc_pending_payments:
    @staticmethod
    def execute(filters=None):
        return execute(filters)
