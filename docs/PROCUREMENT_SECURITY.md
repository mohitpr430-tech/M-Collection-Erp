# PROCUREMENT SECURITY (M COLLECTION ERP — Phase 3)

## 1. Threat posture

Procurement handles the company's cost data, supplier PII and the two operations that move money-equivalent value (GRN posting, return posting). Security rests on the same platform as Phase 1/2: Argon2id passwords, opaque session tokens (SHA-256-hashed server-side, 12 h TTL), per-request permission reload from the DB (no stale caches), stateless JWT-free sessions, CSRF-safe by design (token header), and a global correlation id for traceability.

## 2. Authorization matrix (server-enforced)

23 new permissions seeded in V9 and enforced **twice** on every mutation: `@PreAuthorize` at the controller and `SecurityUtils.requirePermission` for engine-level checks (e.g. capacity override). Frontend gating (`RequirePermission`, `hasPermission`) is cosmetic only — never relied upon.

| Domain | View | Operate | Approve/post |
|---|---|---|---|
| Suppliers | SUPPLIER_VIEW | SUPPLIER_CREATE / EDIT / BLOCK | — |
| Requisitions + POs | PURCHASE_VIEW | PURCHASE_CREATE / EDIT / SUBMIT / CANCEL | PURCHASE_APPROVE |
| GRN | GRN_VIEW | GRN_CREATE / INSPECT | **GRN_POST** |
| Landed cost | LANDED_COST_VIEW | LANDED_COST_CREATE | LANDED_COST_APPROVE |
| Returns | PURCHASE_RETURN_VIEW | PURCHASE_RETURN_CREATE | PURCHASE_RETURN_APPROVE / POST |
| Payable/costing | SUPPLIER_BALANCE_VIEW / PURCHASE_COST_VIEW | SUPPLIER_EDIT (invoice refs) | — |

Role grants follow least privilege: WAREHOUSE_USER can receive and inspect but **cannot post GRNs** (manager/INVENTORY_MANAGER posts); FINANCE_USER owns landed-cost approval, costing reads and supplier balances but has no stock-posting rights; READ_ONLY_USER/SALES_USER get views only. The integration suite asserts the matrix with real accounts (403s on every denied path, 401 unauthenticated).

## 3. Data protection

- **Cost data** (PO prices, WAC, valuation) requires PURCHASE_COST_VIEW — warehouse staff cannot see margins. The seeded public QR lookup policy (Phase 2) never exposes cost or supplier data.
- **Supplier PII** (contacts, tax ids, documents) behind SUPPLIER_VIEW/EDIT; document streaming is authenticated (`/suppliers/documents/{id}/raw`) and storage keys are server-generated UUIDs with path-traversal guards in `LocalStorageService`.
- **Tax-id validation** is jurisdiction-aware; foreign suppliers' own tax ids are stored but never validated against Indian formats (no discriminatory blocking).
- No passwords/tokens/credentials are ever written to audit records (AuditService serializes explicit details maps only).

## 4. Integrity controls

- **Idempotency**: every posting endpoint claims `(scope, key)` — duplicate submissions → 409 before any write.
- **Immutable records**: `stock_ledger`, `variant_cost_history`, `supplier_balance_transactions` are append-only (DB triggers raise on UPDATE/DELETE — verified by the IT suite).
- **State machines**: approved POs uneditable; posted GRNs/returns immutable; over-receipt rejected under row locks; negative inventory and negative valuation impossible.
- **Tenant isolation**: every query binds `company_id`; cross-company UUID lookups return 404, not foreign data.
- **Optimistic locking** on user-editable masters → 409 instead of lost updates.

## 5. Audit coverage

Every workflow transition writes `audit_logs` with actor, timestamp, action, entity, correlation id and details: SUPPLIER_CREATED/UPDATED/STATUS_CHANGED/ARCHIVED, REQUISITION_*, PO_CREATED/SUBMITTED/APPROVED/REJECTED/SENT_TO_SUPPLIER/ON_HOLD/RESUMED/CANCELLED/CLOSED, PO_GOODS_RECEIVED, GRN_CREATED/INSPECTED/POSTED, LANDED_COST_CREATED/ALLOCATED/POSTED, PURCHASE_RETURN_CREATED/APPROVED/POSTED, SUPPLIER_INVOICE_RECORDED/VOIDED, SUPPLIER_DOCUMENT_*, STOCK_POSTED (from the engine), CAPACITY_OVERRIDE. The IT suite asserts ≥10 distinct procurement actions exist after the flow.

## 6. Input validation

Jakarta Bean Validation on request DTOs (422 + fieldIssues), enum whitelists in services (statuses, reasons, charge types, methods), positive-quantity checks with ≤2 dp, amount range checks (discount/tax 0–100, credit limit ≥ 0, charge > 0), upload size/MIME/extension guards, and UUID-typed path variables. All SQL is parameterized (JPA/JdbcTemplate) — no string concatenation of user input.
