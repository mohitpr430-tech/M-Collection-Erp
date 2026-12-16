// Phase 7 — Finance & Accounting API layer
import { get, post, put } from './client';

export interface PageResponse<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }
export interface AccountView { id: string; code: string; name: string; accountType: string; parentId?: string; group: boolean; system: boolean; active: boolean; description?: string }
export interface VoucherLineView { id?: string; lineNo?: number; accountId: string; accountCode?: string; accountName?: string; debit: number; credit: number; description?: string }
export interface VoucherView { id: string; voucherNo: string; voucherType: string; voucherDate: string; referenceNo?: string; narration?: string; status: string; sourceType?: string; totalDebit: number; totalCredit: number; reversalOfId?: string; postedAt?: string; lines?: VoucherLineView[] }
export interface PeriodView { id: string; fyLabel: string; periodNo: number; periodName: string; startDate: string; endDate: string; status: string }
export interface BankAccountView { id: string; name: string; kind: string; glCode: string; glName: string; bankName?: string; accountNoMasked?: string; glBalance: number; active: boolean }
export interface ExpenseView { id: string; expenseNo: string; category?: string; payee?: string; amount: number; paymentMode: string; expenseDate: string; status: string }
export interface AssetView { id: string; assetCode: string; name: string; category?: string; purchaseDate: string; purchaseValue: number; residualValue: number; usefulLifeMonths: number; status: string }
export interface EventView { id: string; sourceType: string; eventType: string; status: string; attempts: number; lastError?: string; voucherId?: string; createdAt: string }

const qs = (f: Record<string, string | number | undefined>) => {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(f)) if (v !== undefined && v !== '') p.set(k, String(v));
  return p.toString();
};

