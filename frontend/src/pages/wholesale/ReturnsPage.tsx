import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type WReturnView } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

/** WHO-019 wholesale returns + credit notes. */
export default function ReturnsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [invoiceId, setInvoiceId] = useState('');
  const [invoiceSearch, setInvoiceSearch] = useState('');

  const returns = useQuery({
    queryKey: ['ws-returns', status, page],
    queryFn: () => wholesaleApi.returns({ status, page, size: 15 }),
  });
  const invoices = useQuery({
    queryKey: ['ws-invoice-search', invoiceSearch],
    queryFn: () => wholesaleApi.invoices({ q: invoiceSearch, size: 10 }),
    enabled: invoiceSearch.length >= 3,
  });
  const approve = useMutation({
    mutationFn: (r: { id: string; method: string; reference: string }) =>
      wholesaleApi.approveReturn(r.id, { refundMethod: r.method, refundReference: r.reference || undefined }),
    onSuccess: () => { toast('success', 'Return approved — refund method recorded'); void qc.invalidateQueries({ queryKey: ['ws-returns'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const post = useMutation({
    mutationFn: (id: string) => wholesaleApi.postReturn(id, crypto.randomUUID()),
    onSuccess: (r) => { toast('success', `Posted — credit note ${r.creditNo ?? ''} applied`); void qc.invalidateQueries({ queryKey: ['ws-returns'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const creditNotes = useQuery({ queryKey: ['ws-credit-notes'], queryFn: () => wholesaleApi.creditNotes() });

  const rows = returns.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Returns & credit notes"
        subtitle="Condition decides restock status; one credit note per approved return; invoices are never edited"
        actions={hasPermission('WHOLESALE_RETURN_CREATE') && <Button onClick={() => setCreating(true)}>+ New return</Button>}
      />
      <div className="card" style={{ marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'APPROVED', 'POSTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {returns.isLoading && <Spinner />}
      {returns.isError && <ErrorState message={(returns.error as Error).message} />}
      {rows.length === 0 && !returns.isLoading && !returns.isError && <EmptyState title="No returns yet" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Return</th><th>Invoice</th><th>Customer</th><th className="num">Refund</th><th>Method</th><th>Credit note</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.returnNo}</td>
                  <td>{r.invoiceNo}</td>
                  <td>{r.customerName}</td>
                  <td className="num">{formatInr(r.refundAmount)}</td>
                  <td>{r.refundMethod ?? '—'}</td>
                  <td>{r.creditNo ?? '—'}</td>
                  <td><Badge tone={r.status === 'POSTED' ? 'success' : r.status === 'APPROVED' ? 'warning' : 'muted'}>{r.status}</Badge></td>
                  <td>
                    {r.status === 'DRAFT' && hasPermission('WHOLESALE_RETURN_APPROVE') && (
                      <Button small onClick={() => {
                        const method = window.prompt('Refund method (CREDIT_NOTE/CASH/UPI/BANK_TRANSFER/ADJUSTMENT):', 'CREDIT_NOTE');
                        if (!method) return;
                        const reference = window.prompt('Refund reference:', '');
                        approve.mutate({ id: r.id, method, reference: reference ?? '' });
                      }}>Approve</Button>
                    )}
                    {r.status === 'APPROVED' && hasPermission('CREDIT_NOTE_CREATE') && (
                      <Button small variant="success" onClick={() => post.mutate(r.id)}>Post + credit note</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={returns.data?.size ?? 15} totalElements={returns.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '16px 0 8px' }}>Credit notes</h3>
      {(creditNotes.data?.length ?? 0) === 0 && !creditNotes.isLoading && <EmptyState title="No credit notes" />}
      {(creditNotes.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Credit note</th><th>Invoice</th><th>Return</th><th>Customer</th><th className="num">Amount</th><th className="num">Tax adj.</th><th>Status</th></tr></thead>
            <tbody>
              {creditNotes.data!.map((cn) => (
                <tr key={cn.id}>
                  <td style={{ fontWeight: 600 }}>{cn.creditNo}</td>
                  <td>{cn.invoiceNo}</td>
                  <td>{cn.returnNo}</td>
                  <td>{cn.customerName}</td>
                  <td className="num">{formatInr(cn.amount)}</td>
                  <td className="num">{formatInr(cn.taxAdjustment)}</td>
                  <td><Badge tone={cn.status === 'APPLIED' ? 'success' : 'muted'}>{cn.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      {creating && (
        <NewReturnModal invoiceId={invoiceId} setInvoiceId={setInvoiceId}
          invoiceSearch={invoiceSearch} setInvoiceSearch={setInvoiceSearch}
          invoices={invoices.data?.content ?? []}
          onClose={() => setCreating(false)}
          onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['ws-returns'] }); }} />
      )}
    </div>
  );
}

function NewReturnModal({ invoiceId, setInvoiceId, invoiceSearch, setInvoiceSearch, invoices, onClose, onSaved }: {
  invoiceId: string; setInvoiceId: (v: string) => void;
  invoiceSearch: string; setInvoiceSearch: (v: string) => void;
  invoices: { id: string; invoiceNo: string; customerName: string }[];
  onClose: () => void; onSaved: () => void;
}) {
  const [lines, setLines] = useState<Record<string, { qty: string; condition: string; reasonCode: string }>>({});
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');
  const elig = useQuery({
    queryKey: ['ws-return-elig', invoiceId],
    queryFn: () => wholesaleApi.returnEligibility(invoiceId),
    enabled: !!invoiceId,
  });
  const create = useMutation({
    mutationFn: () => wholesaleApi.createReturn(invoiceId, {
      reason,
      lines: Object.entries(lines).filter(([, v]) => Number(v.qty) > 0)
        .map(([invoiceItemId, v]) => ({ invoiceItemId, qty: Number(v.qty), condition: v.condition, reasonCode: v.reasonCode || undefined })),
    }),
    onSuccess: (r) => { toast('success', `Return ${r.returnNo} created — refund ${formatInr(r.refundAmount)}`); onSaved(); },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });
  const refundable = Object.entries(lines).reduce((sum, [iid, v]) => {
    const row = (elig.data ?? []).find((r) => r.invoiceItemId === iid);
    return sum + (row ? Number(v.qty) * Number(row.unitPrice) : 0);
  }, 0);
  return (
    <Modal open title="New wholesale return" onClose={onClose} width={780}>
      <div style={{ display: 'grid', gap: 10 }}>
        <Field label="Find invoice" hint="invoice number or customer">
          <Input value={invoiceSearch} onChange={(e) => setInvoiceSearch(e.target.value)} />
        </Field>
        <Select value={invoiceId} onChange={(e) => setInvoiceId(e.target.value)}>
          <option value="">Select invoice…</option>
          {invoices.map((i) => <option key={i.id} value={i.id}>{i.invoiceNo} — {i.customerName}</option>)}
        </Select>
        {invoiceId && elig.isLoading && <Spinner />}
        {invoiceId && (elig.data ?? []).every((r) => r.eligibleQty <= 0) && <EmptyState title="Nothing eligible to return" />}
        {(elig.data ?? []).map((r) => (
          <div key={r.invoiceItemId} style={{ display: 'grid', gridTemplateColumns: '1fr 80px 130px 140px', gap: 8, alignItems: 'center' }}>
            <div style={{ fontSize: 'var(--text-sm)' }}>
              <b>{r.sku}</b> {r.productName} · invoiced {r.invoicedQty} · eligible <b>{r.eligibleQty}</b> @ {formatInr(r.unitPrice)}
            </div>
            <Input type="number" min="0" max={r.eligibleQty} placeholder="qty" disabled={r.eligibleQty <= 0}
              value={lines[r.invoiceItemId]?.qty ?? ''}
              onChange={(e) => setLines((p) => ({ ...p, [r.invoiceItemId]: {
                qty: e.target.value, condition: p[r.invoiceItemId]?.condition ?? 'RESALABLE',
                reasonCode: p[r.invoiceItemId]?.reasonCode ?? '' } }))} />
            <Select value={lines[r.invoiceItemId]?.condition ?? 'RESALABLE'}
              onChange={(e) => setLines((p) => ({ ...p, [r.invoiceItemId]: {
                qty: p[r.invoiceItemId]?.qty ?? '', condition: e.target.value,
                reasonCode: p[r.invoiceItemId]?.reasonCode ?? '' } }))}>
              <option value="RESALABLE">Resalable</option>
              <option value="DAMAGED">Damaged</option>
              <option value="REJECTED">Rejected</option>
            </Select>
            <Select value={lines[r.invoiceItemId]?.reasonCode ?? ''}
              onChange={(e) => setLines((p) => ({ ...p, [r.invoiceItemId]: {
                qty: p[r.invoiceItemId]?.qty ?? '', condition: p[r.invoiceItemId]?.condition ?? 'RESALABLE',
                reasonCode: e.target.value } }))}>
              <option value="">Reason…</option>
              {['QUALITY_ISSUE', 'DAMAGED_PRODUCT', 'WRONG_PRODUCT', 'SHORT_SHIPMENT', 'CUSTOMER_RETURN', 'OTHER'].map((c) => <option key={c}>{c.replaceAll('_', ' ')}</option>)}
            </Select>
          </div>
        ))}
        <Field label="Reason" required><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} /></Field>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span>Refund: <b>{formatInr(refundable)}</b></span>
          {error && <span role="alert" style={{ color: 'var(--danger)' }}>{error}</span>}
          <Button disabled={refundable <= 0 || create.isPending} onClick={() => { setError(''); create.mutate(); }}>Create return</Button>
        </div>
      </div>
    </Modal>
  );
}
