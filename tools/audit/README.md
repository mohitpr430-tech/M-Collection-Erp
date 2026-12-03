# Audit suites — machine-verified acceptance gates

These scripts pin the exact function contracts, field names and behaviours of
the M Collection ERP modules (deterministic checks only — no AI). They run
INSIDE a provisioned bench, against the seeded site, from the bench root:

```bash
cd frappe-bench
MC_AUDIT_DIR=/path/to/evidence python apps/m_collection_erp/tools/audit/audit_pos.py
```

Each suite calls `frappe.init(site="mcollection.local", sites_path="sites")`
itself and exits non-zero on any failure. Evidence JSON is written to
`MC_AUDIT_DIR` (default: `./audit_evidence`). The original sandbox evidence
files were: `mc_pos_audit.json`, `mc_reports_audit.json`,
`mc_integrations_audit.json`, `mc_addons_audit.json`, `mc_returns_audit.json`,
`mc_inventory_audit.json`.

| Suite | Coverage |
|---|---|
| `audit_pos.py` | Phase 6 POS — opening entry, retail sale with GST split, consolidation, GL/stock posting |
| `audit_reports.py` | Phase 8 reports — 12/12 report checks |
| `audit_integrations.py` | Phase 9 storefront API — 10/10 (idempotent orders, webhook payments) |
| `audit_addons.py` | Add-on Modules 1–7 + quality category — 22/22 (naming/SKU, shelves, labels, scanner, GST ON/OFF) |

> **Note:** the shared helper `audit_inventory.py` was reconstructed from the
> surviving call-sites after sandbox recycling — see its header comments.
> Re-verify `vcode` semantics on a restored bench before trusting POS suite
> results that depend on it.
