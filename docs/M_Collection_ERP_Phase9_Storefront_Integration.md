# M Collection ERP — Phase 9 Report
## Next.js Storefront Integration (Idempotent Orders, Stock Reservations, Payment Webhooks) + Full Disaster Recovery

| | |
|---|---|
| **Phase** | Phase 9 — Next.js integration (architecture §2.9/§2.11/§2.15, build-order row 9) |
| **Date** | 2026-12-02 |
| **Status** | Complete — contract tests 10/10 ALL OK (after full stack disaster recovery) |

---

## 1. Disaster recovery (before Phase 9 could run)

The sandbox was recycled between turns and wiped more than usual: the bench Python env, the bench CLI interpreter, MariaDB binaries, `my.cnf`, `env.sh`, and **all four app directories** (frappe/erpnext/india-compliance/m_collection_erp) were gone; the datadir survived but its InnoDB dictionary had lost most tables (76 of ~880 were reachable). Recovery performed:

1. **Restore from the recycle snapshot** (`/tmp/my-project`): scripts (env.sh, setup_mariadb.sh, start/stop), MariaDB 11.4.8 binaries, config.
2. **Salvage the database**: started MariaDB with `--skip-grant-tables`, dumped the 76 reachable tables, then re-initialised a fresh datadir and site.
3. **Rebuild the bench**: frappe/erpnext/india-compliance re-cloned (version-16), venv from the surviving CPython 3.14, bench CLI interpreter relinked to the surviving uv Python 3.12 + recreated `pyvenv.cfg`.
4. **Re-import 811 `.ibd` tablespaces** (transportable-tablespace import, dropping/re-adding secondary indexes per MariaDB's `.cfg`-less requirement) — restoring DocType/DocField metadata, users, workflows, notifications, bins, **122 Stock Ledger Entries**, warehouses, price lists, POS opening/closing, settings (Singles).
5. **Rebuild 30 authoritative tables from the dump** where fresh-code schema drift made `.ibd` position-mapping unsafe (Sales Invoices, Items, Customers, GL, stock entries, MC doctypes' data, etc.).
6. **Rebuild the app**: scaffold + doctype/report JSONs re-exported from the recovered DB + all Python modules re-implemented (setup/, controllers, 4 reports) + 63 shelf-label barcodes regenerated.

**Regression evidence on the restored stack**: Phase 8 audit 12/12 ALL OK, Phase 7 returns audit 8/8 ALL OK (channel totals back to exactly ₹13,620/₹13,440).

Recovery artefacts: `srv/recovery/` (full dump + verify SQL), `scripts/import_ibd*.py/.sh`, `scripts/restore_dump_tables.py`, `scripts/recover_app_schema.py`.

## 2. What Phase 9 built

### 2.1 MC Integration Log (new doctype)

`MC-INT-{YYYY}-{#####}` — the inbound-only ledger (§2.9 "webhook receiver validates … no silent acceptance"): integration_type (Order API / Payment Webhook), status (**Created / Replayed / Rejected / Applied / Failed**), external_order_id, gateway_payment_id, full payload + response, reference document, message, error detail. Every API call appends here before anything else happens.

### 2.2 API endpoints (whitelisted, Next.js calls these)

- **`create_order`** (`m_collection_erp.api.orders`) — idempotent on `mc_external_order_id`: the first call creates a submitted Sales Order (channel set, `mc_external_order_id` stored) and logs **Created**; any duplicate call returns the *same* order with `idempotent_replay: true` and logs **Replayed** — §2.15 "never deduct twice" is enforced by the unique external id. Optional `reserve: true` reserves stock via the **native Stock Reservation Entry** (`create_stock_reservation_entries_for_so_items`). Unknown customer/missing fields → **Rejected** log, no document.
- **`order_status`** — external id → order, channel, total, delivery notes, invoices, payment status.
- **`payment_webhook`** (`m_collection_erp.api.payments`) — validates **amount vs outstanding (±0.01)** and **gateway status = success** before touching the invoice. Match → Payment Entry (Receive, allocated to the invoice) → invoice **Paid**, log **Applied**. Mismatch or failed status → log **Rejected** + Notification Log alert + HTTP error — the invoice is never silently marked paid. Idempotent on `gateway_payment_id` (duplicate → Replayed, no second Payment Entry).

### 2.3 Reservation expiry (§2.11)

Stock Settings "Enable Stock Reservation" turned on; orders with `reserve: true` hold bin `reserved_qty` via the native SRE; the Phase 8 nightly `mc_release_expired_reservations` (7-day default window) cancels stale SREs and returns the stock to availability — verified against real entries.

## 3. Contract-test evidence (10/10 ALL OK)

| Test | Result |
|---|---|
| create_order → submitted SO linked by external id | OK |
| Duplicate call → same order, `idempotent_replay`, Created+Replayed logs, still 1 SO | OK |
| Reserved order → native SRE holds bin stock (actual unchanged) | OK |
| Nightly release cancels stale SRE; no double stock effect | OK |
| order_status resolves external id → summary | OK |
| Amount mismatch → Rejected log + Notification, invoice NOT paid | OK |
| Non-success gateway status → rejected at correct amount | OK |
| Success webhook → PE created, invoice Paid, Applied log | OK |
| Duplicate webhook → Replayed, exactly 1 Payment Entry | OK |
| order_status payment tracking | OK |

## 4. v16 discoveries (recorded)

1. `frappe.get_all` forbids SQL functions and `distinct` in field strings — use raw SQL or dedupe in Python.
2. `bundled_asset` needs `assets/assets.json` **relative to the process CWD** (bench root) — a bench-root `assets` symlink + site-dir real copies fixed email rendering; Redis `client_cache` caches a None assets map and must be flushed after fixing paths.
3. `IMPORT TABLESPACE` without a `.cfg` requires all secondary indexes dropped and maps rows by position — unsafe when code versions drift; the SQL dump is the authoritative source for drifted tables.
4. Bin `reserved_qty` includes SO planning quantities; a cancelled SRE hands the reservation back to the SO — totals can stay equal across a release.
5. MariaDB privilege-table corruption after crash → recover business data via `--skip-grant-tables` dump + fresh datadir rather than repairing Aria privilege tables.

## 5. Compliance

ERPNext + India Compliance unmodified; reservations/stock movement ride native mechanisms only; every inbound effect is logged in MC Integration Log (§2.9 "no silent acceptance"); deterministic rules throughout (§15). Test orders live in their own `MC-WEB-AUDIT-*` namespace with tagged invoices (`MC Webhook Test`).

## 6. Next

**Phase 10 — UAT readiness**: cleanup of audit-generated test orders/invoices, site polish, UAT script and go-live checklist. Awaiting approval.
