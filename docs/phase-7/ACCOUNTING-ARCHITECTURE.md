# ACCOUNTING ARCHITECTURE (M COLLECTION ERP — Phase 7)

## 1. Layering

```
Business modules (purchase / POS / wholesale / e-commerce / expenses)
        │  same-transaction enqueue (outbox)
        ▼
accounting_events (idempotency_key = source:event:sourceId, UNIQUE)
        │  @Scheduled poller · FOR UPDATE SKIP LOCKED · retry → DEAD_LETTER
        ▼
AccountingPostingEngine ──► journal_vouchers (+lines) ──► general_ledger_entries (immutable)
        ▲                        ▲
accounting_source_mappings  finance_settings (default accounts, FY config)
```

- Manual vouchers (JV/PV/RV/CV/OB) follow Draft → Pending Approval → Approved → Posted → Reversed; posting validates balance + open period + non-posting accounts, inside one DB transaction.
- `general_ledger_entries` has a BEFORE UPDATE/DELETE trigger that raises — posted history cannot be mutated from any code path; corrections are linked reversal vouchers.
- Voucher numbering uses DocNumberService (MC-JV-000001 …) with series added to `companies.doc_numbering` by the seed migration.

## 2. Chart of accounts

Five types (ASSET/LIABILITY/EQUITY/INCOME/EXPENSE), parent hierarchy, `is_group` non-posting accounts, `is_system` protected accounts (referenced by finance_settings/mappings). Seeded structure (V18): see CHART-OF-ACCOUNTS.md. Balances are never stored on accounts — always derived from GL.

## 3. Posting engine — event catalogue

| source_type / event | Debit | Credit | Trigger |
|---|---|---|---|
| POS_SALE / COMPLETED | cash (CASH share), gateway-clearing (UPI/CARD share) | retail sales (net of discounts), output CGST/SGST/IGST | CheckoutService.checkout |
| POS_SALE / COGS | COGS (Σ qty×WAC) | inventory | CheckoutService.checkout |
| POS_SALE / PAYMENT_VERIFIED | bank | gateway-clearing | SalesService.verifyPayment (UPI/CARD only) |
| POS_SALE / RETURN_POSTED | retail sales, output tax | cash/gateway-clearing (refund), inventory ← COGS reversal | SalesService return approval |
| WHOLESALE_INVOICE / COMPLETED | accounts receivable | wholesale sales (subtotal−discount), output tax | SalesOrderService.invoice |
| WHOLESALE_FULFILLMENT / COGS | COGS | inventory | SalesOrderService.fulfill |
| CUSTOMER_RECEIPT / VERIFIED | cash or bank | customer advances | ReceivableService.verify |
| CUSTOMER_RECEIPT / ALLOCATED | customer advances | accounts receivable | ReceivableService.allocate |
| WHOLESALE_CREDIT_NOTE / POSTED | sales returns, output tax | accounts receivable | WholesaleReturnService.post |
| GRN / POSTED | inventory (accepted value) | GRN-clearing | GrnService.post |
| LANDED_COST / POSTED | inventory | GRN-clearing | LandedCostService.post |
| SUPPLIER_INVOICE / RECORDED | GRN-clearing | accounts payable | PayableService.createInvoice |
| SUPPLIER_PAYMENT / RECORDED | accounts payable (+ appends supplier_balance_transactions) | cash/bank | Phase 7 payment voucher with supplierId |
| EXPENSE / POSTED | expense account | cash/bank (paid) or AP (credit) | ExpenseService.post |
| EXPENSE / PAID | accounts payable | cash/bank | ExpenseService.pay |
| DEPRECIATION / POSTED | depreciation expense | accumulated depreciation | FixedAssetService.postDepreciation |
| MARKETPLACE_SETTLEMENT / RECORDED | bank, marketplace fees, gateway fees | marketplace receivable | explicit API with verified settlement data (Phase 6) |
| OPENING / BALANCE | per-line (assets Dr / liabilities+equity Cr) | per-line | opening-balance voucher (manual) |

All account codes resolve through `finance_settings` defaults + `accounting_source_mappings` overrides; administrators can remap without code changes. The engine composes typed lines per event (no string-templated DSL), amounts always from the payload (BigDecimal), tax lines only when the source preserved a tax breakdown.

## 4. Periods

`finance_settings.fy_start_month/day` (default April 1) → `ensurePeriod(date)` lazily creates the FY label (`FY26-27` style) and its 12 monthly periods as OPEN. Close requires ACCOUNTING_PERIOD_CLOSE; posting into a CLOSED period is rejected; reopen requires ACCOUNTING_PERIOD_REOPEN + reason, is audited, and re-opens that month only.

## 5. Reports — all computed from GL

- **Trial balance**: per account opening (before from-date), period Dr/Cr, closing; Σ Dr = Σ Cr enforced in the response contract.
- **P&L**: income − contra-income (returns/discounts) − COGS → gross profit; operating expenses; net profit.
- **Balance sheet**: assets (Dr−Cr within asset accounts incl. contra 1089) = liabilities + equity (capital, drawings, retained earnings computed from closed/prior FYs, current-year P&L computed FY-to-date) — balances by construction.
- **Cash flow (direct)**: movements of cash+bank GL accounts classified by counterpart account parent group (income/expense/working-capital → operating; fixed assets → investing; equity/loans → financing).
- Registers (day book, journal/payment/receipt/expense), cash book / bank book per bank_account, AR/AP ageing (Current/1-30/31-60/61-90/90+) with subledger-vs-GL control reconciliation check.

## 6. Security

Separation of duties: JOURNAL_CREATE ≠ JOURNAL_POST ≠ JOURNAL_APPROVE enforced by permission checks (creator cannot approve/post in the same action unless SUPER_ADMIN). Every transition audited with actor + details. Posted vouchers immutable; reversals carry `reversal_of_id` + reason.
