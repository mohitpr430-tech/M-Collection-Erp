# PRICE LIST RULES (M COLLECTION ERP — Phase 5)

## 1. Structure

- `wholesale_price_lists`: code (unique), name, type (RETAIL/WHOLESALE/DISTRIBUTOR/DEALER/SPECIAL/PROMOTIONAL — the type is a label; resolution is driven by assignment + priority, not type), priority, **effective window** (from / optional to), `is_default` (one per company), status.
- `wholesale_price_list_items`: variant + `min_qty` tier + **fixed_price XOR discount_percent** (CHECK enforces exactly one pricing mechanism per row; discount applies to the variant master selling price). Tiers per variant are allowed (qty breaks).
- `wholesale_price_list_assignments`: scope CUSTOMER (customer_id) or CATEGORY (category_id).

## 2. Resolution algorithm (`CreditMath.resolvePrice`, pure + unit-tested)

For a given (variant, qty, customer):
1. Gather candidates from **customer-assigned** lists, then **category-assigned** lists, then the company **default** list — each list only if ACTIVE and `effective_from ≤ today ≤ effective_to` (Asia/Kolkata), priority ordering within scopes.
2. Keep candidates whose `min_qty ≤ qty`; pick the **highest qualifying min_qty** (caller's order breaks ties — customer scope precedes category scope, so a customer-specific price at the same tier wins, per brief rule 1).
3. Price = fixed_price, or master × (1 − discount%). Clamped at zero — never negative.
4. No qualifying candidate → **master selling-price fallback** with source `MASTER` (brief rule 4; never silently substituted — the source is stored).

## 3. Storage and history

- Every order/quotation line stores `unit_price` + `price_source` (list code / `MASTER` / `MANUAL_OVERRIDE`) at write time — later list changes never alter documents (brief rule 6).
- Manual overrides require **PRICE_OVERRIDE** and are flagged `price_overridden` on the line plus an audit trail; without the permission the request is rejected 422 (brief rules 7/5).
- Price list/assignment/item mutations require PRICE_LIST_CREATE/EDIT and are audited.

## 4. Example (illustrative only — not seeded production data)

Master ₹1,499; Wholesale list: min 1 → 10% off (₹1,349.10), min 10 → fixed ₹1,150; Distributor list: min 50 → fixed ₹1,050; a SPECIAL list assigned to one customer at min 1 → ₹1,000. A C2 order of qty 25 with only the wholesale list assigned pays ₹1,150; qty 5 pays ₹1,349.10; a customer with no assignment (no default list active) pays the master price with source MASTER.

## 5. Effective dates

Future-dated lists are invisible to resolution (verified by test); expired lists drop out the same way. Editing windows is an audited PRICE_LIST_EDIT action. The `is_default` flag is exclusive — assigning a new default clears the previous one.
