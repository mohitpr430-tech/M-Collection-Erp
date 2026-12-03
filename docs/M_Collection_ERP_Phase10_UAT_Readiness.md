# M Collection ERP — Phase 10 Report
## UAT Readiness (cleanup, rebuild-after-recycle, smoke verification, UAT script)

| | |
|---|---|
| **Phase** | Phase 10 — UAT readiness (final phase of the build order) |
| **Date** | 2026-12-02 |
| **Status** | Complete — cleanup done, smoke green, UAT script delivered |
| **Commits** | Phase 9 `9dd9410` → add-ons `cf0c660` → **Phase 10 `74b838a`** (app repo; re-verified after the third sandbox recycle) |

---

## 1. Third recycle — recovery before Phase 10

The sandbox wiped the environment a third time (bench env, MariaDB binaries, CPython, all app code + its git history). Recovery, now a rehearsed drill:

1. Binaries/scripts/CPython restored from the recycle snapshot.
2. The **832-table datadir survived intact** — no dump import needed; a fresh full dump (`srv/recovery/full_dump_v3.sql`, 20.2 MB) secured immediately as the newest recovery point.
3. frappe/erpnext/india-compliance re-cloned (version-16); venv rebuilt; bench-cli relinked.
4. The app re-written in full: **all 10 DocType JSONs re-exported straight from the surviving database** (zero hand-reconstruction of schemas this time), all Python modules re-implemented, 63 shelf labels + 240 row labels regenerated, html5-qrcode vendored.
5. **All five audits re-run green**: add-ons 22/22, POS ALL OK, returns 8/8, reports 12/12, integrations 10/10.

## 2. UAT cleanup (what was removed / kept)

**Removed** (all cancel-first, verified zero afterwards):
- "MC Audit Till 1" profile + its opening/closing entries and POS invoices
- `GW-AUDIT-*` payment entries + their webhook-test invoice
- `MC-WEB-AUDIT-*` storefront test orders (+ their stock reservation entries)
- `MC GST Audit%` invoices
- all test rows from MC Integration Log (now empty — clean slate for UAT)

**Kept** (demo dataset):
- 3 demo templates + 36 variants; the **Jordan Fragment showcase** (series NK-JR-FRG, IND + VNM UK 8 + VNM UK 8.5 with their stock, rows and POS sale)
- credit-seed invoices (exactly one Overdue + one Current after de-duplication)
- 20 return requests + 18 write-off requests (workflow demos)
- naming codes (10), shelf rows (240), print formats (3), label assets, GST settings, workflows, notifications, reorder config
- historical sales (16 submitted invoices), shipments, POS history on the shop till

## 3. Post-cleanup smoke (all green)

- `scan_product('NK-JR-FRG-IND-BLK-RED-HI-UK08')` → quality INDIAN, 5 available, 2 locations, ₹3500
- `scan_shelf('SH01')` → 4 rows, 3 items; manual search "Jordan" → 4 hits
- Channel Sales 2 channels ₹42,225 · Velocity 8 rows · Pending Payments 6 · COD Matched/Pending
- Scheduler handlers fire (low-stock alert 1, reminders 6)
- Till reopened: POS-OPE-2026-00022 with ₹50,000 cash

## 4. Deliverables

- **UAT script + go-live checklist**: [M_Collection_ERP_UAT_and_GoLive.md](M_Collection_ERP_UAT_and_GoLive.md) — daily retail flow, scanner scenarios, GST ON/OFF cases, storefront API contract, automation and report checks, plus the 10-point go-live checklist (HTTPS for camera, real SMTP, real GSTIN/templates, naming-code review, shelf walk-through, users/roles, opening stock, backups).
- **Cleanup script**: `scripts/uat_cleanup.py` (re-runnable, cancel-first, logged).
- **Recovery**: `srv/recovery/full_dump_v3.sql` (authoritative), plus v2 retained.
- **Evidence JSONs** (all ALL OK): `download/mc_addons_audit.json`, `mc_pos_audit.json`, `mc_returns_audit.json`, `mc_reports_audit.json`, `mc_integrations_audit.json`.

## 5. Build order — final state

| Phase | Scope | State |
|---|---|---|
| 1–4 | Environment, native ERPNext, inventory, catalogue | ✅ |
| 5–6 | Customers/resellers, POS + GST | ✅ |
| 7 | Returns, couriers, COD | ✅ |
| 8 | Reports + automation | ✅ |
| 9 | Storefront integration (idempotent orders, reservations, webhooks) | ✅ |
| Add-ons | Naming/SKU + Quality, scanner, QR labels, shelf rows, GST ON/OFF | ✅ |
| **10** | **UAT readiness** | ✅ this phase |

The system is ready for User Acceptance Testing on real devices. After UAT sign-off and the go-live checklist, the same app deploys to the production host unchanged.
