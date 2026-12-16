# API DOCUMENTATION (Phase 7 — Finance & Accounting)

Base path `/api/v1/accounting`. All endpoints are RBAC-enforced server-side; monetary values are JSON strings in requests (BigDecimal safety) and JSON numbers/strings in responses.

## Chart of accounts
| Method & path | Permission | Notes |
|---|---|---|
| GET `/accounts?includeInactive` | ACCOUNTING_VIEW | full chart with type/group/system/active flags |
| POST `/accounts` | CHART_OF_ACCOUNTS_MANAGE | 4-digit code; parent must be a same-type GROUP; dup → 409 |
| PUT `/accounts/{id}` | CHART_OF_ACCOUNTS_MANAGE | rename/describe; deactivate blocked for system accounts or accounts with GL history |
| GET `/accounts/{id}/ledger?from&to` | ACCOUNTING_VIEW | opening/period Dr-Cr/closing + running balance rows |

## Journal vouchers
| Method & path | Permission | Notes |
|---|---|---|
| GET `/journals?status&type&q&page` | ACCOUNTING_VIEW | paginated register |
| GET `/journals/{id}` | ACCOUNTING_VIEW | voucher + lines with account codes |
| POST `/journals` (+Idem) | JOURNAL_CREATE | draft; ≥2 lines; exactly one side per line |
| PUT `/journals/{id}` | JOURNAL_CREATE | DRAFT/REJECTED only — posted vouchers immutable |
| POST `/journals/{id}/submit` | JOURNAL_APPROVE | validates balance |
| POST `/journals/{id}/approve` | JOURNAL_APPROVE | **creator ≠ approver** (separation of duties, 403) |
| POST `/journals/{id}/reject` | JOURNAL_APPROVE | reason recorded in narration + audit |
| POST `/journals/{id}/post` (+Idem) | JOURNAL_POST | validates Dr=Cr, OPEN period, non-group accounts; writes immutable GL rows; dup → 409 |
| POST `/journals/{id}/reverse` | JOURNAL_REVERSE | reason required; creates + posts linked reversal voucher; second reversal → 409 |

## Statements & registers
| Method & path | Permission | Notes |
|---|---|---|
| GET `/trial-balance?from&to` | FINANCIAL_REPORT_VIEW | `balanced: true` asserted; opening/period/closing per account |
| GET `/profit-loss?from&to` | FINANCIAL_REPORT_VIEW | gross→net revenue, COGS, gross profit, opex, net result |
| GET `/balance-sheet?asOf` | FINANCIAL_REPORT_VIEW | `balanced` + `difference`; CY P/L computed FY-to-date |
| GET `/cash-flow?from&to` | FINANCIAL_REPORT_VIEW | direct method, counterpart-account classification |
| GET `/general-ledger?accountId&from&to` | ACCOUNTING_VIEW | account ledger |
| GET `/day-book?date` · `/register?voucherType&from&to` | FINANCIAL_REPORT_VIEW | registers (PV/RV/JV/CV) |
| GET `/receivable-ageing` · `/payable-ageing` | FINANCIAL_REPORT_VIEW | buckets + **subledger-vs-GL reconciliation** (`reconciled`, `difference`) |
| GET `/inventory-valuation` | FINANCIAL_REPORT_VIEW | Σ WAC projection vs GL 1040 with difference |
| GET `/cogs-summary?from&to` · `/settlement-summary?from&to` | FINANCIAL_REPORT_VIEW | COGS by source; marketplace settlements |
| GET `/dashboard?from&to` | ACCOUNTING_VIEW | cash/bank/AR/AP/revenue/profit + recon status + current period |

## Cash & bank
| Method & path | Permission | Notes |
|---|---|---|
| GET `/bank-accounts` | BANK_VIEW | masked account numbers only |
| POST `/bank-accounts` | ACCOUNTING_SETTINGS_MANAGE | kind CASH/BANK bound to a posting ASSET GL account |
| POST `/bank-accounts/{id}/transfer` (+Idem) | JOURNAL_POST | contra voucher between own accounts |
| POST `/bank-accounts/{id}/charges` · `/interest` | JOURNAL_POST | direct vouchers (5210 / 4910) |
| GET `/cash-book?from&to` · `/bank-book?from&to` | BANK_VIEW | running balances |
| POST `/bank-statements/import` | BANK_RECONCILE | CSV `date,description,reference,amount`; file+line duplicate detection; **never auto-posts** |
| GET `/bank-statements/{bankAccountId}/suggestions` | BANK_VIEW | unreconciled GL matches (amount + ±10 days) |
| POST `/bank-reconciliation/{lineId}/match` · `/reconcile` · `/ignore` | BANK_RECONCILE | validates account + amount; ignore requires a reason |
| GET `/bank-reconciliation/status?bankAccountId&from&to` | BANK_VIEW | book vs statement position |

## Expenses
`POST /expenses` (EXPENSE_CREATE) → `/submit` → `/approve` (EXPENSE_APPROVE, creator≠approver) → `/post` (EXPENSE_POST, synchronous voucher: Dr expense / Cr cash·bank·AP) → `/pay` (Cr cash/bank, status PAID). Drafts never touch the GL; duplicate post → 409.

## Periods
GET `/periods` (ACCOUNTING_VIEW) · POST `/{id}/close` (ACCOUNTING_PERIOD_CLOSE) · POST `/{id}/reopen` (ACCOUNTING_PERIOD_REOPEN + mandatory reason). Posting into a CLOSED period is rejected with the period name in the error. Periods are lazily ensured from `finance_settings` FY start (default April 1).

## Fixed assets
POST `/assets` · GET `/assets?status` · POST `/{id}/schedule` (draft straight-line rows; final month absorbs rounding) · GET `/{id}/schedule` · POST `/assets/depreciation/post` (+Idem) (JOURNAL_POST; Dr 5212 / Cr 1089; idempotent per month).

## Accounting events (outbox)
GET `/events` · GET `/events/stats` · POST `/events/process` (JOURNAL_POST; drains pending events deterministically — also runs every 15s) · POST `/events/{id}/requeue` (FAILED/DEAD_LETTER only, after operator fix).

## Settings & mappings
GET/PUT `/settings` (ACCOUNTING_SETTINGS_MANAGE) — FY start + every default account code · GET/POST `/mappings` — per-slot account overrides for source events.

## Non-accounting integrations
| Method & path | Notes |
|---|---|
| POST `/api/v1/supplier-payments` (EXPENSE_POST) | completes the Phase 3 payable foundation: signed ledger row + outbox event |
| POST `/api/v1/accounting/marketplace-settlements` (JOURNAL_POST) | verified settlement data only: Bank+fees Dr / marketplace receivable Cr; balances are validated |

## Source events posted automatically (outbox, exactly-once)
POS checkout (sale + COGS) · POS payment verification · POS return/cancellation · wholesale invoice · wholesale fulfillment COGS · customer receipt verify/allocate/reverse · wholesale credit note · GRN posting · landed-cost posting · supplier invoice/void · purchase return · expense post/pay (synchronous) · depreciation (synchronous) · marketplace settlement. Every event carries `UNIQUE(idempotency_key = source:event:sourceId)`.
