import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { returnsApi, creditNotesApi, grnApi, type ReturnView } from '../../api/procurement';
import { formatInr } from '../../lib/format';

const REASONS = ['DAMAGED_PRODUCT', 'WRONG_PRODUCT', 'WRONG_SIZE', 'INCORRECT_QUANTITY', 'QUALITY_ISSUE', 'SUPPLIER_AGREEMENT', 'OTHER'];

/** PRET-001 listing + PRET-002 create (returns go back out of SELLABLE stock when posted). */
export default function ReturnListPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);

  const returns = useQuery({
    queryKey: ['purchase-returns', status, page],
    queryFn: () => returnsApi.list({ status, page, size: 15 }),
  });
  const rows = returns.data?.content ?? [];

  return (
    <div className="page">
      <PageHeader
        title="Purchase returns"
        subtitle="Goods returned to suppliers — posting removes stock and reverses valuation"
        actions={hasPermission('PURCHASE_RETURN_CREATE') && <Button onClick={() => setCreating(true)}>+ New return</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'APPROVED', 'POSTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {returns.isLoading && <Spinner />}
      {returns.isError && <ErrorState message={(returns.error as Error).message} onRetry={() => void returns.refetch()} />}
      {rows.length === 0 && !returns.isLoading && !returns.isError && (
        <EmptyState title="No returns" description="Create a return against a posted goods receipt."
          action={hasPermission('PURCHASE_RETURN_CREATE') && <Button onClick={() => setCreating(true)}>+ New return</Button>} />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Return</th><th>Supplier</th><th>Original GRN</th><th>Reason</th><th className="num">Qty</th><th className="num">Value</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id} onClick={() => navigate(`/purchase/returns/${r.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{r.returnNo}</td>
                  <td>{r.supplierName}</td>
                  <td>{r.grnNumber}</td>
                  <td><Badge tone="muted">{r.reasonCode.replaceAll('_', ' ')}</Badge></td>
                  <td className="num">{r.totalQty}</td>
                  <td className="num">{formatInr(r.totalValue)}</td>
                  <td><Badge tone={r.status === 'POSTED' ? 'success' : r.status === 'APPROVED' ? 'warning' : 'muted'}>{r.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={returns.data?.size ?? 15} totalElements={returns.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
      <CreateReturnModal open={creating} onClose={() => setCreating(false)} onCreated={(id) => navigate(`/purchase/returns/${id}`)} />
    </div>
  );
}

export function CreateReturnModal({ open, onClose, onCreated }: {
  open: boolean; onClose: () => void; onCreated: (id: string) => void;
}) {
  const qc = useQueryClient();
  const [grnId, setGrnId] = useState('');
  const [reasonCode, setReasonCode] = useState('QUALITY_ISSUE');
  const [reasonNote, setReasonNote] = useState('');
  const [lines, setLines] = useState([{ grnLineId: '', qty: '' }]);
  const [error, setError] = useState('');

  const postedGrns = useQuery({
    queryKey: ['grn-options-returns'],
    queryFn: () => grnApi.list({ status: 'POSTED', size: 50 }),
    enabled: open,
  });
  const selected = useQuery({
    queryKey: ['grn', grnId],
    queryFn: () => grnApi.get(grnId),
    enabled: !!grnId,
  });

  const create = useMutation({
    mutationFn: () => returnsApi.create({
      grnId, reasonCode, reasonNote: reasonNote || undefined,
      lines: lines.filter((l) => l.grnLineId && Number(l.qty) > 0)
        .map((l) => ({ grnLineId: l.grnLineId, qty: Number(l.qty) })),
    }),
    onSuccess: (r) => {
      toast('success', `Return ${r.returnNo} created (draft)`);
      void qc.invalidateQueries({ queryKey: ['purchase-returns'] });
      onClose();
      onCreated(r.id);
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <Modal open={open} title="New purchase return" onClose={onClose} width={680}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Original GRN (posted)" required>
          <Select value={grnId} onChange={(e) => { setGrnId(e.target.value); setLines([{ grnLineId: '', qty: '' }]); }} required>
            <option value="">Select a posted GRN…</option>
            {(postedGrns.data?.content ?? []).map((g) => (
              <option key={g.id} value={g.id}>{g.grnNumber} · {g.supplierName} · {g.poNumber}</option>
            ))}
          </Select>
        </Field>
        {selected.data && (
          <div className="card" style={{ padding: 10 }}>
            {selected.data.lines.map((l) => (
              <div key={l.id} style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1fr', gap: 8, alignItems: 'end', marginBottom: 6 }}>
                <div style={{ fontSize: 'var(--text-sm)' }}>
                  <b>{l.sku}</b> accepted {l.acceptedQty} · shelf {l.shelfCode}
                </div>
                <Input type="number" min="0" step="1" placeholder="return qty" value={lines.find((x) => x.grnLineId === l.id)?.qty ?? ''}
                  onChange={(e) => setLines((p) => {
                    const others = p.filter((x) => x.grnLineId !== l.id && x.grnLineId !== '');
                    return [...others, { grnLineId: l.id, qty: e.target.value }];
                  })} />
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>max {l.acceptedQty}</div>
              </div>
            ))}
          </div>
        )}
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 2fr', gap: 8 }}>
          <Field label="Reason" required>
            <Select value={reasonCode} onChange={(e) => setReasonCode(e.target.value)}>
              {REASONS.map((r) => <option key={r}>{r.replaceAll('_', ' ')}</option>)}
            </Select>
          </Field>
          <Field label="Reason note"><Input value={reasonNote} onChange={(e) => setReasonNote(e.target.value)} /></Field>
        </div>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Create return'}</Button>
        </div>
      </form>
    </Modal>
  );
}

/** PRET-003 return details with approve/post workflow. */
export function ReturnDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const ret = useQuery({ queryKey: ['purchase-return', id], queryFn: () => returnsApi.get(id!) });

  const act = useMutation({
    mutationFn: ({ action }: { action: 'approve' | 'post' }) =>
      action === 'approve' ? returnsApi.approve(id!) : returnsApi.post(id!, crypto.randomUUID()),
    onSuccess: (_d, v) => {
      toast('success', v.action === 'approve' ? 'Return approved' : 'Return posted — stock removed, credit note created');
      void qc.invalidateQueries({ queryKey: ['purchase-return', id] });
      void qc.invalidateQueries({ queryKey: ['purchase-returns'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (ret.isLoading) return <Spinner />;
  if (ret.isError) return <ErrorState message={(ret.error as Error).message} />;
  const r: ReturnView = ret.data!;
  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/returns')}>Purchase returns</button>}
        title={`${r.returnNo} · ${r.supplierName}`}
        subtitle={`Original GRN ${r.grnNumber} · ${r.reasonCode.replaceAll('_', ' ')}${r.reasonNote ? ` — ${r.reasonNote}` : ''}`}
        actions={<>
          <Badge tone={r.status === 'POSTED' ? 'success' : r.status === 'APPROVED' ? 'warning' : 'muted'}>{r.status}</Badge>
          {r.status === 'DRAFT' && hasPermission('PURCHASE_RETURN_APPROVE') && (
            <Button small onClick={() => act.mutate({ action: 'approve' })} disabled={act.isPending}>Approve</Button>
          )}
          {r.status === 'APPROVED' && hasPermission('PURCHASE_RETURN_POST') && (
            <Button small variant="danger" onClick={() => act.mutate({ action: 'post' })} disabled={act.isPending}>Post return</Button>
          )}
        </>}
      />
      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>SKU</th><th>Shelf</th><th className="num">Qty</th><th className="num">Unit cost (reversal)</th><th className="num">Value</th><th>Line reason</th></tr></thead>
          <tbody>
            {r.lines.map((l) => (
              <tr key={l.id}>
                <td style={{ fontWeight: 600 }}>{l.sku}</td>
                <td>{l.shelfCode ?? '—'}</td>
                <td className="num">{l.qty}</td>
                <td className="num">{formatInr(l.unitCost)}</td>
                <td className="num">{formatInr(Number(l.qty) * Number(l.unitCost))}</td>
                <td>{l.reasonCode?.replaceAll('_', ' ') ?? '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>
      <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', marginTop: 8 }}>
        Posting removes SELLABLE stock at the receipt shelf, reverses valuation at the current weighted-average cost,
        reduces the preserved cost layers, and creates a supplier credit-note reference automatically.
      </p>
    </div>
  );
}

/** PRET-004 supplier credit notes (reference records). */
export function CreditNotesPage() {
  const [page, setPage] = useState(0);
  const notes = useQuery({
    queryKey: ['credit-notes', page],
    queryFn: () => creditNotesApi.list({ page, size: 15 }),
  });
  const rows = notes.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader title="Supplier credit notes" subtitle="References created from posted purchase returns (settlement is Phase 7)" />
      {notes.isLoading && <Spinner />}
      {notes.isError && <ErrorState message={(notes.error as Error).message} />}
      {rows.length === 0 && !notes.isLoading && !notes.isError && <EmptyState title="No credit notes" description="Post a purchase return to generate a credit-note reference." />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Credit note</th><th>Supplier</th><th>From return</th><th className="num">Amount</th><th>Issued</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id}>
                  <td style={{ fontWeight: 600 }}>{c.creditNoteNo}</td>
                  <td>{c.supplierName}</td>
                  <td>{c.returnNo ?? '—'}</td>
                  <td className="num">{formatInr(c.amount)}</td>
                  <td>{c.issueDate}</td>
                  <td><Badge tone={c.status === 'ISSUED' ? 'success' : 'muted'}>{c.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={notes.data?.size ?? 15} totalElements={notes.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </div>
  );
}
