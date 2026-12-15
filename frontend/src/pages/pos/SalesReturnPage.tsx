import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { salesApi, type ReturnEligibilityRow } from '../../api/pos';
import { formatInr } from '../../lib/format';

/** POS-009 sales return + POS-010 exchange guidance. */
export function SaleReturnPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [lines, setLines] = useState<Record<string, { qty: string; condition: string; reasonCode: string }>>({});
  const [reason, setReason] = useState('');
  const [refundMethod, setRefundMethod] = useState('CASH');
  const [refundReference, setRefundReference] = useState('');
  const [exchangeNote, setExchangeNote] = useState('');
  const [error, setError] = useState('');

  const sale = useQuery({ queryKey: ['pos-sale', id], queryFn: () => salesApi.get(id!) });
  const elig = useQuery({ queryKey: ['return-eligibility', id], queryFn: () => salesApi.returnEligibility(id!) });

  const create = useMutation({
    mutationFn: () => salesApi.createReturn(id!, {
      reason,
      // refund recording is a POS_PROCESS_REFUND action — approvers add it at approval otherwise
      ...(hasPermission('POS_PROCESS_REFUND')
        ? { refundMethod, refundReference: refundReference || undefined } : {}),
      exchangeNote: exchangeNote || undefined,
      lines: Object.entries(lines)
        .filter(([, v]) => Number(v.qty) > 0)
        .map(([saleItemId, v]) => ({ saleItemId, qty: Number(v.qty), condition: v.condition, reasonCode: v.reasonCode || undefined })),
    }),
    onSuccess: (r) => {
      toast('success', `Return ${r.returnNo} created — refund ${formatInr(r.refundAmount)}`);
      void qc.invalidateQueries({ queryKey: ['pos-sale-returns'] });
      navigate(`/pos/sales/${id}`);
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Return failed'),
  });

  if (sale.isLoading || elig.isLoading) return <Spinner />;
  if (elig.isError) return <ErrorState message={(elig.error as Error).message} />;
  const rows: ReturnEligibilityRow[] = elig.data ?? [];
  const refundable = Object.entries(lines)
    .reduce((sum, [sid, v]) => {
      const row = rows.find((r) => r.saleItemId === sid);
      return sum + (row ? Number(v.qty) * row.unitPrice : 0);
    }, 0);
  const hasResalable = Object.values(lines).some((v) => Number(v.qty) > 0 && v.condition === 'RESALABLE');

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate(`/pos/sales/${id}`)}>Invoice</button>}
        title="Return / exchange"
        subtitle="Quantities are capped at eligible (sold − returned); condition decides where goods restock"
      />
      {hasResalable && (
        <div className="card" style={{ padding: 12, marginBottom: 12, background: 'var(--blue-soft)' }}>
          <b style={{ fontSize: 'var(--text-sm)' }}>Exchange workflow:</b>
          <span style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
            {' '}post this return, then create a new bill for the exchanged items from the POS screen — collect only the difference.
            Link the new invoice on the return detail for tracking.
          </span>
        </div>
      )}
      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>SKU</th><th>Item</th><th className="num">Sold</th><th className="num">Returned</th><th className="num">Eligible</th><th className="num">Return qty</th><th>Condition</th><th>Reason</th></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.saleItemId}>
                <td style={{ fontWeight: 600 }}>{r.sku}</td>
                <td>{r.productName} {r.sizeValue ?? ''}</td>
                <td className="num">{r.soldQty}</td>
                <td className="num">{r.alreadyReturnedQty}</td>
                <td className="num">{r.eligibleQty}</td>
                <td>
                  <Input type="number" min="0" max={r.eligibleQty} step="1" style={{ width: 80 }}
                    disabled={r.eligibleQty <= 0}
                    value={lines[r.saleItemId]?.qty ?? ''}
                    onChange={(e) => setLines((p) => ({ ...p, [r.saleItemId]: {
                      qty: e.target.value,
                      condition: p[r.saleItemId]?.condition ?? 'RESALABLE',
                      reasonCode: p[r.saleItemId]?.reasonCode ?? '' } }))} />
                </td>
                <td>
                  <Select style={{ width: 130 }} value={lines[r.saleItemId]?.condition ?? 'RESALABLE'}
                    onChange={(e) => setLines((p) => ({ ...p, [r.saleItemId]: {
                      qty: p[r.saleItemId]?.qty ?? '', condition: e.target.value,
                      reasonCode: p[r.saleItemId]?.reasonCode ?? '' } }))}>
                    <option value="RESALABLE">Resalable</option>
                    <option value="DAMAGED">Damaged</option>
                    <option value="REJECTED">Rejected</option>
                  </Select>
                </td>
                <td>
                  <Select style={{ width: 150 }} value={lines[r.saleItemId]?.reasonCode ?? ''}
                    onChange={(e) => setLines((p) => ({ ...p, [r.saleItemId]: {
                      qty: p[r.saleItemId]?.qty ?? '', condition: p[r.saleItemId]?.condition ?? 'RESALABLE',
                      reasonCode: e.target.value } }))}>
                    <option value="">—</option>
                    {['DAMAGED_PRODUCT', 'WRONG_PRODUCT', 'WRONG_SIZE', 'QUALITY_ISSUE', 'CUSTOMER_CHANGED_MIND', 'OTHER'].map((c) => <option key={c}>{c.replaceAll('_', ' ')}</option>)}
                  </Select>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>
      {rows.every((r) => r.eligibleQty <= 0) && <EmptyState title="Nothing eligible to return" description="Every line is already fully returned or queued." />}

      <div className="card" style={{ padding: 12, marginTop: 12, display: 'grid', gap: 10, gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))' }}>
        <Field label="Reason" required><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} /></Field>
        <Field label={hasPermission('POS_PROCESS_REFUND') ? 'Refund method' : 'Refund method (recorded at approval)'}>
          <Select value={refundMethod} onChange={(e) => setRefundMethod(e.target.value)}>
            <option value="CASH">Cash</option><option value="UPI">UPI</option><option value="CARD">Card</option><option value="CREDIT_NOTE">Credit note</option>
          </Select>
        </Field>
        {refundMethod !== 'CASH' && <Field label="Refund reference" required><Input value={refundReference} onChange={(e) => setRefundReference(e.target.value)} /></Field>}
        <Field label="Exchange note (optional)"><Input value={exchangeNote} onChange={(e) => setExchangeNote(e.target.value)} /></Field>
      </div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 10 }}>
        <span>Refund: <b>{formatInr(refundable)}</b></span>
        {error && <span role="alert" style={{ color: 'var(--danger)' }}>{error}</span>}
        <Button disabled={refundable <= 0 || !hasPermission('POS_CREATE_RETURN') || create.isPending}
          onClick={() => { setError(''); create.mutate(); }}>
          {create.isPending ? 'Creating…' : 'Create return'}
        </Button>
      </div>
    </div>
  );
}

