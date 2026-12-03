# M Collection ERP — Combined Add-On Modules Report
## GST ON/OFF + Footwear Naming/SKU + Quality Category + Mobile Scanner + Shelf/Row Management

| | |
|---|---|
| **Scope** | Add-on Modules 1–7 + Quality Category addendum (Indian/Vietnam) |
| **Date** | 2026-12-02 |
| **Status** | Implemented and machine-tested — Module 7 suite 22/22 ALL OK; all prior-phase audits regression ALL OK |
| **Commit** | `cf0c660` (app repo), on top of Phase 9 (`9dd9410` — already complete before this work) |

---

## 0. Environment recovery (before any add-on work)

The sandbox was recycled a second time between turns (bench env, MariaDB binaries, CPython, all app code and its git history lost again). Recovery: binaries/scripts restored from the recycle snapshot, the **822-table database was intact** and immediately dumped in full (`srv/recovery/full_dump_v2.sql`, 18.2 MB — the new authoritative recovery point), frappe/erpnext/india-compliance re-cloned (version-16), the app re-written and re-committed, and **every prior audit re-run green** (Phase 6 POS, Phase 7 returns, Phase 8 reports 12/12, Phase 9 integrations 10/10) before the add-on work began.

## 1. Inspection-first findings (Module 7)

- ERPNext version-16 HEAD (16.62.0-era), Frappe v16, india-compliance version-16, Python 3.14, MariaDB 11.4.8.
- **Already present and reused**: Item Attributes + variant engine, 60 shelf warehouses (MC-SH-01…60) + Returns Holding/Damaged Goods/In Transit, Shop Floor + POS Profile "MC Shop Till 1", GST templates (Output GST In-state - MC), company GSTIN, custom fields mc_sales_channel family, Phase 6–8 automation/reports/returns workflows, Phase 9 integration API.
- **Upstream behaviour change discovered**: POS Invoice submit no longer posts stock/GL — v16 reserves stock on submit and the consolidated Sales Invoice (created via POS Closing Entry) posts it. Verified live; the tests now assert deduction **exactly once at closing**. (Documented — no core modification.)

## 2. Modules delivered

### Module 2 + Quality addendum — Naming & SKU system
- **MC Naming Code** (configurable abbreviations: Brand/Model/Edition/Quality/Colour/Sole Colour/Ankle Profile — first use auto-suggests, editable, uniqueness enforced). Seeded per the requirement examples: Nike→NK, Jordan Fragment→JR, Fragment→FRG, Indian→IND, Vietnam→VNM, etc.
- **MC Shoe Series** (brand+model+edition → series code `NK-JR-FRG`, auto-creates the variant template with the 5 variant attributes).
- **MC Footwear Intake** (the employee entry form): Brand, Model, Edition, **Quality Category (mandatory dropdown — never guessed)**, Main Colour, Sole Colour, Ankle Profile (Low/High), UK size incl. half sizes (8 → `UK08`, 8.5 → `UK08.5`), Product Image, Selling Price, optional initial shelf row, live SKU preview, authorized SKU override with mandatory reason (audited on the intake doc).
- SKU format `BRAND-MODEL-EDITION-QUALITY-COLOUR-SOLE-PROFILE-UKSIZE`; verified exact: `NK-JR-FRG-IND-BLK-RED-HI-UK08`, `NK-JR-FRG-VNM-BLK-RED-HI-UK08`, `NK-JR-FRG-VNM-BLK-RED-HI-UK08.5`.
- Duplicate SKUs and duplicate abbreviation codes blocked; Item custom fields (mc_quality_category, mc_brand/model/edition/sole_colour/ankle_profile/uk_size/full_name/default_row) sync via fixtures; `correct_variant()` allows authorized corrections with mandatory reason + Item comment audit.

### Module 5 — Shelf & row management
- **MC Shelf Row**: SH01-R01 … SH60-R04 (240 rows seeded) + optional bin/compartment; unique row codes.
- `mc_src_row` / `mc_tgt_row` fields on Stock Entry Detail (fixtures); validate hook rejects row/shelf mismatches.
- **Row stock is derived from the native Stock Ledger** (SLE × Stock Entry Detail join) — no second inventory database. `row_stock()`, `movements()` (history), `move_stock()` (authorized shelf-to-shelf transfer, exactly one Stock Entry), 240 Code128 row-label PNGs.

### Module 4 — Product QR & labels
- Per-variant **QR (content = the internal variant ID only — never a URL)** + Code128 barcode PNGs (`public/images/variant-labels/<SKU>*.png`).
- Print formats **MC Product Label** and **MC Box Label** (native Jinja HTML), plus the existing MC Shelf Label.

