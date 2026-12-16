# KNOWN ISSUES (Phase 7)

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| P7-K01 | low | Credit-note output-tax split posts the whole tax adjustment to Output CGST (2041); per-component split needs the Phase 8 tax engine's preserved line-level breakdowns | Deferred to Phase 8 — amounts are correct, component attribution approximate |
| P7-K02 | low | Bank-statement import accepts a single CSV shape (`date,description,reference,amount`, signed); bank-specific formats need per-bank adapters | Phase 9+ candidate; manual CSV fix-up is documented |
| P7-K03 | info | Cash flow uses the direct method with first-counterpart classification; multi-counterparty vouchers classify under the first non-cash line | Documented method; sufficient for a single-entity retail/wholesale business |
| P7-K04 | info | Purchase-return accounting reduces AP at the credit-note value and inventory at the WAC reversal rate; both equal by construction in Phase 3 (credit notes are raised at the WAC rate) | By design; a divergence line will be added if Phase 8 changes credit-note pricing |
| P7-K05 | info | Playwright browser E2E absent (no browser toolchain in this environment) | API-level E2E + Vitest cover the flows (same disposition as Phases 5–6) |
| P7-K06 | low | Depreciation posting aggregates all assets of a month into one DEP voucher; per-asset vouchers would bloat the register | Documented choice; payload carries per-asset detail in the narration |
| P7-K07 | info | Marketplace settlement posting is implemented and tested against explicit settlement data; live channels remain blocked on Phase 6 credentials | NEEDS CREDENTIALS (inherited from Phase 6) |
| P7-K08 | low | Retained earnings (3300) is report-computed until the first year-end closing run is executed | Year-end closing procedure is an operator action with Phase 8/10 reporting support |
