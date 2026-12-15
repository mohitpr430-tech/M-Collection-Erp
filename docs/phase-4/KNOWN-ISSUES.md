# KNOWN ISSUES & FOLLOW-UPS (M COLLECTION ERP — Phase 4)

All known issues are low/informational severity; none blocks the acceptance criteria. Nothing here is hidden from the completion report.

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| P4-K01 | low | Customer master does not exist (Phase 1 scope) — POS captures walk-in customer name/mobile/GSTIN/state on the sale | Future phase; sale rows keep the data and customer history can be queried by mobile today |
| P4-K02 | low | No per-product tax category/HSN master — GST foundation uses settings-level default rate + optional per-line override; `sale_items.hsn` exists for future population | Phase 8 (GST) owns tax masters |
| P4-K03 | low | Invoice PDF is browser print (A4 + thermal layouts); server-side PDF rendering not added | Consistent with Phase 3 decision — no new dependencies mid-phase; browser print works on desktop and mobile |
| P4-K04 | low | Offline billing not implemented — brief requires an explicitly designed sync mechanism before unverified offline sales are acceptable | Future work; server remains single source of truth |
| P4-K05 | info | WhatsApp/share-ready invoice output not implemented (needs approved WhatsApp Business integration) | Out of scope §22 |
| P4-K06 | info | Exchange is guided as return + new sale (linked via `related_new_sale_id`), difference collected at the counter — not a single atomic exchange document | Documented workflow; matches common retail practice |
| P4-K07 | info | Frontend JS bundle > 500 kB (code splitting recommended) | Optimization follow-up; POS screens are one route tree and fast locally |
| P4-K08 | info | Promotional discount foundation = settings-driven limits + approved manual discounts; promotion campaigns/rules engine not built | Future phase (brief §5 "foundation") |
| P4-K09 | low | Product search uses ILIKE + prefix match (no trigram index) — fast at current catalogue scale | Add `pg_trgm` index if catalogue grows beyond ~100k variants |
| P4-K10 | info | Spring Boot stays 4.1.3 (repo pin) although the brief text mentions 4.2 | Same decision as Phase 3 (audit K-32): no mid-phase framework upgrade |
| P4-K11 | low | Playwright browser E2E not implemented (no toolchain in this environment) | API-level coverage is complete; frontend covered by Vitest + build |