export const accountingApi = {
  dashboard: (f: { from: string; to: string }) => get<Record<string, unknown>>(`/accounting/dashboard?${qs(f)}`),
  accounts: (includeInactive = false) => get<AccountView[]>(`/accounting/accounts?includeInactive=${includeInactive}`),
  createAccount: (b: unknown) => post<AccountView>('/accounting/accounts', b),
  updateAccount: (id: string, b: unknown) => put<AccountView>(`/accounting/accounts/${id}`, b),
  accountLedger: (id: string, from: string, to: string) =>
    get<{ openingBalance: number; periodDebit: number; periodCredit: number; closingBalance: number; rows: Record<string, unknown>[] }>(`/accounting/accounts/${id}/ledger?from=${from}&to=${to}`),
  journals: (f: { status?: string; type?: string; q?: string; page?: number }) =>
    get<PageResponse<VoucherView>>(`/accounting/journals?${qs(f)}`),
  journal: (id: string) => get<VoucherView>(`/accounting/journals/${id}`),
  createJournal: (b: unknown) => post<VoucherView>('/accounting/journals', b),
  updateJournal: (id: string, b: unknown) => put<VoucherView>(`/accounting/journals/${id}`, b),
  submitJournal: (id: string) => post(`/accounting/journals/${id}/submit`, null),
  approveJournal: (id: string) => post(`/accounting/journals/${id}/approve`, null),
  rejectJournal: (id: string, reason: string) => post(`/accounting/journals/${id}/reject`, { reason }),
  postJournal: (id: string) => post(`/accounting/journals/${id}/post`, null),
  reverseJournal: (id: string, reason: string) => post(`/accounting/journals/${id}/reverse`, { reason }),
  trialBalance: (from: string, to: string) =>
    get<{ rows: { code: string; name: string; openingDebit: number; openingCredit: number; periodDebit: number; periodCredit: number; closingDebit: number; closingCredit: number }[]; totals: Record<string, number>; balanced: boolean }>(`/accounting/trial-balance?from=${from}&to=${to}`),
  profitLoss: (from: string, to: string) => get<Record<string, unknown>>(`/accounting/profit-loss?from=${from}&to=${to}`),
  balanceSheet: (asOf: string) => get<Record<string, unknown>>(`/accounting/balance-sheet?asOf=${asOf}`),
  cashFlow: (from: string, to: string) => get<Record<string, unknown>>(`/accounting/cash-flow?from=${from}&to=${to}`),
  dayBook: (date: string) => get<{ vouchers: VoucherView[] }>(`/accounting/day-book?date=${date}`),
  register: (voucherType: string, from: string, to: string) =>
    get<{ rows: Record<string, unknown>[] }>(`/accounting/register?voucherType=${voucherType}&from=${from}&to=${to}`),
  receivableAgeing: () => get<Record<string, unknown>>('/accounting/receivable-ageing'),
  payableAgeing: () => get<Record<string, unknown>>('/accounting/payable-ageing'),
  inventoryValuation: () => get<Record<string, unknown>>('/accounting/inventory-valuation'),
  cogsSummary: (from: string, to: string) => get<Record<string, unknown>>(`/accounting/cogs-summary?from=${from}&to=${to}`),
  settlementSummary: (from: string, to: string) => get<Record<string, unknown>>(`/accounting/settlement-summary?from=${from}&to=${to}`),
  periods: () => get<PeriodView[]>('/accounting/periods'),
  closePeriod: (id: string) => post<PeriodView>(`/accounting/periods/${id}/close`, null),
  reopenPeriod: (id: string, reason: string) => post<PeriodView>(`/accounting/periods/${id}/reopen`, { reason }),
  bankAccounts: () => get<BankAccountView[]>('/accounting/bank-accounts'),
  createBankAccount: (b: unknown) => post<BankAccountView>('/accounting/bank-accounts', b),
  transfer: (id: string, b: unknown) => post(`/accounting/bank-accounts/${id}/transfer`, b),
  bankCharge: (id: string, b: unknown) => post(`/accounting/bank-accounts/${id}/charges`, b),
  interest: (id: string, b: unknown) => post(`/accounting/bank-accounts/${id}/interest`, b),
  cashBook: (f: { from: string; to: string }) => get<Record<string, unknown>>(`/accounting/cash-book?${qs(f)}`),
  bankBook: (f: { from: string; to: string }) => get<Record<string, unknown>>(`/accounting/bank-book?${qs(f)}`),
  importStatement: (b: { bankAccountId: string; fileName: string; csv: string }) =>
    post<{ rowsParsed: number; rowsInserted: number; duplicatesSkipped: number }>('/accounting/bank-statements/import', b),
  statementImports: () => get<Record<string, unknown>[]>('/accounting/bank-statements'),
  suggestions: (bankAccountId: string) => get<Record<string, unknown>[]>(`/accounting/bank-statements/${bankAccountId}/suggestions`),
  matchLine: (lineId: string, glEntryId: string, note: string) => post(`/accounting/bank-reconciliation/${lineId}/match`, { glEntryId, note }),
  reconcileLine: (lineId: string, glEntryId: string, note: string) => post(`/accounting/bank-reconciliation/${lineId}/reconcile`, { glEntryId, note }),
  ignoreLine: (lineId: string, reason: string) => post(`/accounting/bank-reconciliation/${lineId}/ignore`, { reason }),
  reconStatus: (f: { bankAccountId: string; from: string; to: string }) => get<Record<string, unknown>>(`/accounting/bank-reconciliation/status?${qs(f)}`),
  expenses: (f: { status?: string; page?: number }) =>
    get<PageResponse<ExpenseView>>(`/accounting/expenses?${qs(f)}`),
  createExpense: (b: unknown) => post<ExpenseView>('/accounting/expenses', b),
  submitExpense: (id: string) => post(`/accounting/expenses/${id}/submit`, null),
  approveExpense: (id: string) => post(`/accounting/expenses/${id}/approve`, null),
  rejectExpense: (id: string, reason: string) => post(`/accounting/expenses/${id}/reject`, { reason }),
  postExpense: (id: string) => post(`/accounting/expenses/${id}/post`, null),
  payExpense: (id: string, bankAccountId: string) => post(`/accounting/expenses/${id}/pay`, { bankAccountId }),
  assets: (status = 'ACTIVE') => get<AssetView[]>(`/accounting/assets?status=${status}`),
  createAsset: (b: unknown) => post<AssetView>('/accounting/assets', b),
  generateSchedule: (id: string) => post<{ generated: number }>(`/accounting/assets/${id}/schedule`, null),
  assetSchedule: (id: string) => get<Record<string, unknown>[]>(`/accounting/assets/${id}/schedule`),
  postDepreciation: (periodStart: string) => post<{ voucherNo: string; total: number; assets: number }>('/accounting/assets/depreciation/post', { periodStart }),
  events: () => get<{ items: EventView[] }>('/accounting/events'),
  eventStats: () => get<{ byStatus: { status: string; count: number }[]; deadLetters: Record<string, unknown>[] }>('/accounting/events/stats'),
  processEvents: () => post<{ posted: number }>('/accounting/events/process', null),
  requeueEvent: (id: string) => post(`/accounting/events/${id}/requeue`, null),
  settings: () => get<Record<string, unknown>>('/accounting/settings'),
  updateSettings: (b: unknown) => put<Record<string, unknown>>('/accounting/settings', b),
  mappings: () => get<Record<string, unknown>[]>('/accounting/mappings'),
  upsertMapping: (b: unknown) => post('/accounting/mappings', b),
};