/** Returns overview (approve/post workflow). */
export default function ReturnsListPage() {
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const returns = useQuery({
    queryKey: ['pos-returns', status, page],
    queryFn: () => salesApi.returnsList({ status, page, size: 15 }),
  });
  const approve = useMutation({
    mutationFn: (id: string) => {
      const method = window.prompt('Refund method (CASH/UPI/CARD/CREDIT_NOTE):', 'CASH');
      if (!method) throw new Error('Cancelled');
      const reference = window.prompt('Refund reference:', '');
      return salesApi.approveReturn(id, { refundMethod: method, refundReference: reference || undefined });
    },
    onSuccess: () => { toast('success', 'Return approved'); void qc.invalidateQueries({ queryKey: ['pos-returns'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const post = useMutation({
    mutationFn: (id: string) => salesApi.postReturn(id, crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Return posted — stock restocked per condition'); void qc.invalidateQueries({ queryKey: ['pos-returns'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = returns.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader title="Sales returns" subtitle="Approve and post — resalable goes to SELLABLE, damaged/rejected to their statuses" />
      <div className="card" style={{ marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>{['DRAFT', 'APPROVED', 'POSTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {returns.isLoading && <Spinner />}
      {returns.isError && <ErrorState message={(returns.error as Error).message} />}
      {rows.length === 0 && !returns.isLoading && !returns.isError && <EmptyState title="No returns" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Return</th><th>Invoice</th><th className="num">Refund</th><th>Requested by</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.returnNo}</td>
                  <td>{r.invoiceNo}</td>
                  <td className="num">{formatInr(r.refundAmount)}</td>
                  <td>{r.requestedByName}</td>
                  <td><Badge tone={r.status === 'POSTED' ? 'success' : r.status === 'APPROVED' ? 'warning' : 'muted'}>{r.status}</Badge></td>
                  <td>
                    {r.status === 'DRAFT' && hasPermission('POS_APPROVE_RETURN') && (
                      <Button small onClick={() => approve.mutate(r.id)}>Approve</Button>
                    )}
                    {r.status === 'APPROVED' && hasPermission('POS_PROCESS_REFUND') && (
                      <Button small variant="success" onClick={() => post.mutate(r.id)}>Post refund</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={returns.data?.size ?? 15} totalElements={returns.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </div>
  );
}
