import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { accountingApi } from '../../api/accounting';
import { gelaxApi } from '../../api/gelax';
import { posApi } from '../../api/pos';
import { useAuth } from '../../auth/AuthContext';
import { formatInr } from '../../lib/format';

/**
 * Phase 7 — Finance & Accounting (tabbed).
 * Every figure comes from the posted general ledger; drafts never inflate totals.
 */
export default function FinancePage({ defaultTab }: { defaultTab?: Tab }) {
  const [searchParams] = useSearchParams();
  const { hasPermission } = useAuth();
  const canSeeProfit = hasPermission('PURCHASE_COST_VIEW');
  const initialPreset = searchParams.get('preset');
  const initialTab = searchParams.get('tab');
  const [tab, setTab] = useState<Tab>(
    defaultTab && canSeeProfit
      ? defaultTab
      : initialTab === 'payroll' && canSeeProfit
        ? 'employee salary / payroll'
        : initialPreset
          ? 'sales report'
          : 'dashboard'
  );
  useEffect(() => {
    if (defaultTab && canSeeProfit) {
      setTab(defaultTab);
    } else if (initialTab === 'payroll' && canSeeProfit) {
      setTab('employee salary / payroll');
    }
  }, [defaultTab, initialTab, canSeeProfit]);
  const tabs: Tab[] = [
    'dashboard',
    'sales report',
    'pending payments',
    ...(canSeeProfit ? ['employee salary / payroll' as const, 'admin p&l' as const] : []),
    'chart of accounts', 'journals', 'reports', 'bank', 'expenses', 'periods', 'assets', 'events',
  ];
  return (
    <div className="page">
      <PageHeader title="Finance" subtitle="Double-entry accounting, China/India consolidated sales & compliance" />
      <div className="card" style={{ display: 'flex', gap: 6, marginBottom: 12, flexWrap: 'wrap' }}>
        {tabs.map((t) => (
          <Button key={t} small variant={tab === t ? 'primary' : 'ghost'} onClick={() => setTab(t)}>
            {t === 'admin p&l' ? 'Admin P&L' : t === 'employee salary / payroll' ? 'Employee Salary / Payroll' : t[0].toUpperCase() + t.slice(1)}
          </Button>
        ))}
      </div>
      {tab === 'dashboard' && <Dashboard />}
      {tab === 'sales report' && <SalesReportTab initialPreset={initialPreset || 'today'} />}
      {tab === 'pending payments' && <PendingPaymentsTab />}
      {tab === 'employee salary / payroll' && canSeeProfit && <PayrollTab />}
      {tab === 'admin p&l' && canSeeProfit && <AdminProfitTab />}
      {tab === 'chart of accounts' && <ChartOfAccounts />}
      {tab === 'journals' && <Journals />}
      {tab === 'reports' && <Reports />}
      {tab === 'bank' && <Bank />}
      {tab === 'expenses' && <Expenses />}
      {tab === 'periods' && <Periods />}
      {tab === 'assets' && <Assets />}
      {tab === 'events' && <Events />}
    </div>
  );
}

type Tab = 'dashboard' | 'sales report' | 'pending payments' | 'employee salary / payroll' | 'admin p&l' | 'chart of accounts' | 'journals' | 'reports' | 'bank'
  | 'expenses' | 'periods' | 'assets' | 'events';

const today = () => new Date().toISOString().slice(0, 10);
const fyStart = () => {
  const d = new Date();
  const y = d.getMonth() + 1 >= 4 ? d.getFullYear() : d.getFullYear() - 1;
  return `${y}-04-01`;
};

function Dashboard() {
  const [range, setRange] = useState({ from: fyStart(), to: today() });
  const dash = useQuery({
    queryKey: ['fin-dash', range], queryFn: () => accountingApi.dashboard(range),
  });
  if (dash.isLoading) return <Spinner />;
  if (dash.isError) return <ErrorState message={(dash.error as Error).message} />;
  const d = dash.data! as Record<string, never>;
  const cards: [string, unknown, string?][] = [
    ['Cash balance', d['cashBalance']], ['Bank balance', d['bankBalance']],
    ['Receivables', d['receivables'], 'invoiced, not collected'], ['Payables', d['payables'], 'owed to suppliers'],
    ['Revenue (period)', d['revenue'], 'invoiced ≠ collected cash'], ['Expenses (period)', d['expenses']],
    ['Gross profit', d['grossProfit']], ['Net profit', d['netProfit'], 'accrual, not cash'],
  ];
  const period = d['currentPeriod'] as { fyLabel: string; name: string; status: string } | null;
  const recon = (d['bankReconciliation'] ?? []) as { status: string; lines: number }[];
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="From"><Input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} /></Field>
        <Field label="To"><Input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} /></Field>
        {period && (
          <div style={{ marginLeft: 'auto', fontSize: 'var(--text-sm)' }}>
            Current period <Badge tone={period.status === 'OPEN' ? 'success' : 'danger'}>
              {period.fyLabel} {period.name} · {period.status}</Badge>
          </div>
        )}
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 8 }}>
        {cards.map(([label, v, note]) => (
          <div key={label} className="card" style={{ padding: '10px 12px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
            <div style={{ fontWeight: 700 }}>{formatInr(Number(v ?? 0))}</div>
            {note && <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{note}</div>}
          </div>
        ))}
      </div>
      <div>
        <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>Bank reconciliation status</h3>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 8 }}>
          {recon.length === 0 && <div className="card" style={{ padding: '8px 12px' }}>No statements imported</div>}
          {recon.map((r) => (
            <div key={r.status} className="card" style={{ padding: '8px 12px' }}>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{r.status}</div>
              <div style={{ fontWeight: 700 }}>{r.lines}</div>
            </div>
          ))}
        </div>
      </div>
      <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
        Generated {new Date(String(d['generatedAt'])).toLocaleString('en-IN')}
      </div>
    </div>
  );
}

