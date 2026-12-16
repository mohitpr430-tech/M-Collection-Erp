import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal,
} from '../../components/ui';
import { wholesaleApi, type OutstandingView, type StatementView } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

/** WHO-016 outstanding dashboard + WHO-017 aging + WHO-018 statement. */
export default function OutstandingPage() {
  const [customerId, setCustomerId] = useState('');
  const [showStatement, setShowStatement] = useState(false);
  const customers = useQuery({ queryKey: ['ws-customers-all'], queryFn: () => wholesaleApi.customers({ size: 50 }) });
  const aging = useQuery({ queryKey: ['ws-aging'], queryFn: () => wholesaleApi.reports.aging() });

  const bucketTone = (b: string) => b === 'NOT_DUE' ? 'success' : b === 'ABOVE_90' ? 'danger' : 'warning';
  return (
    <div className="page">
      <PageHeader title="Receivables" subtitle="Outstanding per customer with due-date aging — computed from posted documents only" />
      <div className="card" style={{ marginBottom: 12, display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="Customer">
          <Select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">Select customer…</option>
            {(customers.data?.content ?? []).map((c) => <option key={c.id} value={c.id}>{c.code} — {c.businessName}</option>)}
          </Select>
        </Field>
        <Button disabled={!customerId} onClick={() => setShowStatement(true)}>Statement</Button>
      </div>

      {customerId && <CustomerOutstanding customerId={customerId} />}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '18px 0 8px' }}>Aging across all customers (by due date)</h3>
      {aging.isLoading && <Spinner />}
      {aging.isError && <ErrorState message={(aging.error as Error).message} />}
      {(aging.data?.length ?? 0) === 0 && !aging.isLoading && !aging.isError && <EmptyState title="Nothing outstanding" />}
      {(aging.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Customer</th><th>Invoice</th><th>Due date</th><th className="num">Outstanding</th><th>Bucket</th></tr></thead>
            <tbody>
              {aging.data!.map((r, idx) => (
                <tr key={idx}>
                  <td>{r.business_name} ({r.code})</td>
                  <td style={{ fontWeight: 600 }}>{r.invoice_no}</td>
                  <td>{r.due_date}</td>
                  <td className="num">{formatInr(r.outstanding)}</td>
                  <td><Badge tone={bucketTone(r.bucket)}>{r.bucket.replaceAll('_', ' ')}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      {showStatement && customerId && <StatementModal customerId={customerId} onClose={() => setShowStatement(false)} />}
    </div>
  );
}

function CustomerOutstanding({ customerId }: { customerId: string }) {
  const out = useQuery({ queryKey: ['ws-outstanding', customerId], queryFn: () => wholesaleApi.outstanding(customerId) });
  if (out.isLoading) return <Spinner />;
  if (out.isError) return <ErrorState message={(out.error as Error).message} />;
  const o = out.data!;
  return (
    <div style={{ display: 'grid', gap: 12, marginBottom: 16 }}>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 10 }}>
        {[['Credit limit', formatInr(o.creditLimit)], ['Total outstanding', formatInr(o.totalOutstanding)],
          ['Current due', formatInr(o.currentDue)], ['Overdue', formatInr(o.overdueAmount)],
          ['Available credit', formatInr(o.availableCredit)], ['Advances', formatInr(o.unallocatedAdvances)],
          ['Last payment', o.lastPaymentDate ?? '—'], ['Oldest invoice', o.oldestOutstandingInvoice ?? '—']].map(([l, v]) => (
          <div key={l as string} className="card" style={{ padding: '10px 14px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
            <div style={{ fontWeight: 700 }}>{v as string}</div>
          </div>
        ))}
      </div>
      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>Invoice</th><th>Date</th><th>Due</th><th className="num">Total</th><th className="num">Paid</th><th className="num">Credit notes</th><th className="num">Outstanding</th><th>Bucket</th></tr></thead>
          <tbody>
            {o.invoices.map((i) => (
              <tr key={i.invoiceId}>
                <td style={{ fontWeight: 600 }}>{i.invoiceNo}</td>
                <td>{i.invoiceDate}</td>
                <td>{i.dueDate ?? '—'}</td>
                <td className="num">{formatInr(i.grandTotal)}</td>
                <td className="num">{formatInr(i.paidTotal)}</td>
                <td className="num">{formatInr(i.creditNoteTotal)}</td>
                <td className="num">{formatInr(i.outstanding)}</td>
                <td><Badge tone={i.bucket === 'NOT_DUE' ? 'success' : i.bucket === 'ABOVE_90' ? 'danger' : 'warning'}>{i.bucket.replaceAll('_', ' ')}</Badge></td>
              </tr>
            ))}
            {o.invoices.length === 0 && <tr><td colSpan={8}><EmptyState title="Nothing outstanding" /></td></tr>}
          </tbody>
        </table>
      </TableWrap>
    </div>
  );
}

function StatementModal({ customerId, onClose }: { customerId: string; onClose: () => void }) {
  const st = useQuery({ queryKey: ['ws-statement', customerId], queryFn: () => wholesaleApi.statement(customerId) });
  if (st.isLoading) return <Spinner />;
  if (st.isError) return <ErrorState message={(st.error as Error).message} />;
  const s = st.data!;
  return (
    <Modal open title={`Statement — ${s.businessName}`} onClose={onClose} width={820}>
      <div style={{ display: 'grid', gap: 10 }}>
        <div role="note" style={{ background: 'var(--blue-soft)', padding: '8px 12px', borderRadius: 6, fontSize: 'var(--text-sm)' }}>
          {s.openingBalanceNote}
        </div>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Date</th><th>Type</th><th>Reference</th><th>Description</th><th className="num">Debit</th><th className="num">Credit</th><th className="num">Balance</th></tr></thead>
            <tbody>
              {s.rows.map((r, idx) => (
                <tr key={idx}>
                  <td>{r.date}</td>
                  <td><Badge tone="muted">{r.type.replaceAll('_', ' ')}</Badge></td>
                  <td style={{ fontWeight: 600 }}>{r.reference}</td>
                  <td>{r.description ?? ''}</td>
                  <td className="num">{Number(r.debit) > 0 ? formatInr(r.debit) : ''}</td>
                  <td className="num">{Number(r.credit) > 0 ? formatInr(r.credit) : ''}</td>
                  <td className="num">{formatInr(r.balance)}</td>
                </tr>
              ))}
              {s.rows.length === 0 && <tr><td colSpan={7}><EmptyState title="No transactions yet" /></td></tr>}
            </tbody>
          </table>
        </TableWrap>
        <div style={{ textAlign: 'right', fontWeight: 700 }}>Closing balance: {formatInr(s.closingBalance)}</div>
      </div>
    </Modal>
  );
}