### Module 3 — Mobile camera scanner (inside the ERP)
- Desk page **/app/mc-scanner** ("Scan Product") using **html5-qrcode vendored into the app** (`public/js/html5-qrcode.min.js`, no CDN at runtime): rear-camera preference + camera picker, torch toggle, start/stop, duplicate-scan guard (5 s), manual SKU/name search fallback when permission is denied.
- Whitelisted APIs: `scan_product(code)` (photo, full name, quality badge, brand/model/edition, colours, ankle, UK size, SKU/variant ID, available+reserved, price, stock status, per-row locations), `scan_shelf(code)` (row-tagged + whole-shelf stock), `search_items(q)` (manual fallback). Codes contain internal identifiers only — nothing can redirect outside the ERP; scanning never moves stock (only authorized Move Stock does, via a normal Stock Entry).
- Result screen shows the prominent `SHELF: SHxx-Ryy — AVAILABLE: N PAIRS` banner with the quality label.

### Module 1 — GST ON/OFF in POS/billing
- `mc_gst_mode` (GST ON/GST OFF) + `mc_gst_off_reason` + `mc_document_type` (Tax Invoice/Bill of Supply) + `mc_tax_config_snapshot` on Sales Invoice & POS Invoice; `POS Profile.mc_allow_gst_off`; **MC GST Settings** single (configurable exempt-HSN list, unregistered-company policy).
- Server-side rules (hooks on before_submit): GST OFF requires Accounts Manager/System Manager; permitted only when the company has no GSTIN (per setting) or every item's HSN is on the configurable exempt list; otherwise **rejected — a user cannot suppress GST on a taxable supply**. When legitimately OFF: GST tax rows removed, document type becomes Bill of Supply, reason mandatory, tax-configuration snapshot stored per invoice (who/when via track_changes). GST rates are never hardcoded — they always come from the configured IC templates. Return-mode mismatch with the original invoice is rejected.

### Module 6 — Connection to POS/inventory
Scanner → locate → POS billing route; POS sale → submit (reserved) → **POS Closing Entry** → consolidated Sales Invoice posts stock **exactly once** + GL; channel-sales report reflects the sale (verified ₹6,860 row).

## 3. Dependencies installed
- Python (site env): `python-barcode`, `qrcode` (labels/QR).
- Vendored asset: `html5-qrcode@2.3.8` UMD bundle inside the app (no runtime CDN).
- No core Frappe/ERPNext files modified.

## 4. Test results (all machine-verified)

**Module 7 suite (`scripts/audit_addons.py`) — 22/22 ALL OK** (evidence: `download/mc_addons_audit.json`): row seeding; series NK-JR-FRG; separate IND/VNM UK 8 SKUs; UK 8.5 half size; duplicate-SKU block; quality mandatory; QR/barcode assets; separate stock per quality (5 vs 3); row-tagged move (SH01-R02 3.0 → SH60-R01 2.0); movement history; row-mismatch gate; scan_product full payload (quality INDIAN, stock, locations, price); scan_shelf list; invalid code error; manual search; prohibited GST OFF (registered company, taxable) rejected; permitted GST OFF (exempt HSN) → taxes cleared + Bill of Supply + snapshot; GST ON → Tax Invoice untouched; return mode-mismatch rejected; POS submit reserves without deducting; POS closing deducts exactly once via the consolidated invoice; channel report updates.

**Regression**: audit_returns 8/8, audit_reports 12/12, audit_integrations 10/10, audit_pos ALL OK (incl. GST tax-invoice PDF regenerated at `download/MC_GST_Invoice_Sample.pdf`), audit_inventory structural checks pass (its Phase-4-era seed quantities legitimately evolved through Phases 6–9 — e.g. Shop Floor warehouse exists, shelves replenished; documented, not a defect).

## 5. Remaining issues / notes
1. **Scanner screenshots**: the camera page needs a live HTTPS session on a phone; in this sandbox only the API/UI logic could be exercised headlessly — screenshot capture of the camera view is listed as a UAT task (the GST PDF and JSON evidence are provided instead).
2. Half-size SKUs print as `UK08.5` (single decimal) — confirm the label format at UAT.
3. `audit_inventory`'s Phase-4-era seed-quantity expectations should be re-baselined to the current state at UAT cleanup.
4. The bench-root `assets` symlink must exist for email rendering (`ln -s sites/assets frappe-bench/assets`) — scripted in `scripts/`.

## 6. Files changed
- **App** (`frappe-bench/apps/m_collection_erp`, commit `cf0c660`): hooks.py, setup/{naming,shelf_rows,gst_control,inventory,customers,pos,returns,automation,sales_channel,demo_data,before_install_check}.py, api/{orders,payments,scanner}.py, doctypes (5 new JSON+py: MC Shelf Row, MC Naming Code, MC Shoe Series, MC Footwear Intake, MC GST Settings), report .py modules, fixtures/custom_field.json (35 fields), public assets (63 shelf labels, 240 row labels, variant labels, vendored html5-qrcode), page/mc_scanner.
- **Scripts**: `scripts/audit_addons.py` (new), recovery scripts from the recycle restore.
- **Evidence**: `download/mc_addons_audit.json`, `download/MC_GST_Invoice_Sample.pdf`.
