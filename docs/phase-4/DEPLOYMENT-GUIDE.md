# DEPLOYMENT GUIDE (M COLLECTION ERP — Phase 4)

## 1. Preconditions

- Phases 1–3 deployed and healthy (Flyway at V9, all suites green).
- PostgreSQL 17 reachable; backend built with JDK 25 (`mvn -f backend/pom.xml verify`); frontend built (`npm run build` in `frontend/`).
- No destructive schema changes: V10/V11 are purely additive.

## 2. Deploy steps

1. **Backup**: `pg_dump` the database (standard pre-migration backup).
2. **Deploy backend** (Docker image per `docker-compose.yml` / CI): on startup Flyway applies:
   - `V10__phase4_pos.sql` — 10 new tables + indexes (no existing table altered).
   - `V11__phase4_seed.sql` — 18 POS permissions, `CASHIER` + `STORE_MANAGER` roles + grants, `INV`/`SRET` document prefixes, default register `TILL-01` for WH01, one `pos_settings` row for company MC.
3. **Deploy frontend** — new POS routes ship behind permission checks; users see the new sidebar entries only with POS permissions.
4. **Smoke checks** (2 minutes, read-only): GET `/api/v1/pos/settings` (200), GET `/api/v1/pos/terminals` (contains TILL-01), GET `/api/v1/sales?size=1` (200 empty list), audit log shows no new rows.
5. **Configuration before first billing** (admin): review POS settings (GST off by default — enable only with valid registration; discount limit seeded at 10%; variance approval limit ₹200), then open a shift and run one end-to-end training sale; cancel it if it was training (stock reverses).

## 3. Rollback

- **Code**: redeploy the previous backend/frontend image. V10/V11 tables are ignored by the old code — no downgrade migration is required.
- **Database (only if necessary)**: forward-only convention; a manual rollback script may drop the 10 V10 tables and delete the V11 permission/role/terminal/setting rows. **Never during live trading** — `sales`/`sale_payments`/`cash_register_shifts` contain financial history. Recommended: restore the pre-deployment `pg_dump` instead (loses only post-deploy activity).
- Idempotency-key rows are shared infrastructure — do not truncate `idempotency_keys` during a rollback window (it also guards procurement postings).

## 4. Operational notes

- Cashier shift discipline: one OPEN shift per register (enforced); close shifts before day-end reports.
- UPI/card payments stay PENDING until verified — make payment verification part of the end-of-day checklist; reports distinguish collected vs outstanding.
- The portable-PostgreSQL toolchain under `.tools/` used in this environment is developer-only; production uses the Dockerized PostgreSQL per Phase 0.