function ChartOfAccounts() {
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [ledgerFor, setLedgerFor] = useState<string | null>(null);
  const accounts = useQuery({ queryKey: ['fin-coa'], queryFn: () => accountingApi.accounts(true) });
  const deactivate = useMutation({
    mutationFn: (id: string) => accountingApi.updateAccount(id, { active: false }),
    onSuccess: () => { toast('success', 'Account deactivated'); void qc.invalidateQueries({ queryKey: ['fin-coa'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = accounts.data ?? [];
  return (
    <>
      <div style={{ marginBottom: 10 }}><Button onClick={() => setCreating(true)}>+ New account</Button></div>
      {accounts.isLoading && <Spinner />}
      {rows.length === 0 && !accounts.isLoading && <EmptyState title="Chart of accounts is empty" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Name</th><th>Type</th><th>Flags</th><th></th></tr></thead>
            <tbody>
              {rows.map((a) => (
                <tr key={a.id} style={{ opacity: a.active ? 1 : 0.5 }}>
                  <td style={{ fontWeight: 600 }}>{a.code}</td>
                  <td>{a.name}</td>
                  <td><Badge tone="muted">{a.accountType}</Badge></td>
                  <td>
                    {a.group && <Badge tone="muted">group</Badge>}{' '}
                    {a.system && <Badge tone="warning">system</Badge>}
                    {!a.active && <Badge tone="danger">inactive</Badge>}
                  </td>
                  <td>
                    <Button small variant="secondary" onClick={() => setLedgerFor(a.id)}>Ledger</Button>{' '}
                    {!a.group && a.active && !a.system && (
                      <Button small variant="ghost" onClick={() => deactivate.mutate(a.id)}>Deactivate</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {creating && <NewAccount onClose={() => setCreating(false)} accounts={rows}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['fin-coa'] }); }} />}
      {ledgerFor && <LedgerModal accountId={ledgerFor} accounts={rows} onClose={() => setLedgerFor(null)} />}
    </>
  );
}

function NewAccount({ onClose, onSaved, accounts }: { onClose: () => void; onSaved: () => void; accounts: { id: string; code: string; name: string; group: boolean }[] }) {
  const [form, setForm] = useState({ code: '', name: '', accountType: 'ASSET', parentId: '', description: '' });
  const save = useMutation({
    mutationFn: () => accountingApi.createAccount({
      ...form, parentId: form.parentId || undefined,
    }),
    onSuccess: () => { toast('success', 'Account created'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const groups = accounts.filter((a) => a.group);
  return (
    <Modal open title="New chart of accounts entry" onClose={onClose}>
      <Field label="Code (4 digits)"><Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} placeholder="5213" /></Field>
      <Field label="Name"><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
      <Field label="Type">
        <Select value={form.accountType} onChange={(e) => setForm({ ...form, accountType: e.target.value, parentId: '' })}>
          {['ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE'].map((t) => <option key={t}>{t}</option>)}
        </Select>
      </Field>
      <Field label="Parent group (optional)">
        <Select value={form.parentId} onChange={(e) => setForm({ ...form, parentId: e.target.value })}>
          <option value="">— none —</option>
          {groups.filter((g) => g.code.startsWith(form.accountType === 'ASSET' ? '1' : form.accountType === 'LIABILITY' ? '2' : form.accountType === 'EQUITY' ? '3' : form.accountType === 'INCOME' ? '4' : '5')).map((g) => (
            <option key={g.id} value={g.id}>{g.code} {g.name}</option>
          ))}
        </Select>
      </Field>
      <Field label="Description"><Input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending}>Create</Button>
      </div>
    </Modal>
  );
}

function LedgerModal({ accountId, accounts, onClose }: { accountId: string; accounts: { id: string; code: string; name: string }[]; onClose: () => void }) {
  const acc = accounts.find((a) => a.id === accountId);
  const [range, setRange] = useState({ from: fyStart(), to: today() });
  const ledger = useQuery({
    queryKey: ['fin-ledger', accountId, range],
    queryFn: () => accountingApi.accountLedger(accountId, range.from, range.to),
  });
  return (
    <Modal open title={`Ledger — ${acc?.code ?? ''} ${acc?.name ?? ''}`} onClose={onClose}>
      <div style={{ display: 'flex', gap: 8, marginBottom: 8 }}>
        <Field label="From"><Input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} /></Field>
        <Field label="To"><Input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} /></Field>
      </div>
      {ledger.isLoading && <Spinner />}
      {ledger.isError && <ErrorState message={(ledger.error as Error).message} />}
      {ledger.data && (
        <>
          <div style={{ display: 'flex', gap: 12, marginBottom: 8, fontSize: 'var(--text-sm)' }}>
            <span>Opening <b>{formatInr(ledger.data.openingBalance)}</b></span>
            <span>Dr <b>{formatInr(ledger.data.periodDebit)}</b></span>
            <span>Cr <b>{formatInr(ledger.data.periodCredit)}</b></span>
            <span>Closing <b>{formatInr(ledger.data.closingBalance)}</b></span>
          </div>
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Date</th><th>Voucher</th><th>Description</th><th style={{ textAlign: 'right' }}>Debit</th><th style={{ textAlign: 'right' }}>Credit</th><th style={{ textAlign: 'right' }}>Running</th></tr></thead>
              <tbody>
                {ledger.data.rows.length === 0 && <tr><td colSpan={6}>No movements in range</td></tr>}
                {ledger.data.rows.map((r, i) => (
                  <tr key={i}>
                    <td>{String(r['entry_date'])}</td>
                    <td>{String(r['voucher_no'])}</td>
                    <td>{String(r['narration'] ?? '')}</td>
                    <td style={{ textAlign: 'right' }}>{formatInr(Number(r['debit']))}</td>
                    <td style={{ textAlign: 'right' }}>{formatInr(Number(r['credit']))}</td>
                    <td style={{ textAlign: 'right', fontWeight: 600 }}>{formatInr(Number(r['runningBalance']))}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        </>
      )}
    </Modal>
  );
}

// ---------------------------------------------------------------- journals

function Journals() {
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [status, setStatus] = useState('');
  const journals = useQuery({
    queryKey: ['fin-journals', status],
    queryFn: () => accountingApi.journals({ status: status || undefined }),
  });
  const act = useMutation({
    mutationFn: ({ id, action, reason }: { id: string; action: string; reason?: string }) => {
      if (action === 'submit') return accountingApi.submitJournal(id);
      if (action === 'approve') return accountingApi.approveJournal(id);
      if (action === 'reject') return accountingApi.rejectJournal(id, reason ?? '');
      if (action === 'post') return accountingApi.postJournal(id);
      return accountingApi.reverseJournal(id, reason ?? '');
    },
    onSuccess: (_r, v) => {
      toast('success', `Voucher ${v.action}`);
      void qc.invalidateQueries({ queryKey: ['fin-journals'] });
      void qc.invalidateQueries({ queryKey: ['fin-dash'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = journals.data?.content ?? [];
  return (
    <>
      <div style={{ display: 'flex', gap: 8, marginBottom: 10, alignItems: 'center' }}>
        <Button onClick={() => setCreating(true)}>+ New voucher</Button>
        <Select value={status} onChange={(e) => setStatus(e.target.value)} style={{ maxWidth: 220 }}>
          <option value="">All statuses</option>
          {['DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'POSTED', 'REVERSED', 'REJECTED'].map((s) => <option key={s}>{s}</option>)}
        </Select>
      </div>
      {journals.isLoading && <Spinner />}
      {rows.length === 0 && !journals.isLoading && <EmptyState title="No vouchers" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Voucher</th><th>Type</th><th>Date</th><th>Narration</th><th>Amount</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((v) => (
                <tr key={v.id}>
                  <td style={{ fontWeight: 600 }}>{v.voucherNo}</td>
                  <td><Badge tone="muted">{v.voucherType}</Badge></td>
                  <td>{v.voucherDate}</td>
                  <td style={{ maxWidth: 260, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{v.narration}</td>
                  <td>{formatInr(v.totalDebit)}</td>
                  <td><Badge tone={v.status === 'POSTED' ? 'success' : v.status === 'REJECTED' || v.status === 'REVERSED' ? 'danger' : 'muted'}>{v.status}</Badge></td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    {(v.status === 'DRAFT' || v.status === 'REJECTED') && <Button small onClick={() => act.mutate({ id: v.id, action: 'submit' })}>Submit</Button>}{' '}
                    {v.status === 'PENDING_APPROVAL' && <>
                      <Button small onClick={() => act.mutate({ id: v.id, action: 'approve' })}>Approve</Button>{' '}
                      <Button small variant="ghost" onClick={() => {
                        const reason = window.prompt('Rejection reason');
                        if (reason) act.mutate({ id: v.id, action: 'reject', reason });
                      }}>Reject</Button>{' '}
                    </>}
                    {v.status === 'APPROVED' && <Button small onClick={() => act.mutate({ id: v.id, action: 'post' })}>Post</Button>}{' '}
                    {v.status === 'POSTED' && <Button small variant="ghost" onClick={() => {
                      const reason = window.prompt('Reversal reason (required, audited)');
                      if (reason) act.mutate({ id: v.id, action: 'reverse', reason });
                    }}>Reverse</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {creating && <NewVoucher onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['fin-journals'] }); }} />}
    </>
  );
}

function NewVoucher({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const accounts = useQuery({ queryKey: ['fin-coa-posting'], queryFn: () => accountingApi.accounts(false) });
  const [form, setForm] = useState({ voucherType: 'JV', voucherDate: today(), referenceNo: '', narration: '' });
  const [lines, setLines] = useState([
    { accountCode: '', debit: '', credit: '', description: '' },
    { accountCode: '', debit: '', credit: '', description: '' },
  ]);
  const save = useMutation({
    mutationFn: () => accountingApi.createJournal({
      ...form,
      lines: lines.map((l) => ({ accountCode: l.accountCode, debit: l.debit || '0', credit: l.credit || '0', description: l.description || undefined })),
    }),
    onSuccess: () => { toast('success', 'Draft voucher created'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const posting = (accounts.data ?? []).filter((a) => !a.group);
  const dr = lines.reduce((s, l) => s + Number(l.debit || 0), 0);
  const cr = lines.reduce((s, l) => s + Number(l.credit || 0), 0);
  return (
    <Modal open title="New journal voucher" onClose={onClose}>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Type">
          <Select value={form.voucherType} onChange={(e) => setForm({ ...form, voucherType: e.target.value })}>
            {['JV', 'PV', 'RV', 'CV', 'OB'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Date"><Input type="date" value={form.voucherDate} onChange={(e) => setForm({ ...form, voucherDate: e.target.value })} /></Field>
        <Field label="Reference"><Input value={form.referenceNo} onChange={(e) => setForm({ ...form, referenceNo: e.target.value })} /></Field>
      </div>
      <Field label="Narration"><Input value={form.narration} onChange={(e) => setForm({ ...form, narration: e.target.value })} /></Field>
      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>Account code</th><th>Debit</th><th>Credit</th><th>Description</th><th></th></tr></thead>
          <tbody>
            {lines.map((l, i) => (
              <tr key={i}>
                <td>
                  <Select value={l.accountCode} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, accountCode: e.target.value } : x))}>
                    <option value="">— select —</option>
                    {posting.map((a) => <option key={a.id} value={a.code}>{a.code} {a.name}</option>)}
                  </Select>
                </td>
                <td><Input value={l.debit} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, debit: e.target.value, credit: '' } : x))} placeholder="0.00" /></td>
                <td><Input value={l.credit} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, credit: e.target.value, debit: '' } : x))} placeholder="0.00" /></td>
                <td><Input value={l.description} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, description: e.target.value } : x))} /></td>
                <td>{lines.length > 2 && <Button small variant="ghost" onClick={() => setLines(lines.filter((_, j) => j !== i))}>✕</Button>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>
      <div style={{ display: 'flex', gap: 12, marginTop: 8, alignItems: 'center' }}>
        <Button small variant="secondary" onClick={() => setLines([...lines, { accountCode: '', debit: '', credit: '', description: '' }])}>+ Line</Button>
        <span style={{ fontSize: 'var(--text-sm)' }}>
          Dr <b>{formatInr(dr)}</b> · Cr <b>{formatInr(cr)}</b>{' '}
          {dr !== cr && <Badge tone="danger">unbalanced</Badge>}
          {dr > 0 && dr === cr && <Badge tone="success">balanced</Badge>}
        </span>
        <div style={{ marginLeft: 'auto', display: 'flex', gap: 8 }}>
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button onClick={() => save.mutate()} disabled={save.isPending || dr === 0 || dr !== cr}>Create draft</Button>
        </div>
      </div>
    </Modal>
  );
}

// ---------------------------------------------------------------- reports

function Reports() {
  const [report, setReport] = useState<'trial-balance' | 'profit-loss' | 'balance-sheet' | 'cash-flow' | 'receivable-ageing' | 'payable-ageing' | 'inventory-valuation' | 'settlement-summary'>('trial-balance');
  const [range, setRange] = useState({ from: fyStart(), to: today() });
  const needsRange = !['receivable-ageing', 'payable-ageing', 'inventory-valuation'].includes(report);
  const q = useQuery({
    queryKey: ['fin-report', report, range],
    queryFn: () => {
      if (report === 'trial-balance') return accountingApi.trialBalance(range.from, range.to);
      if (report === 'profit-loss') return accountingApi.profitLoss(range.from, range.to);
      if (report === 'balance-sheet') return accountingApi.balanceSheet(range.to);
      if (report === 'cash-flow') return accountingApi.cashFlow(range.from, range.to);
      if (report === 'receivable-ageing') return accountingApi.receivableAgeing();
      if (report === 'payable-ageing') return accountingApi.payableAgeing();
      if (report === 'inventory-valuation') return accountingApi.inventoryValuation();
      return accountingApi.settlementSummary(range.from, range.to);
    },
  });
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="Report">
          <Select value={report} onChange={(e) => setReport(e.target.value as typeof report)}>
            {['trial-balance', 'profit-loss', 'balance-sheet', 'cash-flow', 'receivable-ageing',
              'payable-ageing', 'inventory-valuation', 'settlement-summary'].map((r) =>
              <option key={r}>{r.replaceAll('-', ' ')}</option>)}
          </Select>
        </Field>
        {needsRange && <>
          <Field label="From"><Input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} /></Field>
          <Field label="To"><Input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} /></Field>
        </>}
      </div>
      {q.isLoading && <Spinner />}
      {q.isError && <ErrorState message={(q.error as Error).message} />}
      {q.data && <ReportView report={report} data={q.data as Record<string, unknown>} />}
    </div>
  );
}

const money = (v: unknown) => formatInr(Number(v ?? 0));

function ReportView({ report, data }: { report: string; data: Record<string, unknown> }) {
  if (report === 'trial-balance') {
    const d = data as { rows: { code: string; name: string; openingDebit: number; openingCredit: number; periodDebit: number; periodCredit: number; closingDebit: number; closingCredit: number }[]; totals: Record<string, number>; balanced: boolean };
    return (
      <>
        <Badge tone={d.balanced ? 'success' : 'danger'}>{d.balanced ? 'Σ debit = Σ credit' : 'OUT OF BALANCE'}</Badge>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Account</th><th>Opening Dr</th><th>Opening Cr</th><th>Period Dr</th><th>Period Cr</th><th>Closing Dr</th><th>Closing Cr</th></tr></thead>
            <tbody>
              {d.rows.map((r) => (
                <tr key={r.code}>
                  <td style={{ fontWeight: 600 }}>{r.code}</td><td>{r.name}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.openingDebit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.openingCredit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.periodDebit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.periodCredit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.closingDebit)}</td>
                  <td style={{ textAlign: 'right' }}>{money(r.closingCredit)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      </>
    );
  }
  if (report === 'profit-loss') {
    const rows: [string, unknown][] = [
      ['Gross sales', data['grossSales']], ['Sales returns', data['salesReturns']],
      ['Sales discounts', data['salesDiscounts']], ['Net revenue', data['netRevenue']],
      ['Cost of goods sold', data['costOfGoodsSold']], ['Gross profit', data['grossProfit']],
      ['Operating expenses', data['operatingExpenses']], ['Other income', data['otherIncome']],
      ['Net profit / loss', data['netProfit']],
    ];
    return (
      <div className="card" style={{ padding: 14, maxWidth: 480 }}>
        {rows.map(([k, v]) => (
          <div key={k} style={{ display: 'flex', justifyContent: 'space-between', padding: '4px 0', fontWeight: k.includes('Net') || k.includes('Gross') ? 700 : 400 }}>
            <span>{k}</span><span>{money(v)}</span>
          </div>
        ))}
        <div style={{ marginTop: 8, fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
          {String(data['generatedAt'])}
        </div>
      </div>
    );
  }
  if (report === 'balance-sheet' || report === 'cash-flow') {
    const groups: [string, unknown][] = report === 'balance-sheet'
      ? [['Current assets', data['currentAssets']], ['Non-current assets', data['nonCurrentAssets']],
        ['Total assets', data['totalAssets']], ['Current liabilities', data['currentLiabilities']],
        ['Long-term liabilities', data['longTermLiabilities']], ['Total liabilities', data['totalLiabilities']],
        ['Equity', data['equity']], ['Total equity', data['totalEquity']]]
      : [['Operating', data['operating']], ['Investing', data['investing']], ['Financing', data['financing']],
        ['Net change', data['netChange']], ['Opening cash & bank', data['openingCashAndBank']],
        ['Closing cash & bank', data['closingCashAndBank']]];
    return (
      <>
        {'balanced' in data && <Badge tone={data['balanced'] ? 'success' : 'danger'}>
          {data['balanced'] ? 'Assets = Liabilities + Equity' : `DIFFERENCE ${money(data['difference'])}`}</Badge>}
        <div style={{ display: 'grid', gap: 10 }}>
          {groups.map(([title, g]) => (
            <div key={title}>
              <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 4px' }}>{title}</h3>
              {Array.isArray(g) ? (
                <TableWrap>
                  <table className="erp-table">
                    <tbody>
                      {(g as Record<string, unknown>[]).length === 0
                        && <tr><td>— none —</td></tr>}
                      {(g as Record<string, unknown>[]).map((r, i) => (
                        <tr key={i}>
                          <td style={{ fontWeight: 600 }}>{String(r['code'] ?? '')}</td>
                          <td>{String(r['name'] ?? r['narration'] ?? '')}</td>
                          <td style={{ textAlign: 'right' }}>{money(r['amount'] ?? r['net'])}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </TableWrap>
              ) : (
                <div className="card" style={{ padding: '8px 12px', fontWeight: 700 }}>{money(g)}</div>
              )}
            </div>
          ))}
        </div>
      </>
    );
  }
  // ageing + valuation + settlement: generic key/value + rows table
  const rows = (data['rows'] ?? data['settlements'] ?? []) as Record<string, unknown>[];
  const buckets = data['buckets'] as Record<string, number> | undefined;
  return (
    <>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 8, marginBottom: 10 }}>
        {Object.entries(data).filter(([k, v]) => ['number', 'boolean', 'string'].includes(typeof v)
          && !['from', 'to', 'asOf', 'generatedAt'].includes(k)).slice(0, 8).map(([k, v]) => (
          <div key={k} className="card" style={{ padding: '8px 12px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{k}</div>
            <div style={{ fontWeight: 700 }}>{String(v)}</div>
          </div>
        ))}
      </div>
      {buckets && (
        <div style={{ display: 'flex', gap: 8, marginBottom: 10 }}>
          {Object.entries(buckets).map(([k, v]) => (
            <div key={k} className="card" style={{ padding: '8px 12px' }}>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{k}</div>
              <div style={{ fontWeight: 700 }}>{money(v)}</div>
            </div>
          ))}
        </div>
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <tbody>
              {rows.map((r, i) => (
                <tr key={i}>{Object.values(r).map((v, j) => <td key={j}>{typeof v === 'number' && j > 1 ? money(v) : String(v ?? '')}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {rows.length === 0 && <EmptyState title="No data in range" />}
    </>
  );
}

// ---------------------------------------------------------------- bank

function Bank() {
  const qc = useQueryClient();
  const [importing, setImporting] = useState(false);
  const accounts = useQuery({ queryKey: ['fin-bank'], queryFn: () => accountingApi.bankAccounts() });
  const rows = accounts.data ?? [];
  return (
    <>
      <div style={{ display: 'flex', gap: 8, marginBottom: 10 }}>
        <Button onClick={() => setImporting(true)}>Import statement (CSV)</Button>
      </div>
      {accounts.isLoading && <Spinner />}
      {rows.length === 0 && !accounts.isLoading && <EmptyState title="No cash/bank accounts" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Name</th><th>Kind</th><th>GL account</th><th>Bank / masked no.</th><th>GL balance</th></tr></thead>
            <tbody>
              {rows.map((b) => (
                <tr key={b.id}>
                  <td style={{ fontWeight: 600 }}>{b.name}</td>
                  <td><Badge tone={b.kind === 'BANK' ? 'muted' : 'warning'}>{b.kind}</Badge></td>
                  <td>{b.glCode} {b.glName}</td>
                  <td>{b.bankName ?? '—'} {b.accountNoMasked ?? ''}</td>
                  <td style={{ fontWeight: 700 }}>{formatInr(b.glBalance)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {importing && <StatementImport accounts={rows} onClose={() => setImporting(false)}
        onSaved={() => { setImporting(false); void qc.invalidateQueries({ queryKey: ['fin-bank'] }); }} />}
    </>
  );
}

function StatementImport({ accounts, onClose, onSaved }: { accounts: { id: string; name: string; kind: string }[]; onClose: () => void; onSaved: () => void }) {
  const [bankAccountId, setBankAccountId] = useState(accounts[0]?.id ?? '');
  const [fileName, setFileName] = useState('');
  const [csv, setCsv] = useState('');
  const [result, setResult] = useState<{ rowsParsed: number; rowsInserted: number; duplicatesSkipped: number } | null>(null);
  const run = useMutation({
    mutationFn: () => accountingApi.importStatement({ bankAccountId, fileName: fileName || 'statement.csv', csv }),
    onSuccess: (r) => { setResult(r); toast('success', `Imported ${r.rowsInserted} lines (${r.duplicatesSkipped} duplicates skipped)`); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Import bank statement (CSV)" onClose={onClose}>
      <Field label="Bank account">
        <Select value={bankAccountId} onChange={(e) => setBankAccountId(e.target.value)}>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.name} ({a.kind})</option>)}
        </Select>
      </Field>
      <Field label="File name"><Input value={fileName} onChange={(e) => setFileName(e.target.value)} placeholder="hdfc-2026-12.csv" /></Field>
      <Field label="CSV content (header: date,description,reference,amount — signed)">
        <textarea className="input" style={{ minHeight: 140, fontFamily: 'monospace' }} value={csv}
          onChange={(e) => setCsv(e.target.value)}
          placeholder={'date,description,reference,amount\n2026-12-15,UPI collection,REF-1,3800.00\n2026-12-16,Bank charges,CHG-9,-118.00'} />
      </Field>
      <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', marginBottom: 8 }}>
        Imported lines are matched against the bank GL ledger — statements never create accounting entries automatically.
      </div>
      {result && <div style={{ fontSize: 'var(--text-sm)' }}>Parsed {result.rowsParsed}, inserted {result.rowsInserted}, duplicates skipped {result.duplicatesSkipped}</div>}
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Close</Button>
        <Button onClick={() => run.mutate()} disabled={!bankAccountId || !csv || run.isPending}>Import</Button>
      </div>
    </Modal>
  );
}

// ---------------------------------------------------------------- expenses

function Expenses() {
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [status, setStatus] = useState('');
  const expenses = useQuery({ queryKey: ['fin-expenses', status], queryFn: () => accountingApi.expenses({ status: status || undefined }) });
  const accounts = useQuery({ queryKey: ['fin-coa-exp'], queryFn: () => accountingApi.accounts(false) });
  const banks = useQuery({ queryKey: ['fin-bank-exp'], queryFn: () => accountingApi.bankAccounts() });
  const act = useMutation({
    mutationFn: ({ id, action, reason, bankAccountId }: { id: string; action: string; reason?: string; bankAccountId?: string }) => {
      if (action === 'submit') return accountingApi.submitExpense(id);
      if (action === 'approve') return accountingApi.approveExpense(id);
      if (action === 'reject') return accountingApi.rejectExpense(id, reason ?? '');
      if (action === 'post') return accountingApi.postExpense(id);
      return accountingApi.payExpense(id, bankAccountId!);
    },
    onSuccess: (_r, v) => { toast('success', `Expense ${v.action}`); void qc.invalidateQueries({ queryKey: ['fin-expenses'] }); void qc.invalidateQueries({ queryKey: ['fin-dash'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = expenses.data?.content ?? [];
  const expenseAccounts = (accounts.data ?? []).filter((a) => a.accountType === 'EXPENSE' && !a.group);
  return (
    <>
      <div style={{ display: 'flex', gap: 8, marginBottom: 10, alignItems: 'center' }}>
        <Button onClick={() => setCreating(true)}>+ New expense</Button>
        <Select value={status} onChange={(e) => setStatus(e.target.value)} style={{ maxWidth: 220 }}>
          <option value="">All statuses</option>
          {['DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'POSTED', 'PARTIALLY_PAID', 'PAID', 'REJECTED'].map((s) => <option key={s}>{s}</option>)}
        </Select>
      </div>
      {expenses.isLoading && <Spinner />}
      {rows.length === 0 && !expenses.isLoading && <EmptyState title="No expenses" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>No.</th><th>Payee</th><th>Category</th><th>Date</th><th>Amount</th><th>Mode</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((e) => (
                <tr key={e.id}>
                  <td style={{ fontWeight: 600 }}>{e.expenseNo}</td>
                  <td>{e.payee ?? '—'}</td>
                  <td>{e.category ?? '—'}</td>
                  <td>{e.expenseDate}</td>
                  <td>{formatInr(e.amount)}</td>
                  <td><Badge tone="muted">{e.paymentMode}</Badge></td>
                  <td><Badge tone={e.status === 'PAID' || e.status === 'POSTED' ? 'success' : e.status === 'REJECTED' ? 'danger' : 'muted'}>{e.status}</Badge></td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    {(e.status === 'DRAFT' || e.status === 'REJECTED') && <Button small onClick={() => act.mutate({ id: e.id, action: 'submit' })}>Submit</Button>}{' '}
                    {e.status === 'PENDING_APPROVAL' && <>
                      <Button small onClick={() => act.mutate({ id: e.id, action: 'approve' })}>Approve</Button>{' '}
                      <Button small variant="ghost" onClick={() => { const r = window.prompt('Rejection reason'); if (r) act.mutate({ id: e.id, action: 'reject', reason: r }); }}>Reject</Button>{' '}
                    </>}
                    {e.status === 'APPROVED' && <Button small onClick={() => act.mutate({ id: e.id, action: 'post' })}>Post</Button>}{' '}
                    {e.status === 'POSTED' && <Button small variant="ghost" onClick={() => {
                      const bank = banks.data?.[0];
                      if (bank) act.mutate({ id: e.id, action: 'pay', bankAccountId: bank.id });
                    }}>Pay</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {creating && <NewExpense accounts={expenseAccounts} banks={banks.data ?? []}
        onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['fin-expenses'] }); }} />}
    </>
  );
}

function NewExpense({ accounts, banks, onClose, onSaved }: {
  accounts: { id: string; code: string; name: string }[]; banks: { id: string; name: string; kind: string }[];
  onClose: () => void; onSaved: () => void;
}) {
  const [form, setForm] = useState({ category: '', accountId: '', payee: '', amount: '', paymentMode: 'CREDIT', bankAccountId: '', expenseDate: today(), description: '' });
  const save = useMutation({
    mutationFn: () => accountingApi.createExpense({
      ...form,
      bankAccountId: form.bankAccountId || undefined,
      amount: form.amount,
    }),
    onSuccess: () => { toast('success', 'Expense created (draft)'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New expense" onClose={onClose}>
      <Field label="Expense account">
        <Select value={form.accountId} onChange={(e) => setForm({ ...form, accountId: e.target.value })}>
          <option value="">— select —</option>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
        </Select>
      </Field>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Payee"><Input value={form.payee} onChange={(e) => setForm({ ...form, payee: e.target.value })} /></Field>
        <Field label="Category"><Input value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} /></Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Amount (₹)"><Input value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} placeholder="0.00" /></Field>
        <Field label="Date"><Input type="date" value={form.expenseDate} onChange={(e) => setForm({ ...form, expenseDate: e.target.value })} /></Field>
      </div>
      <Field label="Payment mode">
        <Select value={form.paymentMode} onChange={(e) => setForm({ ...form, paymentMode: e.target.value })}>
          {['CREDIT', 'CASH', 'BANK'].map((m) => <option key={m}>{m}</option>)}
        </Select>
      </Field>
      {(form.paymentMode === 'CASH' || form.paymentMode === 'BANK') && (
        <Field label="Cash/bank account">
          <Select value={form.bankAccountId} onChange={(e) => setForm({ ...form, bankAccountId: e.target.value })}>
            <option value="">— select —</option>
            {banks.map((b) => <option key={b.id} value={b.id}>{b.name} ({b.kind})</option>)}
          </Select>
        </Field>
      )}
      <Field label="Description"><Input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending || !form.accountId || !form.amount}>Create</Button>
      </div>
    </Modal>
  );
}

// ------------------------------------------------------- periods/assets/events

function Periods() {
  const qc = useQueryClient();
  const periods = useQuery({ queryKey: ['fin-periods'], queryFn: () => accountingApi.periods() });
  const close = useMutation({
    mutationFn: (id: string) => accountingApi.closePeriod(id),
    onSuccess: () => { toast('success', 'Period closed'); void qc.invalidateQueries({ queryKey: ['fin-periods'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const reopen = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => accountingApi.reopenPeriod(id, reason),
    onSuccess: () => { toast('success', 'Period reopened (audited)'); void qc.invalidateQueries({ queryKey: ['fin-periods'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = periods.data ?? [];
  let fy = '';
  return (
    <>
      {periods.isLoading && <Spinner />}
      {rows.length === 0 && !periods.isLoading && <EmptyState title="No periods yet — they are created when the first posting happens" />}
      {rows.map((p) => {
        const header = p.fyLabel !== fy;
        fy = p.fyLabel;
        return (
          <div key={p.id}>
            {header && <h3 style={{ fontSize: 'var(--text-sm)', margin: '12px 0 6px' }}>{p.fyLabel}</h3>}
            <div className="card" style={{ padding: '8px 12px', display: 'flex', gap: 10, alignItems: 'center', marginBottom: 6, flexWrap: 'wrap' }}>
              <b>{p.periodName}</b>
              <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{p.startDate} → {p.endDate}</span>
              <Badge tone={p.status === 'OPEN' ? 'success' : 'danger'}>{p.status}</Badge>
              {p.status === 'OPEN'
                ? <Button small variant="ghost" onClick={() => close.mutate(p.id)}>Close</Button>
                : <Button small variant="ghost" onClick={() => {
                  const r = window.prompt('Reopening reason (required, audited)');
                  if (r) reopen.mutate({ id: p.id, reason: r });
                }}>Reopen</Button>}
            </div>
          </div>
        );
      })}
    </>
  );
}

function Assets() {
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [depMonth, setDepMonth] = useState(today().slice(0, 8) + '01');
  const assets = useQuery({ queryKey: ['fin-assets'], queryFn: () => accountingApi.assets() });
  const accounts = useQuery({ queryKey: ['fin-coa-asset'], queryFn: () => accountingApi.accounts(false) });
  const schedule = (id: string) => accountingApi.generateSchedule(id);
  const gen = useMutation({
    mutationFn: schedule,
    onSuccess: (r) => { toast('success', `${r.generated} draft rows generated`); void qc.invalidateQueries(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const postDep = useMutation({
    mutationFn: (periodStart: string) => accountingApi.postDepreciation(periodStart),
    onSuccess: (r) => { toast('success', `Depreciation ${r.voucherNo} posted — ${r.assets} assets, total ${formatInr(r.total)}`); void qc.invalidateQueries(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = assets.data ?? [];
  const assetAccounts = (accounts.data ?? []).filter((a) => a.accountType === 'ASSET' && !a.group && !a.system);
  return (
    <>
      <div className="card" style={{ display: 'flex', gap: 8, marginBottom: 10, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Button onClick={() => setCreating(true)}>+ New fixed asset</Button>
        <Field label="Depreciation month">
          <Input type="date" value={depMonth} onChange={(e) => setDepMonth(e.target.value)} />
        </Field>
        <Button variant="secondary" onClick={() => postDep.mutate(depMonth)}
          disabled={postDep.isPending}>Post depreciation</Button>
      </div>
      {assets.isLoading && <Spinner />}
      {rows.length === 0 && !assets.isLoading && <EmptyState title="No fixed assets" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Name</th><th>Category</th><th>Purchase</th><th>Value</th><th>Life</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((a) => (
                <tr key={a.id}>
                  <td style={{ fontWeight: 600 }}>{a.assetCode}</td>
                  <td>{a.name}</td>
                  <td>{a.category ?? '—'}</td>
                  <td>{a.purchaseDate}</td>
                  <td>{formatInr(a.purchaseValue)}</td>
                  <td>{a.usefulLifeMonths} mo</td>
                  <td><Badge tone="muted">{a.status}</Badge></td>
                  <td><Button small variant="secondary" onClick={() => gen.mutate(a.id)}>Schedule</Button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {creating && <NewAsset accounts={assetAccounts} onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['fin-assets'] }); }} />}
    </>
  );
}
function NewAsset({ accounts, onClose, onSaved }: {
  accounts: { id: string; code: string; name: string }[]; onClose: () => void; onSaved: () => void;
}) {
  const [form, setForm] = useState({
    assetCode: '', name: '', category: '', glAccountId: '',
    purchaseDate: today(), purchaseValue: '', residualValue: '0', usefulLifeMonths: '60', location: '',
  });
  const save = useMutation({
    mutationFn: () => accountingApi.createAsset(form),
    onSuccess: () => { toast('success', 'Asset registered'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New fixed asset" onClose={onClose}>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Asset code"><Input value={form.assetCode} onChange={(e) => setForm({ ...form, assetCode: e.target.value })} placeholder="FA-001" /></Field>
        <Field label="Name"><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
      </div>
      <Field label="GL account">
        <Select value={form.glAccountId} onChange={(e) => setForm({ ...form, glAccountId: e.target.value })}>
          <option value="">— select —</option>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
        </Select>
      </Field>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Purchase date"><Input type="date" value={form.purchaseDate} onChange={(e) => setForm({ ...form, purchaseDate: e.target.value })} /></Field>
        <Field label="Value (₹)"><Input value={form.purchaseValue} onChange={(e) => setForm({ ...form, purchaseValue: e.target.value })} /></Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Residual (₹)"><Input value={form.residualValue} onChange={(e) => setForm({ ...form, residualValue: e.target.value })} /></Field>
        <Field label="Life (months)"><Input value={form.usefulLifeMonths} onChange={(e) => setForm({ ...form, usefulLifeMonths: e.target.value })} /></Field>
      </div>
      <Field label="Location"><Input value={form.location} onChange={(e) => setForm({ ...form, location: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending || !form.assetCode || !form.glAccountId || !form.purchaseValue}>Create</Button>
      </div>
    </Modal>
  );
}

function Events() {
  const qc = useQueryClient();
  const stats = useQuery({ queryKey: ['fin-events-stats'], queryFn: () => accountingApi.eventStats(), refetchInterval: 30000 });
  const events = useQuery({ queryKey: ['fin-events'], queryFn: () => accountingApi.events(), refetchInterval: 30000 });
  const process = useMutation({
    mutationFn: () => accountingApi.processEvents(),
    onSuccess: (r) => { toast('success', `${r.posted} vouchers posted`); void qc.invalidateQueries({ queryKey: ['fin-events'] }); void qc.invalidateQueries({ queryKey: ['fin-events-stats'] }); void qc.invalidateQueries({ queryKey: ['fin-dash'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const requeue = useMutation({
    mutationFn: (id: string) => accountingApi.requeueEvent(id),
    onSuccess: () => { toast('success', 'Event requeued'); void qc.invalidateQueries({ queryKey: ['fin-events'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const s = stats.data;
  const items = events.data?.items ?? [];
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
        <Button onClick={() => process.mutate()} disabled={process.isPending}>Process outbox now</Button>
        <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
          The scheduler drains automatically every 15s; source events post exactly once.
        </span>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 8 }}>
        {(s?.byStatus ?? []).map((r) => (
          <div key={r.status} className="card" style={{ padding: '8px 12px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{r.status}</div>
            <div style={{ fontWeight: 700 }}>{r.count}</div>
          </div>
        ))}
      </div>
      {events.isLoading && <Spinner />}
      {items.length === 0 && !events.isLoading && <EmptyState title="No pending accounting events" />}
      {items.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Source</th><th>Event</th><th>Status</th><th>Attempts</th><th>Error</th><th>Created</th><th></th></tr></thead>
            <tbody>
              {items.map((e) => (
                <tr key={e.id}>
                  <td><Badge tone="muted">{e.sourceType}</Badge></td>
                  <td>{e.eventType}</td>
                  <td><Badge tone={e.status === 'PROCESSED' || e.status === 'PENDING' ? 'success' : e.status === 'DEAD_LETTER' ? 'danger' : 'muted'}>{e.status}</Badge></td>
                  <td>{e.attempts}</td>
                  <td style={{ maxWidth: 240, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{e.lastError ?? '—'}</td>
                  <td>{new Date(e.createdAt).toLocaleString('en-IN')}</td>
                  <td>{(e.status === 'FAILED' || e.status === 'DEAD_LETTER')
                    && <Button small onClick={() => requeue.mutate(e.id)}>Requeue</Button>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}

function SalesReportTab({ initialPreset }: { initialPreset: string }) {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [preset, setPreset] = useState(initialPreset);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const reportQ = useQuery({
    queryKey: ['finance-sales-report', preset, from, to],
    queryFn: () => gelaxApi.financeSalesReport({ preset, from: preset === 'custom' ? from : undefined, to: preset === 'custom' ? to : undefined }),
  });

  const posSettingsQ = useQuery({
    queryKey: ['pos-settings'],
    queryFn: posApi.settings,
    enabled: hasPermission('POS_ACCESS'),
  });

  const toggleGst = useMutation({
    mutationFn: (enabled: boolean) => gelaxApi.togglePosGst(enabled),
    onSuccess: (res) => {
      toast('success', `POS GST turned ${res.gstEnabled ? 'ON' : 'OFF'}`);
      void queryClient.invalidateQueries({ queryKey: ['pos-settings'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed to toggle GST'),
  });

  const presets = [
    ['today', 'Today'],
    ['yesterday', 'Yesterday'],
    ['last7', 'Last 7 Days'],
    ['last30', 'Last 30 Days'],
    ['thisMonth', 'This Month'],
    ['previousMonth', 'Previous Month'],
    ['custom', 'Custom'],
  ];

  const d = reportQ.data;

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div className="card" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', alignItems: 'center' }}>
          {presets.map(([k, label]) => (
            <Button key={k} small variant={preset === k ? 'primary' : 'secondary'} onClick={() => setPreset(k)}>
              {label}
            </Button>
          ))}
          {preset === 'custom' && (
            <>
              <Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} style={{ width: 150 }} />
              <Input type="date" value={to} onChange={(e) => setTo(e.target.value)} style={{ width: 150 }} />
            </>
          )}
        </div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          {hasPermission('POS_MANAGE_SETTINGS') && posSettingsQ.data && (
            <Button
              small
              variant={posSettingsQ.data.gstEnabled ? 'primary' : 'secondary'}
              disabled={toggleGst.isPending}
              onClick={() => toggleGst.mutate(!posSettingsQ.data.gstEnabled)}
            >
              POS GST: {posSettingsQ.data.gstEnabled ? 'ON' : 'OFF'} (Toggle)
            </Button>
          )}
          <Button small variant="secondary" onClick={() => window.print()}>Generate Daily Report PDF</Button>
        </div>
      </div>

      {reportQ.isLoading && <Spinner label="Loading consolidated sales report" />}
      {reportQ.isError && <ErrorState message={(reportQ.error as Error).message} />}

      {d && (
        <>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10 }}>
            <div className="card" style={{ background: '#202124', color: '#fff' }}>
              <div style={{ fontSize: 12, color: '#A8AEA7' }}>Total Sales ({d.from} to {d.to})</div>
              <div style={{ fontSize: 24, fontWeight: 700, color: '#D9FF00', marginTop: 4 }}>{formatInr(Number(d.totalSales ?? 0))}</div>
              <div style={{ fontSize: 12, color: '#A8AEA7' }}>{d.totalCustomers ?? 0} buyers · {d.totalBills} invoices · {d.totalPairsSold} pairs</div>
            </div>
            <div className="card">
              <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>China Product Sales</div>
              <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(d.chinaSales ?? 0))}</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{d.chinaPairs} pairs sold</div>
            </div>
            <div className="card">
              <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>India Product Sales</div>
              <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(d.indiaSales ?? 0))}</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{d.indiaPairs} pairs sold</div>
            </div>
            <div className="card">
              <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Collected vs Pending</div>
              <div style={{ fontSize: 20, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(d.paidAmount ?? 0))}</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Pending: {formatInr(Number(d.pendingAmount ?? 0))} · GST: {formatInr(Number(d.gstTotal ?? 0))}</div>
            </div>
          </div>

          {(d.byChannel ?? []).length > 0 && (
            <div className="card" style={{ overflowX: 'auto' }}>
              <h3 style={{ fontSize: 15, marginBottom: 10 }}>Channel-wise Sales Breakdown</h3>
              <table className="table">
                <thead>
                  <tr>
                    <th>Channel</th>
                    <th style={{ textAlign: 'right' }}>Customers / Buyers</th>
                    <th style={{ textAlign: 'right' }}>Invoices</th>
                    <th style={{ textAlign: 'right' }}>Pairs Sold</th>
                    <th style={{ textAlign: 'right' }}>Sales</th>
                  </tr>
                </thead>
                <tbody>
                  {(d.byChannel ?? []).map((ch: any) => (
                    <tr key={ch.channel}>
                      <td style={{ fontWeight: 600 }}>{ch.channel}</td>
                      <td style={{ textAlign: 'right' }}>{ch.customers ?? 0}</td>
                      <td style={{ textAlign: 'right' }}>{ch.invoices ?? 0}</td>
                      <td style={{ textAlign: 'right' }}>{ch.pairs ?? 0}</td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{formatInr(Number(ch.amount ?? 0))}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          <div className="card" style={{ overflowX: 'auto' }}>
            <h3 style={{ fontSize: 15, marginBottom: 10 }}>Invoices ({(d.invoices ?? []).length})</h3>
            <table className="table">
              <thead>
                <tr>
                  <th>Invoice</th>
                  <th>Channel</th>
                  <th>Date</th>
                  <th>Customer</th>
                  <th>Origin</th>
                  <th style={{ textAlign: 'right' }}>Pairs</th>
                  <th style={{ textAlign: 'right' }}>Total</th>
                  <th style={{ textAlign: 'right' }}>Paid</th>
                  <th style={{ textAlign: 'right' }}>Balance</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {(d.invoices ?? []).length === 0 ? (
                  <tr><td colSpan={10} style={{ textAlign: 'center', padding: 24, color: 'var(--ink-muted)' }}>No sales recorded in this period.</td></tr>
                ) : (d.invoices ?? []).map((inv: any) => (
                  <tr key={inv.invoiceNo}>
                    <td style={{ fontWeight: 600 }}>{inv.invoiceNo}</td>
                    <td>{inv.channel}</td>
                    <td>{inv.date}</td>
                    <td>{inv.customerName}</td>
                    <td>{(inv.origins ?? []).join(', ')}</td>
                    <td style={{ textAlign: 'right' }}>{inv.pairs}</td>
                    <td style={{ textAlign: 'right', fontWeight: 600 }}>{formatInr(Number(inv.totalAmount ?? 0))}</td>
                    <td style={{ textAlign: 'right' }}>{formatInr(Number(inv.paidAmount ?? 0))}</td>
                    <td style={{ textAlign: 'right' }}>{formatInr(Number(inv.balanceDue ?? 0))}</td>
                    <td><Badge tone={inv.paymentStatus === 'PAID' ? 'success' : 'warning'}>{inv.paymentStatus}</Badge></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  );
}

function AdminProfitTab() {
  const [preset, setPreset] = useState('thisMonth');
  const sumQ = useQuery({
    queryKey: ['admin-profit-summary', preset],
    queryFn: () => gelaxApi.adminProfitabilitySummary({ preset }),
  });
  const prodQ = useQuery({
    queryKey: ['admin-profit-products', preset],
    queryFn: () => gelaxApi.adminProductProfitability({ preset }),
  });

  if (sumQ.isLoading) return <Spinner label="Loading confidential Admin P&L" />;
  if (sumQ.isError) return <ErrorState message={(sumQ.error as Error).message} />;

  const s = sumQ.data;
  const rows = prodQ.data ?? [];

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div className="card" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
          {[['today', 'Today'], ['last7', 'Last 7 Days'], ['thisMonth', 'This Month'], ['previousMonth', 'Previous Month']].map(([k, l]) => (
            <Button key={k} small variant={preset === k ? 'primary' : 'secondary'} onClick={() => setPreset(k)}>{l}</Button>
          ))}
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <a href={`/api/v1/admin/profitability/export.csv?preset=${preset}`} className="btn btn-secondary btn-sm" style={{ textDecoration: 'none' }}>
            Export Confidential CSV
          </a>
          <Button small variant="secondary" onClick={() => window.print()}>Print / PDF</Button>
        </div>
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(175px, 1fr))', gap: 10 }}>
        <div className="card" style={{ background: '#202124', color: '#fff' }}>
          <div style={{ fontSize: 12, color: '#A8AEA7' }}>Net Profit</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: '#D9FF00', marginTop: 4 }}>{formatInr(Number(s.netProfit ?? 0))}</div>
          <div style={{ fontSize: 12, color: '#A8AEA7' }}>Gross Margin: {s.grossMarginPct}%</div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Net Revenue / COGS</div>
          <div style={{ fontSize: 20, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(s.netRevenue ?? 0))}</div>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>COGS: {formatInr(Number(s.cogs ?? 0))}</div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Gross Profit / Expenses</div>
          <div style={{ fontSize: 20, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(s.grossProfit ?? 0))}</div>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
            Salaries: {formatInr(Number(s.salaryExpenses ?? 0))} · Other: {formatInr(Number(s.otherExpenses ?? 0))}
          </div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Payroll &amp; Inventory Valuation</div>
          <div style={{ fontSize: 20, fontWeight: 700, marginTop: 4 }}>{formatInr(Number(s.inventoryValuation ?? 0))}</div>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
            Pending Salaries: {formatInr(Number(s.pendingSalaries ?? 0))} ({s.activeEmployees ?? 0} staff)
          </div>
        </div>
      </div>

      <div className="card" style={{ overflowX: 'auto' }}>
        <h3 style={{ fontSize: 15, marginBottom: 10 }}>Admin Product Profitability</h3>
        <table className="table">
          <thead>
            <tr>
              <th>Code</th>
              <th>Product / Model</th>
              <th>Origin</th>
              <th style={{ textAlign: 'right' }}>Units Sold</th>
              <th style={{ textAlign: 'right' }}>Avg Cost</th>
              <th style={{ textAlign: 'right' }}>Avg Price</th>
              <th style={{ textAlign: 'right' }}>Revenue</th>
              <th style={{ textAlign: 'right' }}>COGS</th>
              <th style={{ textAlign: 'right' }}>Profit</th>
              <th style={{ textAlign: 'right' }}>Margin %</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.productCode}>
                <td style={{ fontFamily: 'monospace', fontWeight: 600 }}>{r.productCode}</td>
                <td>{r.productName} <span style={{ color: 'var(--ink-muted)', fontSize: 12 }}>({r.modelName})</span></td>
                <td>{r.origin}</td>
                <td style={{ textAlign: 'right' }}>{r.unitsSold}</td>
                <td style={{ textAlign: 'right' }}>{formatInr(Number(r.avgPurchaseCost ?? 0))}</td>
                <td style={{ textAlign: 'right' }}>{formatInr(Number(r.avgSellingPrice ?? 0))}</td>
                <td style={{ textAlign: 'right' }}>{formatInr(Number(r.revenue ?? 0))}</td>
                <td style={{ textAlign: 'right' }}>{formatInr(Number(r.cogs ?? 0))}</td>
                <td style={{ textAlign: 'right', fontWeight: 700 }}>{formatInr(Number(r.profit ?? 0))}</td>
                <td style={{ textAlign: 'right' }}>{r.marginPct}%</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

function PendingPaymentsTab() {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [q, setQ] = useState('');

  const listQ = useQuery({
    queryKey: ['finance-pending-payments', from, to, q],
    queryFn: () => gelaxApi.pendingPayments({ from: from || undefined, to: to || undefined, q: q || undefined }),
  });

  const rows = listQ.data ?? [];

  const whatsappUrl = (r: any) => {
    const digits = String(r.customerMobile || '').replace(/\D/g, '');
    const phone = digits.length === 10 ? `91${digits}` : digits;
    const msg = `Hello ${r.customerName}, reminder from GELAX ERP (Geeta Laxmi Enterprise) regarding Invoice ${r.invoiceNo} dated ${r.invoiceDate}. Pending balance: ${formatInr(Number(r.balanceDue ?? 0))}. Kindly share payment update. Thank you!`;
    return `https://wa.me/${phone}?text=${encodeURIComponent(msg)}`;
  };

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div className="card" style={{ display: 'flex', gap: 10, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="Customer / Mobile / Invoice">
          <Input placeholder="Search..." value={q} onChange={(e) => setQ(e.target.value)} style={{ width: 220 }} />
        </Field>
        <Field label="From Date">
          <Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        </Field>
        <Field label="To Date">
          <Input type="date" value={to} onChange={(e) => setTo(e.target.value)} />
        </Field>
      </div>

      {listQ.isLoading && <Spinner label="Loading pending payments" />}
      {listQ.isError && <ErrorState message={(listQ.error as Error).message} />}

      {!listQ.isLoading && !listQ.isError && (
        <div className="card" style={{ overflowX: 'auto' }}>
          <h3 style={{ fontSize: 15, marginBottom: 10 }}>Pending Payments / Outstanding ({rows.length})</h3>
          <table className="table">
            <thead>
              <tr>
                <th>Customer</th>
                <th>Mobile</th>
                <th>Channel</th>
                <th>Invoice</th>
                <th>Date</th>
                <th style={{ textAlign: 'right' }}>Invoice Total</th>
                <th style={{ textAlign: 'right' }}>Received</th>
                <th style={{ textAlign: 'right' }}>Remaining Due</th>
                <th>Status</th>
                <th style={{ textAlign: 'right' }}>Days</th>
                <th style={{ textAlign: 'right' }}>Reminder</th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 ? (
                <tr><td colSpan={11} style={{ textAlign: 'center', padding: 24, color: 'var(--ink-muted)' }}>No pending payments found.</td></tr>
              ) : rows.map((r) => (
                <tr key={r.invoiceNo}>
                  <td style={{ fontWeight: 600 }}>{r.customerName}</td>
                  <td>{r.customerMobile || '—'}</td>
                  <td>{r.salesChannel}</td>
                  <td style={{ fontFamily: 'monospace', fontWeight: 600 }}>{r.invoiceNo}</td>
                  <td>{r.invoiceDate}</td>
                  <td style={{ textAlign: 'right' }}>{formatInr(Number(r.grandTotal ?? 0))}</td>
                  <td style={{ textAlign: 'right' }}>{formatInr(Number(r.paidTotal ?? 0))}</td>
                  <td style={{ textAlign: 'right', fontWeight: 700, color: 'var(--warning)' }}>{formatInr(Number(r.balanceDue ?? 0))}</td>
                  <td><Badge tone="warning">{r.paymentStatus}</Badge></td>
                  <td style={{ textAlign: 'right' }}>{r.daysOutstanding}d</td>
                  <td style={{ textAlign: 'right' }}>
                    {r.customerMobile ? (
                      <a
                        href={whatsappUrl(r)}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="btn btn-secondary btn-sm"
                        style={{ textDecoration: 'none' }}
                      >
                        Send WhatsApp Reminder
                      </a>
                    ) : (
                      <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>No mobile</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

const MONTH_NAMES = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
];

function PayrollTab() {
  const qc = useQueryClient();
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1);
  const [subTab, setSubTab] = useState<'monthly' | 'attendance' | 'employees' | 'history'>('monthly');
  const [attDate, setAttDate] = useState(today());
  const [workNotes, setWorkNotes] = useState<Record<string, string>>({});

  const [empModal, setEmpModal] = useState<any | null>(null);
  const [empForm, setEmpForm] = useState({
    fullName: '', mobile: '', department: '', designation: '', assignedArea: '', responsibilities: '', joiningDate: '',
    monthlySalary: '0', salaryPaymentDay: '5', preferredPaymentMethod: 'UPI', status: 'ACTIVE', notes: '',
  });

  const [payRow, setPayRow] = useState<any | null>(null);
  const [payForm, setPayForm] = useState({
    advanceDeduction: '0', otherDeduction: '0', payAmount: '0',
    paymentDate: today(), paymentMethod: 'UPI', referenceNo: '', notes: '',
  });
  const [lastReceipt, setLastReceipt] = useState<any | null>(null);

  const [histEmpId, setHistEmpId] = useState('');
  const [histStatus, setHistStatus] = useState('');

  const monthlyQ = useQuery({
    queryKey: ['payroll-monthly', year, month],
    queryFn: () => gelaxApi.monthlyPayroll(year, month),
  });
  const empsQ = useQuery({
    queryKey: ['payroll-employees'],
    queryFn: gelaxApi.payrollEmployees,
  });
  const histQ = useQuery({
    queryKey: ['payroll-history', histEmpId, year, month, histStatus],
    queryFn: () => gelaxApi.salaryHistory({ employeeId: histEmpId || undefined, year, month, status: histStatus || undefined }),
    enabled: subTab === 'history',
  });
  const attQ = useQuery({
    queryKey: ['payroll-attendance', attDate],
    queryFn: () => gelaxApi.payrollAttendance(attDate),
    enabled: subTab === 'attendance',
  });

  const markAtt = useMutation({
    mutationFn: (p: { employeeId: string; status: string; workSummary?: string }) =>
      gelaxApi.markAttendance({ employeeId: p.employeeId, attendanceDate: attDate, status: p.status, workSummary: p.workSummary }),
    onSuccess: () => {
      toast('success', 'Attendance saved');
      void qc.invalidateQueries({ queryKey: ['payroll-attendance', attDate] });
      void qc.invalidateQueries({ queryKey: ['payroll-monthly'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed to save attendance'),
  });

  const saveEmp = useMutation({
    mutationFn: () => {
      const payload = {
        ...empForm,
        monthlySalary: Number(empForm.monthlySalary || 0),
        salaryPaymentDay: Number(empForm.salaryPaymentDay || 5),
      };
      return empModal?.id ? gelaxApi.updateEmployee(empModal.id, payload) : gelaxApi.createEmployee(payload);
    },
    onSuccess: () => {
      toast('success', empModal?.id ? 'Employee updated' : 'Employee added');
      setEmpModal(null);
      void qc.invalidateQueries({ queryKey: ['payroll-employees'] });
      void qc.invalidateQueries({ queryKey: ['payroll-monthly'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed to save employee'),
  });

  const submitPay = useMutation({
    mutationFn: () => gelaxApi.paySalary({
      employeeId: payRow.employee_id,
      year,
      month,
      advanceDeduction: Number(payForm.advanceDeduction || 0),
      otherDeduction: Number(payForm.otherDeduction || 0),
      payAmount: Number(payForm.payAmount || 0),
      paymentDate: payForm.paymentDate,
      paymentMethod: payForm.paymentMethod,
      referenceNo: payForm.referenceNo || undefined,
      notes: payForm.notes || undefined,
    }),
    onSuccess: (res) => {
      toast('success', `Salary paid (${res.expenseNo})`);
      setPayRow(null);
      setLastReceipt(res);
      void qc.invalidateQueries({ queryKey: ['payroll-monthly'] });
      void qc.invalidateQueries({ queryKey: ['payroll-history'] });
      void qc.invalidateQueries({ queryKey: ['admin-profit-summary'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed to pay salary'),
  });

  const mData = monthlyQ.data;
  const emps = empsQ.data ?? [];

  const whatsappSalaryUrl = (r: any) => {
    const digits = String(r.employeeMobile || '').replace(/\D/g, '');
    const phone = digits.length === 10 ? `91${digits}` : digits;
    const msg = `Hello ${r.employeeName},\n\nYour salary for ${r.monthLabel} has been successfully processed.\n\nSalary Amount: ${formatInr(Number(r.paidAmount ?? 0))}\nPayment Date: ${r.paymentDate}\nPayment Method: ${r.paymentMethod}\n\nThank you.\nPowered by GELAX ERP.`;
    return `https://wa.me/${phone}?text=${encodeURIComponent(msg)}`;
  };

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      {/* Top Payroll KPI Cards */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10 }}>
        <div className="card" style={{ background: '#202124', color: '#fff' }}>
          <div style={{ fontSize: 12, color: '#A8AEA7' }}>Total Monthly Salary Expense</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: '#D9FF00', marginTop: 4 }}>
            {formatInr(Number(mData?.totalMonthlySalaryExpense ?? 0))}
          </div>
          <div style={{ fontSize: 12, color: '#A8AEA7' }}>{mData?.monthLabel ?? ''}</div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Total Salary Paid</div>
          <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4, color: 'var(--success)' }}>
            {formatInr(Number(mData?.totalSalaryPaid ?? 0))}
          </div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Pending Salaries</div>
          <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4, color: 'var(--warning)' }}>
            {formatInr(Number(mData?.totalPendingSalary ?? 0))}
          </div>
        </div>
        <div className="card">
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Active Employees</div>
          <div style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{mData?.activeEmployees ?? emps.length}</div>
        </div>
      </div>

      {/* Controls Bar */}
      <div className="card" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
          <Button small variant={subTab === 'monthly' ? 'primary' : 'secondary'} onClick={() => setSubTab('monthly')}>Monthly Payroll</Button>
          <Button small variant={subTab === 'attendance' ? 'primary' : 'secondary'} onClick={() => setSubTab('attendance')}>Attendance &amp; Work</Button>
          <Button small variant={subTab === 'employees' ? 'primary' : 'secondary'} onClick={() => setSubTab('employees')}>Employee Profiles</Button>
          <Button small variant={subTab === 'history' ? 'primary' : 'secondary'} onClick={() => setSubTab('history')}>Salary History</Button>
        </div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          <Select value={String(month)} onChange={(e) => setMonth(Number(e.target.value))} style={{ width: 140 }}>
            {MONTH_NAMES.map((name, i) => <option key={i + 1} value={String(i + 1)}>{name}</option>)}
          </Select>
          <Select value={String(year)} onChange={(e) => setYear(Number(e.target.value))} style={{ width: 100 }}>
            {[2025, 2026, 2027, 2028].map((y) => <option key={y} value={String(y)}>{y}</option>)}
          </Select>
          <Button
            small
            onClick={() => {
              setEmpForm({
                fullName: '', mobile: '', department: '', designation: '', assignedArea: '', responsibilities: '', joiningDate: '',
                monthlySalary: '0', salaryPaymentDay: '5', preferredPaymentMethod: 'UPI', status: 'ACTIVE', notes: '',
              });
              setEmpModal({});
            }}
          >
            + Add Employee
          </Button>
          <Button small variant="secondary" onClick={() => window.print()}>Print / PDF</Button>
        </div>
      </div>

      {lastReceipt && (
        <div className="card" style={{ background: '#F0FDF4', borderColor: '#86EFAC', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
          <div style={{ fontSize: 13 }}>
            <strong>Salary Recorded ({lastReceipt.expenseNo}):</strong> {lastReceipt.employeeName} — {formatInr(Number(lastReceipt.paidAmount))} ({lastReceipt.paymentMethod}) for {lastReceipt.monthLabel}.
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            {lastReceipt.employeeMobile ? (
              <a href={whatsappSalaryUrl(lastReceipt)} target="_blank" rel="noopener noreferrer" className="btn btn-primary btn-sm" style={{ textDecoration: 'none' }}>
                Send WhatsApp Notification
              </a>
            ) : (
              <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Add mobile number to send WhatsApp notification</span>
            )}
            <Button small variant="ghost" onClick={() => setLastReceipt(null)}>Dismiss</Button>
          </div>
        </div>
      )}

      {subTab === 'monthly' && (
        <div className="card" style={{ overflowX: 'auto' }}>
          <h3 style={{ fontSize: 15, marginBottom: 10 }}>Monthly Salary &amp; Work Overview — {mData?.monthLabel}</h3>
          <table className="table">
            <thead>
              <tr>
                <th>Employee</th>
                <th>Handles / Responsibilities</th>
                <th>Attendance (Month)</th>
                <th style={{ textAlign: 'right' }}>Monthly Salary</th>
                <th style={{ textAlign: 'right' }}>Paid</th>
                <th style={{ textAlign: 'right' }}>Remaining</th>
                <th>Pay Schedule</th>
                <th>Status</th>
                <th style={{ textAlign: 'right' }}>Action</th>
              </tr>
            </thead>
            <tbody>
              {(mData?.rows ?? []).map((r: any) => (
                <tr key={r.salary_id}>
                  <td>
                    <div style={{ fontWeight: 600 }}>{r.full_name} <span style={{ fontFamily: 'monospace', fontSize: 11.5, color: 'var(--ink-muted)' }}>({r.employee_code})</span></div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{r.department} · {r.mobile || 'No mobile'}</div>
                  </td>
                  <td style={{ maxWidth: 260, fontSize: 12.5 }}>
                    <div style={{ fontWeight: 600 }}>{r.assigned_area || r.department}</div>
                    <div style={{ color: 'var(--ink-muted)' }}>{r.responsibilities || '—'}</div>
                  </td>
                  <td style={{ fontSize: 12 }}>
                    <span style={{ color: 'var(--success)', fontWeight: 600 }}>{r.present_days ?? 0}P</span> ·{' '}
                    <span>{r.half_days ?? 0}HD</span> ·{' '}
                    <span style={{ color: 'var(--danger)' }}>{r.absent_days ?? 0}A</span> ·{' '}
                    <span style={{ color: 'var(--warning)' }}>{r.leave_days ?? 0}L</span>
                  </td>
                  <td style={{ textAlign: 'right' }}>{formatInr(Number(r.net_payable ?? 0))}</td>
                  <td style={{ textAlign: 'right', color: 'var(--success)', fontWeight: 600 }}>{formatInr(Number(r.paid_amount ?? 0))}</td>
                  <td style={{ textAlign: 'right', color: Number(r.remaining_amount) > 0 ? 'var(--warning)' : 'var(--ink-muted)', fontWeight: 700 }}>
                    {formatInr(Number(r.remaining_amount ?? 0))}
                  </td>
                  <td style={{ fontSize: 12 }}>
                    Day {r.salary_payment_day ?? 5} · {r.preferred_payment_method || 'UPI'}
                  </td>
                  <td><Badge tone={r.status === 'PAID' ? 'success' : 'warning'}>{r.status}</Badge></td>
                  <td style={{ textAlign: 'right' }}>
                    <Button
                      small
                      disabled={Number(r.remaining_amount ?? 0) <= 0}
                      onClick={() => {
                        setPayRow(r);
                        setPayForm({
                          advanceDeduction: String(r.advance_deduction ?? 0),
                          otherDeduction: String(r.other_deduction ?? 0),
                          payAmount: String(Number(r.remaining_amount ?? 0)),
                          paymentDate: today(),
                          paymentMethod: r.preferred_payment_method || 'UPI',
                          referenceNo: '',
                          notes: '',
                        });
                      }}
                    >
                      PAY SALARY
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {subTab === 'attendance' && (
        <div className="card" style={{ display: 'grid', gap: 12, overflowX: 'auto' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', flexWrap: 'wrap', gap: 10 }}>
            <div>
              <h3 style={{ fontSize: 15, margin: 0 }}>Daily Attendance &amp; Work Log</h3>
              <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                Track attendance and daily work handled by each employee
              </p>
            </div>
            <Field label="Attendance Date">
              <Input type="date" value={attDate} onChange={(e) => setAttDate(e.target.value)} />
            </Field>
          </div>
          {attQ.isLoading ? <Spinner label="Loading attendance" /> : (
            <table className="table">
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Area Handled</th>
                  <th>Work Summary ({attDate})</th>
                  <th>Status</th>
                  <th style={{ textAlign: 'right' }}>Mark Attendance</th>
                </tr>
              </thead>
              <tbody>
                {(attQ.data ?? []).map((a: any) => {
                  const summary = workNotes[a.employee_id] ?? a.work_summary ?? '';
                  return (
                    <tr key={a.employee_id}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{a.full_name}</div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{a.employee_code} · {a.department}</div>
                      </td>
                      <td style={{ fontSize: 12.5 }}>{a.assigned_area || a.department}</td>
                      <td style={{ minWidth: 220 }}>
                        <Input
                          value={summary}
                          placeholder="What they handled today…"
                          onChange={(e) => setWorkNotes((w) => ({ ...w, [a.employee_id]: e.target.value }))}
                        />
                      </td>
                      <td>
                        <Badge tone={a.status === 'PRESENT' ? 'success' : a.status === 'ABSENT' ? 'danger' : 'warning'}>
                          {a.status}
                        </Badge>
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <div style={{ display: 'inline-flex', gap: 4, flexWrap: 'wrap' }}>
                          {[['PRESENT', 'Present'], ['HALF_DAY', 'Half Day'], ['ABSENT', 'Absent'], ['LEAVE', 'Leave']].map(([st, lbl]) => (
                            <Button
                              key={st}
                              small
                              variant={a.status === st ? 'primary' : 'secondary'}
                              disabled={markAtt.isPending}
                              onClick={() => markAtt.mutate({ employeeId: a.employee_id, status: st, workSummary: summary || undefined })}
                            >
                              {lbl}
                            </Button>
                          ))}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>
      )}

      {subTab === 'employees' && (
        <div className="card" style={{ overflowX: 'auto' }}>
          <h3 style={{ fontSize: 15, marginBottom: 10 }}>Employee Profiles ({emps.length})</h3>
          <table className="table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Name</th>
                <th>Mobile</th>
                <th>Department</th>
                <th>Designation</th>
                <th style={{ textAlign: 'right' }}>Monthly Salary</th>
                <th>Pay Method</th>
                <th>Status</th>
                <th style={{ textAlign: 'right' }}>Edit</th>
              </tr>
            </thead>
            <tbody>
              {emps.map((e: any) => (
                <tr key={e.id}>
                  <td style={{ fontFamily: 'monospace', fontWeight: 600 }}>{e.employee_code}</td>
                  <td style={{ fontWeight: 600 }}>{e.full_name}</td>
                  <td>{e.mobile || '—'}</td>
                  <td>{e.department}</td>
                  <td>{e.designation || '—'}</td>
                  <td style={{ textAlign: 'right', fontWeight: 700 }}>{formatInr(Number(e.monthly_salary ?? 0))}</td>
                  <td>{e.preferred_payment_method}</td>
                  <td><Badge tone={e.status === 'ACTIVE' ? 'success' : 'muted'}>{e.status}</Badge></td>
                  <td style={{ textAlign: 'right' }}>
                    <Button
                      small
                      variant="secondary"
                      onClick={() => {
                        setEmpForm({
                          fullName: e.full_name ?? '',
                          mobile: e.mobile ?? '',
                          department: e.department ?? '',
                          designation: e.designation ?? '',
                          assignedArea: e.assigned_area ?? '',
                          responsibilities: e.responsibilities ?? '',
                          joiningDate: e.joining_date ? String(e.joining_date).slice(0, 10) : '',
                          monthlySalary: String(Number(e.monthly_salary ?? 0)),
                          salaryPaymentDay: String(e.salary_payment_day ?? 5),
                          preferredPaymentMethod: e.preferred_payment_method ?? 'UPI',
                          status: e.status ?? 'ACTIVE',
                          notes: e.notes ?? '',
                        });
                        setEmpModal(e);
                      }}
                    >
                      Edit
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {subTab === 'history' && (
        <div className="card" style={{ display: 'grid', gap: 12, overflowX: 'auto' }}>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'flex-end' }}>
            <Field label="Employee">
              <Select value={histEmpId} onChange={(e) => setHistEmpId(e.target.value)} style={{ width: 200 }}>
                <option value="">All Employees</option>
                {emps.map((e: any) => <option key={e.id} value={e.id}>{e.full_name}</option>)}
              </Select>
            </Field>
            <Field label="Status">
              <Select value={histStatus} onChange={(e) => setHistStatus(e.target.value)} style={{ width: 160 }}>
                <option value="">All Statuses</option>
                <option value="PAID">Paid</option>
                <option value="PARTIALLY_PAID">Partially Paid</option>
                <option value="PENDING">Pending</option>
              </Select>
            </Field>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>Employee</th>
                <th>Month</th>
                <th style={{ textAlign: 'right' }}>Monthly Salary</th>
                <th style={{ textAlign: 'right' }}>Payment</th>
                <th style={{ textAlign: 'right' }}>Pending</th>
                <th>Date</th>
                <th>Method</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {(histQ.data ?? []).length === 0 ? (
                <tr><td colSpan={8} style={{ textAlign: 'center', padding: 24, color: 'var(--ink-muted)' }}>No salary payments recorded for this filter.</td></tr>
              ) : (histQ.data ?? []).map((h: any) => (
                <tr key={h.payment_id}>
                  <td style={{ fontWeight: 600 }}>{h.full_name}</td>
                  <td>{MONTH_NAMES[(h.salary_month ?? 1) - 1]} {h.salary_year}</td>
                  <td style={{ textAlign: 'right' }}>{formatInr(Number(h.monthly_salary ?? 0))}</td>
                  <td style={{ textAlign: 'right', fontWeight: 700 }}>{formatInr(Number(h.payment_amount ?? 0))}</td>
                  <td style={{ textAlign: 'right' }}>{formatInr(Number(h.pending_amount ?? 0))}</td>
                  <td>{h.payment_date}</td>
                  <td>{h.payment_method}</td>
                  <td><Badge tone={h.salary_status === 'PAID' ? 'success' : 'warning'}>{h.salary_status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Add / Edit Employee Modal */}
      {empModal && (
        <Modal open={!!empModal} title={empModal.id ? `Edit Employee — ${empModal.full_name}` : 'Add Employee'} onClose={() => setEmpModal(null)} width={560}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <Field label="Employee Name" required><Input value={empForm.fullName} onChange={(e) => setEmpForm({ ...empForm, fullName: e.target.value })} /></Field>
            <Field label="Mobile Number"><Input value={empForm.mobile} onChange={(e) => setEmpForm({ ...empForm, mobile: e.target.value })} placeholder="10-digit mobile" /></Field>
            <Field label="Department" required><Input value={empForm.department} onChange={(e) => setEmpForm({ ...empForm, department: e.target.value })} /></Field>
            <Field label="Designation"><Input value={empForm.designation} onChange={(e) => setEmpForm({ ...empForm, designation: e.target.value })} /></Field>
            <Field label="Assigned Area / Role"><Input value={empForm.assignedArea} onChange={(e) => setEmpForm({ ...empForm, assignedArea: e.target.value })} placeholder="e.g. Inventory & Warehouse" /></Field>
            <Field label="Responsibilities / Work Handled"><Input value={empForm.responsibilities} onChange={(e) => setEmpForm({ ...empForm, responsibilities: e.target.value })} placeholder="What they handle daily" /></Field>
            <Field label="Monthly Salary (₹)" required>
              <Input
                type="text"
                inputMode="decimal"
                value={empForm.monthlySalary}
                onWheel={(e) => e.currentTarget.blur()}
                onChange={(e) => {
                  if (e.target.value === '' || /^\d*(\.\d{0,2})?$/.test(e.target.value)) {
                    setEmpForm({ ...empForm, monthlySalary: e.target.value });
                  }
                }}
              />
            </Field>
            <Field label="Payment Method">
              <Select value={empForm.preferredPaymentMethod} onChange={(e) => setEmpForm({ ...empForm, preferredPaymentMethod: e.target.value })}>
                <option value="UPI">UPI</option>
                <option value="CASH">Cash</option>
                <option value="BANK_TRANSFER">Bank Transfer</option>
                <option value="OTHER">Other</option>
              </Select>
            </Field>
            <Field label="Joining Date"><Input type="date" value={empForm.joiningDate} onChange={(e) => setEmpForm({ ...empForm, joiningDate: e.target.value })} /></Field>
            <Field label="Status">
              <Select value={empForm.status} onChange={(e) => setEmpForm({ ...empForm, status: e.target.value })}>
                <option value="ACTIVE">Active</option>
                <option value="INACTIVE">Inactive</option>
              </Select>
            </Field>
          </div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 14 }}>
            <Button variant="secondary" onClick={() => setEmpModal(null)}>Cancel</Button>
            <Button disabled={!empForm.fullName.trim() || !empForm.department.trim() || saveEmp.isPending} onClick={() => saveEmp.mutate()}>
              {saveEmp.isPending ? 'Saving…' : 'Save Employee'}
            </Button>
          </div>
        </Modal>
      )}

      {/* Pay Salary Modal */}
      {payRow && (
        <Modal open={!!payRow} title={`Pay Salary — ${payRow.full_name}`} onClose={() => setPayRow(null)} width={520}>
          <div style={{ display: 'grid', gap: 10 }}>
            <div style={{ background: '#F5F6F3', padding: 12, borderRadius: 10, fontSize: 13 }}>
              <div><strong>{payRow.full_name}</strong> ({payRow.department}) · {MONTH_NAMES[month - 1]} {year}</div>
              <div>Base Salary: <strong>{formatInr(Number(payRow.base_salary ?? 0))}</strong> · Already Paid: <strong>{formatInr(Number(payRow.paid_amount ?? 0))}</strong></div>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <Field label="Previous Advance (₹)">
                <Input type="text" inputMode="decimal" value={payForm.advanceDeduction} onWheel={(e) => e.currentTarget.blur()}
                  onChange={(e) => { if (e.target.value === '' || /^\d*(\.\d{0,2})?$/.test(e.target.value)) setPayForm({ ...payForm, advanceDeduction: e.target.value }); }} />
              </Field>
              <Field label="Other Deductions (₹)">
                <Input type="text" inputMode="decimal" value={payForm.otherDeduction} onWheel={(e) => e.currentTarget.blur()}
                  onChange={(e) => { if (e.target.value === '' || /^\d*(\.\d{0,2})?$/.test(e.target.value)) setPayForm({ ...payForm, otherDeduction: e.target.value }); }} />
              </Field>
              <Field label="Final Payable Amount (₹)" required>
                <Input type="text" inputMode="decimal" value={payForm.payAmount} onWheel={(e) => e.currentTarget.blur()}
                  onChange={(e) => { if (e.target.value === '' || /^\d*(\.\d{0,2})?$/.test(e.target.value)) setPayForm({ ...payForm, payAmount: e.target.value }); }} />
              </Field>
              <Field label="Payment Date" required>
                <Input type="date" value={payForm.paymentDate} onChange={(e) => setPayForm({ ...payForm, paymentDate: e.target.value })} />
              </Field>
              <Field label="Payment Method" required>
                <Select value={payForm.paymentMethod} onChange={(e) => setPayForm({ ...payForm, paymentMethod: e.target.value })}>
                  <option value="UPI">UPI</option>
                  <option value="CASH">Cash</option>
                  <option value="BANK_TRANSFER">Bank Transfer</option>
                  <option value="OTHER">Other</option>
                </Select>
              </Field>
              <Field label="Reference / UTR">
                <Input value={payForm.referenceNo} onChange={(e) => setPayForm({ ...payForm, referenceNo: e.target.value })} />
              </Field>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 8 }}>
              <Button variant="secondary" onClick={() => setPayRow(null)}>Cancel</Button>
              <Button disabled={Number(payForm.payAmount || 0) <= 0 || submitPay.isPending} onClick={() => submitPay.mutate()}>
                {submitPay.isPending ? 'Processing…' : 'Confirm Salary Payment'}
              </Button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
