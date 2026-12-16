# CUSTOMER MANAGEMENT (M COLLECTION ERP — Phase 5)

## 1. The first customer master in the ERP

Phase 4 captured walk-in customer fields on the sale (audit P4-02); Phase 5 introduces the real B2B master (`customers`), verified absent in V1–V11. No duplicate module exists — POS sales and wholesale documents each reference their own data; a future unification (POS sale ↔ customer record) is a Phase 7+ decision.

## 2. Profile fields

Code (unique per company, case-insensitive), business name, contact person, mobile (validated), alternate mobile, email (validated), billing + shipping addresses, state (drives IGST), city, PIN code, GSTIN (unique where present — duplicate detection enforced at DB level), PAN, business type, **category**, salesperson, credit limit, credit period (days), credit status, payment terms, default price list, status, internal notes. Supporting-document upload is recorded as a gap (P5-K gap list) pending a retention policy.

## 3. Categories are configuration, not code

`customer_categories` seeded with Retail / Wholesale / Distributor / Dealer / Reseller / Corporate / Other Business; new categories are creatable at runtime (`POST /customer-categories`, CUSTOMER_CREATE). Categories drive category-scoped price-list assignment and reports.

## 4. Lifecycle rules

- Statuses: ACTIVE / INACTIVE / ON_HOLD / BLOCKED. Only ACTIVE customers can get quotations or orders; the check is server-side at quotation/order creation and again at confirmation.
- Status changes require CUSTOMER_BLOCK and are audited (before/after).
- Credit statuses: NOT_ENABLED (default) / ACTIVE / ON_HOLD / SUSPENDED / BLOCKED. Credit sales at order confirmation require ACTIVE unless a CREDIT_OVERRIDE_APPROVE exception is recorded. Enabling credit with a zero limit is rejected.
- Credit configuration changes (CREDIT_LIMIT_EDIT) always write an audit entry AND a `customer_credit_approvals` row (type LIMIT_CHANGE) — the finance trail.
- Salesperson changes append to `salesperson_assignments` history (open row closed, new row opened); `customers.salesperson_id` mirrors the current assignment.

## 5. Validation summary

Duplicate code → 409; duplicate GSTIN per company → 409 (DB unique partial index backs the service check); invalid mobile/email → 422; unknown category/salesperson → 422; negative credit limit → 422. Profile updates are audited with a before/after summary.
