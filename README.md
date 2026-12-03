# M Collection ERP — Custom App (`m_collection_erp`)

Frappe custom app for the **M Collection ERP** footwear retail system, built on a
stock ERPNext installation (official Frappe Bench process, stable release
branches only — the original environment ran **ERPNext / Frappe v16 with
india_compliance v16**).

## Ground rules (per project MASTER PROMPT)

- **No AI anywhere.** No AI, LLM, chatbot, ML or external AI services — every
  automation is deterministic: Python hooks, validation rules, workflows,
  scheduled jobs.
- **Native ERPNext UI preserved.** No re-design of themes or navigation; only
  custom fields, reports, print formats and shortcuts.
- **No core patches.** ERPNext/Frappe core is never modified.
- **Stable release branches only.**

## Modules

| Module | What it delivers |
|---|---|
| GST ON/OFF | Configurable IC tax templates, per-invoice snapshot (who/when/why), Bill of Supply vs Tax Invoice, legality gates (registered company + non-exempt HSN = rejected), return-mode matching |
| Named SKU system | Brand–Model–Edition–Quality–Colour–Sole–Ankle–UK size hierarchy, configurable abbreviations (`MC Naming Code`), one variant per combination (`MC Shoe Series` → template, `MC Footwear Intake` → variant), half sizes (`UK08.5`), authorized SKU override with reason + audit |
| Mobile scanner | `/app/mc-scanner` — rear-camera QR/barcode scanning with torch + duplicate-scan guard, results rendered inside the ERP (codes carry internal IDs only, never URLs), manual search fallback |
| QR & labels | Variant QR (content = internal variant ID only) + Code128 barcode PNGs, `MC Product Label` / `MC Box Label` / `MC Shelf Label` print formats |
| Shelf locations | `MC Shelf Row` SH01-R01…SH60-R04 (240 rows, optional bin), ledger-derived row stock, row-tagged transfers, movement history, row/shelf mismatch gate |
| Stock ↔ POS | Scanner → locate → POS billing → native v16 flow (POS submit reserves; consolidated Sales Invoice posts stock exactly once) |
| Returns | `MC Return Approval` workflow (5 states), Returns Holding inspection gate, resellable/damaged routing, refund Payment Entry |
| Automation | 5 scheduled jobs (reservation expiry, low stock, COD mismatch, daily channel digest, payment reminders), `MC Stock Write-off Approval` with the Damaged Goods write-off gate |
| Phase 9 API | `api/orders.py` (idempotent orders keyed by `external_order_id`, optional native stock reservations) + `api/payments.py` (idempotent webhook → exactly one Payment Entry) + `api/scanner.py` |

## Layout

```
m_collection_erp/
├── m_collection_erp/            # app package
│   ├── setup/                   # naming, shelf_rows, gst_control, pos, returns,
│   │                            # automation, customers, inventory, sales_channel,
│   │                            # demo_data, before_install_check
│   ├── api/                     # orders, payments, scanner (whitelisted)
│   ├── fixtures/                # custom_field.json (35 mc_ fields)
│   └── m_collection_erp/        # "M Collection ERP" module
│       ├── doctype/             # 10 DocTypes (JSON recovered from the DB)
│       ├── report/              # 4 Script Reports
│       ├── page/mc_scanner/     # scanner desk page (JS + JSON)
│       └── print_format/        # MC Product Label, MC Box Label
```

## Install (once a bench is provisioned)

```bash
bench get-app erpnext https://github.com/frappe/erpnext --branch version-16
bench get-app m_collection_erp https://github.com/mohitpr430-tech/M-Collection-Erp.git
bench --site <site> install-app m_collection_erp   # demo_data seeds automatically
```

Python deps for the site env: `qrcode`, `python-barcode` (labels); the scanner
JS (`html5-qrcode@2.3.8`) is vendored at `public/js/html5-qrcode.min.js` —
no runtime CDN and no external redirects.

## Also in this repo

- `docs/` — phase reports (add-on modules, Phase 9 storefront integration,
  Phase 10 UAT readiness, UAT & go-live)
- `tools/audit/` — machine-verified audit suites that pin module contracts;
  see `tools/audit/README.md`

## Recovery provenance (important)

The sandbox running this project was recycled repeatedly and the original app
source tree was lost with it. The app was **reconstructed** from:

1. the authoritative 822-table database dump (`srv/recovery/full_dump_v3.sql`)
   — every DocType JSON, the 35 `mc_*` custom fields, print formats, page,
   workflows and seed rows are **byte-level recovered from the DB**, not
   re-invented;
2. the machine-verified audit suites (Phase 6 POS, Phase 7 returns, Phase 8
   reports 12/12, Phase 9 integrations 10/10, add-on suite 22/22) which pin
   the exact function contracts, field names and behaviours.

Status of the reconstruction is tracked in the repo README and the Phase
reports. Audit re-verification on a restored bench is the outstanding step.
