# DEPLOYMENT GUIDE — M COLLECTION ERP (Phase 1)

## Environments & configuration

All secrets via environment variables — never committed. Backend config (`application.yml` defaults + env overrides):

| Variable | Meaning | Staging example |
| --- | --- | --- |
| `MC_DB_URL` / `MC_DB_USER` / `MC_DB_PASS` | PostgreSQL connection | `jdbc:postgresql://db:5432/mcollection_erp` |
| `MC_PORT` | HTTP port | `8080` |
| `MC_MEDIA_DIR` | media storage root (Volume!) | `/data/media` |
| `MC_CORS_ORIGINS` | allowed browser origins | `https://erp.mcollection.in` |
| `MC_INITIAL_ADMIN_EMAIL` / `MC_INITIAL_ADMIN_PASSWORD` | first-run bootstrap (only when `users` is empty) | set explicitly in staging |
| `MC_MAX_UPLOAD_MB` | multipart ceiling | `10` |
| `JAVA_OPTS` | JVM flags | `-XX:MaxRAMPercentage=70 -XX:+UseZGC` |

Frontend (nginx image) proxies `/api` and `/actuator` to the backend — same-origin, no CORS exposure in production.

## Docker Compose (staging shape)

```bash
docker compose up -d --build     # postgres:17-alpine + backend + frontend(nginx)
docker compose logs -f backend   # watch Flyway migrate V1→V5, then BOOTSTRAP line
```

Health: `GET /actuator/health` (liveness/readiness probes enabled). Flyway validates on migrate; Hibernate `ddl-auto: none` — the DB owns the schema.

## Cloud deployment checklist

1. Managed PostgreSQL 17 (or container) with **automated backups** (below) and private network.
2. TLS terminates at the load balancer/proxy; forward `X-Forwarded-For` (used for audit IP + rate limiting).
3. Set `MC_CORS_ORIGINS` to the exact public origin; sessions are `Authorization: Bearer` (no cookies ⇒ no CSRF surface; HTTPS mandatory).
4. Run ≥2 backend replicas — sessions live in PostgreSQL, any replica can serve any request. (In-memory rate limiter becomes per-replica; swap for Redis when scaling — seam documented in ARCHITECTURE §7.)
5. Media volume is shared/persistent (`MC_MEDIA_DIR`); for multi-AZ use the `StorageService` S3 backend (planned seam).
6. First boot: create the Super Admin with an explicit `MC_INITIAL_ADMIN_PASSWORD`, then change it at first login (enforced via `must_change_password`).

## Database backup & recovery (readiness documented + mounted)

- **Backup:** nightly `pg_dump --format=custom` (compose mounts `./db/backups:/backups`): `docker compose exec postgres pg_dump -U erp -Fc mcollection_erp > backups/erp-$(date +%F).dump`; plus volume snapshots for PITR on managed PG. Keep 30 daily + 12 monthly; copy off-site.
- **Restore drill:** `pg_restore -U erp -d mcollection_erp_restore backups/erp-YYYY-MM-DD.dump`, boot a test backend against it, run `scripts/smoke_test.sh` (it verifies login → catalog → import → audit). Media restore: re-sync the media volume from object-storage backup.
- **RPO/RTO target:** RPO ≤ 24 h (nightly dump; tighten with WAL archiving), RTO ≤ 1 h (restore + compose up).
- Audit logs are append-only in app **and** DB trigger; restores preserve them.

## CI/CD

`.github/workflows/ci.yml`: backend `mvn verify` (unit + Testcontainers-PostgreSQL integration tests), frontend build + Vitest, Docker image builds. Extend with staging deploy (push images, `docker compose up -d`) once a host is chosen.

## Operational notes

- Logs: correlation ID on every line and response header — quote it in support.
- OpenAPI: `/api/v1/api-docs` (UI `/api-docs`) — keep internal; do not expose publicly.
- Known limitation: password-reset delivery is log-based in Phase 1 (see KNOWN_ISSUES) — configure SMTP before go-live with real users.

---

# Phase 2 operational additions (Warehouse & Inventory)

## New settings an administrator must review at bring-up
- `barcode_public_lookup` — public QR visibility policy (`showLocation` defaults **off**; enabling exposes warehouse/rack/shelf to anyone with the label — documented trade-off).
- `inventory_defaults` — `defaultShelvesPerRack` (4), `reservationExpiryDays` (14), `adjustmentSelfApprovalPolicy` (BLOCK).
- `companies.doc_numbering` — prefixes/padding for `MC-MV-/OS-/ADJ-/CNT-` document numbers.

## Scheduled housekeeping (cron suggestions)
- `POST /api/v1/…` none required; run monthly as ops SQL:
  - `DELETE FROM barcode_lookup_access_logs WHERE created_at < now() - interval '90 days';`
  - `DELETE FROM idempotency_keys WHERE expires_at < now();`
- Optionally call reservation expiry (`releaseExpired` runs inside reserve/release flows; a nightly sweep is a Phase 3 nicety).

## Backup / recovery additions
- `stock_ledger` is append-only (DB trigger) and is the authoritative history — restores preserve it; `stock_balances` can be **rebuilt** from the ledger if ever needed (reconcile endpoint verifies equality).
- Flyway V6/V7 must run before app boot when restoring into a fresh database (same procedure as Phase 1).

## Capacity & concurrency notes
- Shelf occupancy is computed from balances × packaging rules; the posting engine locks the destination shelf row for capacity-checked operations — no overfill under concurrency (integration-tested).
