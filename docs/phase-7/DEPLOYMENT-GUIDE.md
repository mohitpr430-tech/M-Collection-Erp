# DEPLOYMENT GUIDE (Phase 7 — Finance & Accounting)

## 1. Prerequisites (unchanged from earlier phases)

- PostgreSQL 17, JDK 25, Spring Boot 4.1.3 (repo pin), Flyway migrations applied automatically at boot.
- Phase 1–6 migrations (V1–V16) must be present; Phase 7 adds **V17 (schema)** and **V18 (seed)**.

## 2. Migration notes

- V17 is **additive only** — new tables, no destructive changes to Phase 1–6 schema. The `general_ledger_entries` table carries a database trigger (`gl_immutable`) that rejects every UPDATE/DELETE; this is intentional and must never be dropped.
- V18 seeds: 15 ACCOUNTING permissions, ACCOUNTANT + FINANCE_VIEWER roles (plus grants to SUPER_ADMIN/ADMINISTRATOR and FINANCE_MANAGER), the default chart of accounts, `finance_settings` (FY start April 1, Indian FY; default account bindings), accounting source-mapping defaults, and voucher numbering series JV/PV/RV/CV/OB/EX/DEP in `companies.doc_numbering`.
- Rollback: revert the release and `DROP` the V17 tables (they are self-contained); no posted financial history exists before go-live data entry.

## 3. Go-live checklist

1. **Finance settings** — verify `GET /accounting/settings` (defaults seeded); adjust FY start month/day if the entity's financial year differs; remap default accounts to match the CA-approved chart if needed.
2. **Chart of accounts** — extend the seeded chart via `POST /accounting/accounts` (parent must be a group). System-critical accounts cannot be deactivated.
3. **Opening balances** — post an OB voucher (Dr assets / Cr liabilities + capital) via the journals flow. Drafts do not affect balances until posted.
4. **Cash/bank accounts** — create the physical cash counter and each bank account (`POST /accounting/bank-accounts`); only masked numbers are stored.
5. **Users** — assign the ACCOUNTANT role to finance staff; FINANCE_VIEWER for read-only (auditors). Period reopening is deliberately NOT an accountant permission.
6. **Event pipeline** — the outbox poller drains every 15 s; `POST /accounting/events/process` is available for deterministic checks. DEAD_LETTER events require an operator fix + requeue.

## 4. Operational notes

- **Separation of duties**: voucher creator ≠ approver (enforced); accountant cannot reopen periods; expense creator ≠ approver.
- **Immutability**: posted vouchers and GL rows cannot be edited or deleted — corrections are reversal vouchers with a mandatory audited reason.
- **Bank statements** never create accounting entries; they are matched against the existing bank GL ledger.
- **Backups**: standard PostgreSQL backups now also carry the immutable GL — financial history is append-only from go-live.
- **Monitoring**: `GET /accounting/events/stats` (pending/failed/dead-letter), `GET /accounting/events` (recent), dashboard endpoint for balances. Alert on `DEAD_LETTER` count > 0.

## 5. Phase 8 readiness

Output/Input GST accounts (2041–2043 / 1071–1073) are seeded as placeholders; tax amounts already flow to separate voucher lines from preserved source breakdowns. The Phase 8 tax engine only needs to remap/extend these accounts — no schema changes expected.
