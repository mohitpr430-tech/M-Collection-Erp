# KNOWN ISSUES & FOLLOW-UPS (M COLLECTION ERP — Phase 5)

All low/informational; none blocks the acceptance criteria.

| ID | Severity | Issue | Disposition |
|---|---|---|---|
| P5-K01 | low | Customer supporting-document upload not implemented (media module exists; KYC retention policy needs approval) | Future work; recorded gap |
| P5-K02 | low | "Maximum overdue amount" is realized as a strict rule (any overdue blocks new credit without an approved exception) instead of a per-customer threshold column | Documented in CREDIT-MANAGEMENT.md §2.3; a column can be added later without schema conflicts |
| P5-K03 | low | Wholesale quotation PDF is browser print (no server-side renderer) — consistent with Phases 3/4 decisions | Phase 7+ shared PDF service candidate |
| P5-K04 | info | Quotation "Viewed" tracking not implemented (no customer-facing quote viewer exists yet) | Needs an approved external-sharing design; NOT IMPLEMENTED |
| P5-K05 | info | Commission: salesperson reporting ships (per brief §14); automatic commission calculation/payouts remain out of scope (Phase 7 payroll) | NOT IMPLEMENTED by design |
| P5-K06 | low | Order duplication ("duplicate order with a new reference") not shipped as a dedicated endpoint — new orders are fast to create and quotation conversion covers the main path | Backlog |
| P5-K07 | info | Statement opening balances show the "not migrated" limitation (no approved opening-balance data source) | Phase 7 accounting migration will supply verified opening balances |
| P5-K08 | info | Spring Boot stays 4.1.3 (repo pin; brief text mentions 4.2) — same documented decision as Phases 3/4 | Recorded |
| P5-K09 | low | Playwright browser E2E not implemented (no toolchain in this environment); coverage is API-level E2E + Vitest | Recorded |
| P5-K10 | low | Wholesale invoice reuse of the unified MC-INV series means one numbering register across POS + wholesale (intentional); if separate B2B series is required later it is a doc_numbering key away | Documented decision |
| P5-K11 | low | Frontend JS bundle > 500 kB (code splitting recommended) — unchanged since Phase 4 | Optimization backlog |
| P5-K12 | info | Sandbox toolchain incident: Maven Central 429 rate limiting + Debian PG binaries not user-space-capable delayed verification; production unaffected | DEPLOYMENT-GUIDE.md §4 |
