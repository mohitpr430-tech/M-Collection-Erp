# CHART OF ACCOUNTS (Phase 7 — seeded structure, V18)

Codes are company-scoped and 4-digit. `G` = group (non-posting), `S` = system-critical (protected: cannot be deactivated; referenced by finance_settings/source mappings). Balances are never stored on accounts — always derived from the GL.

## Assets
| Code | Name | Flags | Used by |
|---|---|---|---|
| 1000 | Assets | G | parent |
| 1010 | Cash in Hand | S | POS cash, cash receipts, cash transfers |
| 1011 | Cash Counter - POS | | optional counter split |
| 1020 | Bank Accounts | G | parent |
| 1021 | Bank - Primary | S | receipts, digital settlements, payments |
| 1030 | Accounts Receivable | S | wholesale invoices, POS partial balances, credit notes |
| 1040 | Inventory Asset | S | GRN, COGS issues, restocks, landed cost |
| 1050 | Security Deposits | | opening vouchers |
| 1060 | Prepaid Expenses | | opening vouchers |
| 1070 | Input Tax Receivable | G | Phase 8 placeholders |
| 1071-1073 | Input CGST/SGST/IGST | S | Phase 8 (mapping placeholders only) |
| 1080 | Fixed Assets | G | parent (non-current in balance sheet) |
| 1081-1083 | Computer/Furniture/Plant | | asset registration |
| 1089 | Accumulated Depreciation | S | depreciation posting (contra) |
| 1090 | Marketplace Receivable | S | marketplace settlements |
| 1091 | Payment Gateway Clearing | S | reserved for gateway settlement flows |

## Liabilities
| Code | Name | Flags | Used by |
|---|---|---|---|
| 2000 | Liabilities | G | parent |
| 2010 | Accounts Payable | S | supplier invoices, payments, returns, unpaid expenses |
| 2015 | GRN Clearing | S | goods received not yet invoiced |
| 2020 | Customer Advances | S | verified receipts not yet allocated |
| 2030 | Outstanding Expenses | | accruals |
| 2040 | Output Tax Payable | G | tax engine placeholders |
| 2041-2043 | Output CGST/SGST/IGST | S | credited from preserved sale tax breakdowns |
| 2050/2060 | Short/Long-Term Loans | | financing section of cash flow |

## Equity
3100 Owner Capital (S) · 3200 Drawings · 3300 Retained Earnings (S) · 3400 Current Year Profit/Loss (S, report-computed)

## Income
4100 Retail Sales (S) · 4110 Wholesale Sales (S) · 4120 Online Sales (S) · 4200 Sales Returns (S, contra) · 4300 Sales Discounts (contra) · 4900 Other Operating Income · 4910 Interest Received

## Expenses
5100 Cost of Goods Sold (S) · 5110 Purchase-Related Expenses · 5201 Rent · 5202 Electricity · 5203 Salary · 5204 Internet · 5205 Packaging · 5206 Marketing · 5207 Transportation · 5208 Marketplace Fees (S) · 5209 Payment Gateway Charges (S) · 5210 Bank Charges · 5211 Repair & Maintenance · 5212 Depreciation (S) · 5290 Other Expenses (S) · 5990 Rounding Differences (S)

## Default account bindings (finance_settings, V18)
cash 1010 · bank 1021 · retail 4100 · wholesale 4110 · online 4120 · inventory 1040 · AR 1030 · AP 2010 · expense 5290 · COGS 5100 · rounding 5990 · GRN clearing 2015 · gateway clearing 1091 · marketplace receivable 1090 · marketplace fees 5208 · gateway fees 5209 · advances 2020 · accumulated depreciation 1089 · output CGST/SGST/IGST 2041/2042/2043 · input CGST/SGST/IGST 1071/1072/1073 · returns 4200 · discounts 4300 · capital 3100 · drawings 3200.

Every binding is remappable at runtime via `PUT /accounting/settings` and per-slot overrides via `/accounting/mappings` — no code changes required to adapt the chart to the CA's preference.

## Posting rules enforced
1. Debit = Credit per voucher (validated at submit and re-validated at post).
2. No posting to GROUP accounts; inactive accounts rejected.
3. Posting only into OPEN periods.
4. GL rows are immutable (DB trigger); corrections via linked reversal vouchers.
5. Voucher numbering `MC-JV/PV/RV/CV/OB/EX/DEP-NNNNNN` from DocNumberService.
