# SUPPLIER MANAGEMENT (M COLLECTION ERP — Phase 3)

## 1. Purpose

Supplier master for a footwear & apparel importer/retailer operating across Chinese manufacturing hubs and the domestic Indian wholesale market. One legal entity (M Collection), primary currency INR, timezone Asia/Kolkata.

## 2. Registration & master data

Auto-generated supplier code `MC-SUP-#####` (atomic sequence). Required: name, type (MANUFACTURER / WHOLESALER / DISTRIBUTOR / IMPORTER), origin (CHINA / INDIA / OTHER), country. Optional: contact person, mobile, WhatsApp, email, address/city/state, GSTIN, PAN, payment terms, credit limit, opening balance, notes.

**Tax-id policy** — Indian formats (`GSTIN` 15-char, `PAN` 10-char) are validated **only when `country = INDIA`**; Chinese and other foreign suppliers may carry their own tax ids without Indian format validation. The DB deliberately does not enforce tax-id shape (V8 `ck_supplier_gstin_country` is a no-op guard); validation lives in `SupplierService.validateTaxIds` so foreign suppliers are never blocked.

**Duplicates**: name uniqueness per company (case-insensitive, 409 on conflict); codes are system-generated so duplicates are impossible.

**Opening balance**: a non-zero opening balance writes a signed `OPENING_BALANCE` row into the append-only supplier balance ledger (`supplier_balance_transactions`), so outstanding = opening + Σ movements + invoice refs always reconciles.

## 3. Status model

| Status | Meaning | Effects |
|---|---|---|
| `ACTIVE` | Normal trading | POs allowed |
| `INACTIVE` | Temporarily paused / archived (`archived_at` set) | POs blocked in UI, creation rejected when archived supplier chosen |
| `BLOCKED` | Compliance/quality hold — requires a reason, audited | PO creation rejected server-side (422) even for approved drafts; visible in directory |

Archiving is soft (`archived_at`) and refused while the supplier has open purchase documents (non-terminal POs or in-flight returns). Blocking requires `SUPPLIER_BLOCK`; unblocking is audited with the actor.

## 4. 360° profile (all values from real transactions — no derived counters)

`GET /suppliers/{id}` returns master + contacts + addresses. The profile screen shows:

- **Contacts / addresses** — multiple records, primary/default flags.
- **Purchase history** (`GET /suppliers/{id}/history`) — a unified timeline of PURCHASE_ORDER, GRN, PURCHASE_RETURN, CREDIT_NOTE and INVOICE rows with dates, status and amounts, served from the live tables (UNION query, paginated).
- **Outstanding** (`GET /suppliers/{id}/outstanding`, `SUPPLIER_BALANCE_VIEW` permission) — opening balance + Σ signed balance transactions + open invoice references with per-invoice remaining amounts.
- **Documents** — GST certificates, agreements, bank details etc. uploaded via `POST /suppliers/{id}/documents` (multipart, ≤10 MB, executables rejected, SHA-256 recorded, stored via `StorageService`, streamed back authenticated).

## 5. Permissions

| Action | Permission |
|---|---|
| View directory/profile/history | `SUPPLIER_VIEW` |
| Register / edit / archive | `SUPPLIER_CREATE` / `SUPPLIER_EDIT` |
| Block / unblock | `SUPPLIER_BLOCK` |
| View outstanding + invoices + balance ledger | `SUPPLIER_BALANCE_VIEW` |

Role grants (V9): ADMINISTRATOR + SUPER_ADMIN everything; FINANCE_USER views/edits suppliers and balances; WAREHOUSE_USER and others read-only.

## 6. Audit trail

`SUPPLIER_CREATED`, `SUPPLIER_UPDATED`, `SUPPLIER_STATUS_CHANGED` (from→to + reason), `SUPPLIER_ARCHIVED`, `SUPPLIER_DOCUMENT_UPLOADED/DELETED` — actor, timestamp, correlation id, details JSON.
