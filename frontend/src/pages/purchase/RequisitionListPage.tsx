import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { requisitionsApi, suppliersApi } from '../../api/procurement';
import { formatDateOnly } from '../../lib/format';

/** PUR-001 dashboard actions live on the purchase dashboard; PUR-002 requisition list + create. */
export default function RequisitionListPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);

  const reqs = useQuery({
    queryKey: ['requisitions', status, q, page],
    queryFn: () => requisitionsApi.list({ status, q, page, size: 15 }),
  });
  const rows = reqs.data?.content ?? [];

  const submit = useMutation({
    mutationFn: (id: string) => requisitionsApi.submit(id),
    onSuccess: () => { toast('success', 'Requisition submitted'); void qc.invalidateQueries({ queryKey: ['requisitions'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <div className="page">
      <PageHeader
        title="Purchase requisitions"
        subtitle="Requests for stock — approvals only; requisitions never change inventory"
        actions={hasPermission('PURCHASE_CREATE') && <Button onClick={() => setCreating(true)}>+ New requisition</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Search">
          <Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="Requisition number…" />
        </Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'CONVERTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {reqs.isLoading && <Spinner />}
      {reqs.isError && <ErrorState message={(reqs.error as Error).message} onRetry={() => void reqs.refetch()} />}
      {!reqs.isLoading && rows.length === 0 && (
        <EmptyState title="No requisitions" description="Create a requisition to request products from purchasing."
          action={hasPermission('PURCHASE_CREATE') && <Button onClick={() => setCreating(true)}>+ New requisition</Button>} />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Number</th><th>Priority</th><th>Status</th><th>Requested by</th><th>Expected</th><th>Lines</th><th></th></tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id} onClick={() => navigate(`/purchase/requisitions/${r.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{r.requisitionNo}</td>
                  <td><Badge tone={r.priority === 'URGENT' ? 'danger' : r.priority === 'HIGH' ? 'warning' : 'muted'}>{r.priority}</Badge></td>
                  <td><StatusBadge status={r.status} /></td>
                  <td>{r.requestedByName}</td>
                  <td>{r.expectedDate ? formatDateOnly(r.expectedDate) : '—'}</td>
                  <td className="num">{r.lines.length}</td>
                  <td onClick={(e) => e.stopPropagation()}>
                    {r.status === 'DRAFT' && hasPermission('PURCHASE_SUBMIT') && (
                      <Button small variant="secondary" disabled={submit.isPending}
                        onClick={() => submit.mutate(r.id)}>Submit</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={reqs.data?.size ?? 15} totalElements={reqs.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
      <CreateRequisitionModal open={creating} onClose={() => setCreating(false)} onCreated={(id) => navigate(`/purchase/requisitions/${id}`)} />
    </div>
  );
}

function StatusBadge({ status }: { status: string }) {
  const tone = status === 'APPROVED' || status === 'CONVERTED' ? 'success'
    : status === 'REJECTED' || status === 'CANCELLED' ? 'danger'
    : status === 'SUBMITTED' ? 'warning' : 'muted';
  return <Badge tone={tone as 'success' | 'danger' | 'warning' | 'muted'}>{status}</Badge>;
}
export { StatusBadge as PurchaseStatusBadge };

export function CreateRequisitionModal({ open, onClose, onCreated }: {
  open: boolean; onClose: () => void; onCreated: (id: string) => void;
}) {
  const qc = useQueryClient();
  const [priority, setPriority] = useState('NORMAL');
  const [expectedDate, setExpectedDate] = useState('');
  const [notes, setNotes] = useState('');
  const [lines, setLines] = useState<{ variantId: string; requestedQty: string; preferredSupplierId: string; expectedUnitPrice: string }[]>([
    { variantId: '', requestedQty: '', preferredSupplierId: '', expectedUnitPrice: '' },
  ]);
  const [error, setError] = useState('');
  const suppliers = useQuery({ queryKey: ['supplier-options'], queryFn: () => suppliersApi.list({ size: 100, status: 'ACTIVE' }), enabled: open });

  const create = useMutation({
    mutationFn: () => requisitionsApi.create({
      priority, expectedDate: expectedDate || undefined, notes: notes || undefined,
      lines: lines.map((l) => ({
        variantId: l.variantId,
        requestedQty: Number(l.requestedQty),
        preferredSupplierId: l.preferredSupplierId || undefined,
        expectedUnitPrice: l.expectedUnitPrice ? Number(l.expectedUnitPrice) : undefined,
      })),
    }),
    onSuccess: (r) => {
      toast('success', `Requisition ${r.requisitionNo} created`);
      void qc.invalidateQueries({ queryKey: ['requisitions'] });
      onClose();
      onCreated(r.id);
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Save failed'),
  });

  const setLine = (i: number, k: string, v: string) =>
    setLines((p) => p.map((l, idx) => (idx === i ? { ...l, [k]: v } : l)));

  return (
    <Modal open={open} title="New purchase requisition" onClose={onClose} width={720}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }} style={{ display: 'grid', gap: 12 }}>
        <div style={{ display: 'grid', gap: 10, gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))' }}>
          <Field label="Priority" required>
            <Select value={priority} onChange={(e) => setPriority(e.target.value)}>
              {['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((p) => <option key={p}>{p}</option>)}
            </Select>
          </Field>
          <Field label="Expected by">
            <Input type="date" value={expectedDate} onChange={(e) => setExpectedDate(e.target.value)} />
          </Field>
        </div>
        <div className="card" style={{ padding: 12 }}>
          <div style={{ fontWeight: 600, marginBottom: 8, fontSize: 'var(--text-sm)' }}>Requested variants</div>
          {lines.map((l, i) => (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1.4fr 1fr auto', gap: 8, marginBottom: 8, alignItems: 'end' }}>
              <Field label="Variant ID" required>
                <Input value={l.variantId} onChange={(e) => setLine(i, 'variantId', e.target.value)} placeholder="uuid" required />
              </Field>
              <Field label="Qty" required>
                <Input type="number" min="1" step="1" value={l.requestedQty} onChange={(e) => setLine(i, 'requestedQty', e.target.value)} required />
              </Field>
              <Field label="Preferred supplier">
                <Select value={l.preferredSupplierId} onChange={(e) => setLine(i, 'preferredSupplierId', e.target.value)}>
                  <option value="">—</option>
                  {(suppliers.data?.content ?? []).map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
                </Select>
              </Field>
              <Field label="Expected price ₹">
                <Input type="number" min="0" step="0.01" value={l.expectedUnitPrice} onChange={(e) => setLine(i, 'expectedUnitPrice', e.target.value)} />
              </Field>
              <Button type="button" variant="ghost" small onClick={() => setLines((p) => p.filter((_, idx) => idx !== i))} disabled={lines.length === 1}>✕</Button>
            </div>
          ))}
          <Button type="button" variant="secondary" small onClick={() => setLines((p) => [...p, { variantId: '', requestedQty: '', preferredSupplierId: '', expectedUnitPrice: '' }])}>
            + Add line
          </Button>
        </div>
        <Field label="Notes"><Textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Create requisition'}</Button>
        </div>
      </form>
    </Modal>
  );
}
