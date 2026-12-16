# DEPLOYMENT GUIDE (M COLLECTION ERP — Phase 5)

## 1. Preconditions

- Phases 1–4 deployed and healthy (Flyway at V11); backup taken (`pg_dump`).
- Backend `mvn -f backend/pom.xml verify` green on JDK 25; frontend `npm run build` green.
- V12/V13 are purely additive.

## 2. Deploy steps

1. **Backup** the database.
2. **Deploy backend** — Flyway applies on startup:
   - `V12__phase5_wholesale.sql` — 19 additive tables (customers, price lists, quotations, orders, fulfillments, invoices, receipts, allocations, returns, credit notes, approvals, assignments).
   - `V13__phase5_seed.sql` — 26 WHOLESALE permissions; SALESPERSON, WHOLESALE_MANAGER, COLLECTION_STAFF, FINANCE_MANAGER roles + grants; 7 default customer categories; doc prefixes QUO/SO/FUL/RCP/CNT (wholesale invoices reuse the unified INV series).
3. **Deploy frontend** — new `/wholesale/*` routes appear only for users with WHOLESALE_ACCESS-derived permissions.
4. **Configuration before trading** (admin/finance):
   - Grant the four wholesale roles to staff (Users admin).
   - Set up price lists (at least one default WHOLESALE list) and assign to customers/categories.
   - Configure customer credit (limit, period, credit_status=ACTIVE) per customer; confirm the credit-exception authority list (FINANCE_MANAGER / ADMINISTRATOR).
5. **Smoke checks** (read-only): GET `/customers` (200, empty), GET `/wholesale/price-lists` (200), GET `/reports/receivables/aging` (200, empty), GET `/customers/{id}/credit` after creating a test customer.
6. **Pilot**: create one real customer, one quotation → accept → convert → confirm → reserve → fulfill → invoice → record a collection → allocate. Cancel nothing; keep the paper trail.

## 3. Rollback

- **Code**: redeploy previous images; V12/V13 tables are ignored by old code.
- **Database (only if necessary and NEVER during live trading)**: drop the 19 V12 tables and delete the V13 permission/role/category/prefix rows. Prefer the pre-deployment `pg_dump` restore. `idempotency_keys` and `doc_sequences` are shared with Phases 1–4 — do not truncate them.

## 4. Environment notes (validated in this phase)

- PostgreSQL must be a relocatable build (Zonky embedded binaries 17.12 in CI/this sandbox; standard Docker image in production). Debian `.deb` postgres binaries hard-code `/usr/share/postgresql/17` and **cannot run from user space** — recorded for future toolchain work.
- Maven Central rate limits (HTTP 429) can stall fresh builds; CI should pre-warm the dependency cache. Production deploys use prebuilt Docker images and are unaffected.

## 5. Operational notes

- Credit exceptions are finance-authority events — review `customer_credit_approvals` weekly.
- End-of-day: verify pending receipts (bank transfers), allocate, then run the aging report; overdue customers block new credit automatically.
- Reservations expire after 14 days (Phase 2 policy, source WHOLESALE); `releaseExpired` handles rollovers; fulfillment consumes them atomically.
