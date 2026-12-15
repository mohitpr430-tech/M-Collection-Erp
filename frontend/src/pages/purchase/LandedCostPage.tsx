import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { landedCostApi, purchaseOrdersApi, type ChargeView } from '../../api/procurement';
import { formatInr, formatDateOnly } from '../../lib/format';

const CHARGE_TYPES = ['INTERNATIONAL_FREIGHT', 'DOMESTIC_TRANSPORT', 'CUSTOMS_DUTY', 'INSURANCE', 'PACKAGING', 'OTHER'];

/** COST-001 purchase cost breakdown + COST-002 landed cost allocation. */
export default function LandedCostPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  type AllocRow = { id: string; chargeNo: string; poNumber: string; chargeType: string; amount: number; status: string; allocationMethod?: string; chargeDate: string };
  const [allocating, setAllocating] = useState<AllocRow | null>(null);

  const charges = useQuery({
    queryKey: ['landed-costs', status, page],
    queryFn: () => landedCostApi.list({ status, page, size: 15 }),
  });
  const rows = charges.data?.content ?? [];

  const postCharge = useMutation({
    mutationFn: (id: string) => landedCostApi.post(id, crypto.randomUUID()),
    onSuccess: () => {
      toast('success', 'Landed cost posted — variant average cost updated');
      void qc.invalidateQueries({ queryKey: ['landed-costs'] });
      void qc.invalidateQueries({ queryKey: ['landed-cost'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Post failed'),
  });

  return (
    <div className="page">
      <PageHeader
        title="Landed cost"
        subtitle="Freight, customs, insurance and other charges allocated over received goods"
        actions={hasPermission('LANDED_COST_CREATE') && <Button onClick={() => setCreating(true)}>+ New charge</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['PENDING', 'ALLOCATED', 'POSTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {charges.isLoading && <Spinner />}
      {charges.isError && <ErrorState message={(charges.error as Error).message} onRetry={() => void charges.refetch()} />}
      {rows.length === 0 && !charges.isLoading && !charges.isError && (
        <EmptyState title="No charges" description="Record a charge against a purchase order, allocate it over received goods, then post." />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Charge</th><th>PO</th><th>Type</th><th className="num">Amount</th><th>Method</th><th>Date</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id} onClick={() => navigate(`/purchase/costs/${c.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{c.chargeNo}</td>
                  <td>{c.poNumber}</td>
                  <td><Badge tone="muted">{c.chargeType.replaceAll('_', ' ')}</Badge></td>
                  <td className="num">{formatInr(c.amount)}</td>
                  <td>{c.allocationMethod ?? '—'}</td>
                  <td>{formatDateOnly(c.chargeDate)}</td>
                  <td><Badge tone={c.status === 'POSTED' ? 'success' : c.status === 'ALLOCATED' ? 'warning' : 'muted'}>{c.status}</Badge></td>
                  <td onClick={(e) => e.stopPropagation()}>
                    {c.status === 'PENDING' && hasPermission('LANDED_COST_CREATE') && (
                      <Button small variant="secondary" onClick={() => setAllocating(c)}>Allocate</Button>
                    )}
                    {c.status === 'ALLOCATED' && hasPermission('LANDED_COST_APPROVE') && (
                      <Button small disabled={postCharge.isPending} onClick={() => postCharge.mutate(c.id)}>Post</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={charges.data?.size ?? 15} totalElements={charges.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      <CreateChargeModal open={creating} onClose={() => setCreating(false)} />
      {allocating && <AllocateModal charge={allocating} onClose={() => setAllocating(null)} />}
    </div>
  );
}

export function CreateChargeModal({ open, onClose, poId }: { open: boolean; onClose: () => void; poId?: string }) {
  const qc = useQueryClient();
  const [po, setPo] = useState(poId ?? '');
  const [chargeType, setChargeType] = useState('INTERNATIONAL_FREIGHT');
  const [amount, setAmount] = useState('');
  const [invoiceRef, setInvoiceRef] = useState('');
  const [chargeDate, setChargeDate] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');

  const pos = useQuery({
    queryKey: ['po-options-costs'],
    queryFn: async () => {
      const all = await Promise.all(['FULLY_RECEIVED', 'PARTIALLY_RECEIVED'].map((s) => purchaseOrdersApi.list({ status: s, size: 50 })));
      return all.flatMap((r) => r.content);
    },
    enabled: open,
  });
  const create = useMutation({
    mutationFn: () => landedCostApi.create({
      poId: po, chargeType, amount: Number(amount),
      chargeDate: chargeDate || undefined, invoiceRef: invoiceRef || undefined, notes: notes || undefined,
    }),
    onSuccess: () => {
      toast('success', 'Charge recorded');
      void qc.invalidateQueries({ queryKey: ['landed-costs'] });
      onClose();
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open={open} title="Record landed cost charge" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Purchase order" required>
          <Select value={po} onChange={(e) => setPo(e.target.value)} required>
            <option value="">Select received PO…</option>
            {(pos.data ?? []).map((p) => <option key={p.id} value={p.id}>{p.poNumber} · {p.supplierName}</option>)}
          </Select>
        </Field>
        <Field label="Charge type" required>
          <Select value={chargeType} onChange={(e) => setChargeType(e.target.value)}>
            {CHARGE_TYPES.map((t) => <option key={t}>{t.replaceAll('_', ' ')}</option>)}
          </Select>
        </Field>
        <Field label="Amount (₹)" required><Input type="number" min="0.01" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required /></Field>
        <Field label="Invoice reference"><Input value={invoiceRef} onChange={(e) => setInvoiceRef(e.target.value)} /></Field>
        <Field label="Charge date"><Input type="date" value={chargeDate} onChange={(e) => setChargeDate(e.target.value)} /></Field>
        <Field label="Notes"><Input value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Record charge'}</Button>
        </div>
      </form>
    </Modal>
  );
}

export function AllocateModal({ charge, onClose }: { charge: { id: string; chargeNo: string; poNumber: string; amount: number }; onClose: () => void }) {
  const qc = useQueryClient();
  const [method, setMethod] = useState('VALUE');
  const [overrideReason, setOverrideReason] = useState('');
  const [error, setError] = useState('');
  const allocate = useMutation({
    mutationFn: () => landedCostApi.allocate(charge.id, { method, overrideReason: overrideReason || undefined }),
    onSuccess: () => {
      toast('success', `Allocated ${formatInr(charge.amount)} by ${method}`);
      void qc.invalidateQueries({ queryKey: ['landed-costs'] });
      onClose();
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title={`Allocate ${charge.chargeNo}`} onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); allocate.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <p style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', margin: 0 }}>
          {formatInr(charge.amount)} over the POSTED goods receipt lines of {charge.poNumber}.
          QUANTITY splits by accepted pairs/pieces; VALUE splits by accepted line value (recommended); WEIGHT needs per-line weights via API; MANUAL requires LANDED_COST_APPROVE.
        </p>
        <Field label="Method" required>
          <Select value={method} onChange={(e) => setMethod(e.target.value)}>
            {['QUANTITY', 'VALUE', 'WEIGHT', 'MANUAL'].map((m) => <option key={m}>{m}</option>)}
          </Select>
        </Field>
        <Field label="Override reason (audited)"><Input value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} /></Field>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={allocate.isPending}>{allocate.isPending ? 'Allocating…' : 'Allocate'}</Button>
        </div>
      </form>
    </Modal>
  );
}

/** Charge detail: allocation breakdown + post action (COST-001 detail). */
export function ChargeDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const charge = useQuery({ queryKey: ['landed-cost', id], queryFn: () => landedCostApi.get(id!) });
  const postCharge = useMutation({
    mutationFn: () => landedCostApi.post(id!, crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Posted — variant WAC updated'); void qc.invalidateQueries({ queryKey: ['landed-cost', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Post failed'),
  });
  if (charge.isLoading) return <Spinner />;
  if (charge.isError) return <ErrorState message={(charge.error as Error).message} />;
  const c = charge.data!;
  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/costs')}>Landed cost</button>}
        title={`${c.chargeNo} · ${c.chargeType.replaceAll('_', ' ')}`}
        subtitle={`PO ${c.poNumber} · ${formatDateOnly(c.chargeDate)}${c.invoiceRef ? ` · ${c.invoiceRef}` : ''}`}
        actions={<>
          <Badge tone={c.status === 'POSTED' ? 'success' : c.status === 'ALLOCATED' ? 'warning' : 'muted'}>{c.status}</Badge>
          {c.status === 'ALLOCATED' && hasPermission('LANDED_COST_APPROVE') && (
            <Button small onClick={() => postCharge.mutate()} disabled={postCharge.isPending}>Post</Button>
          )}
        </>}
      />
      <div className="card" style={{ padding: 14, marginBottom: 12 }}>
        <b style={{ fontSize: 'var(--text-lg)' }}>{formatInr(c.amount)}</b>
        <span style={{ color: 'var(--ink-secondary)' }}> · allocation method: {c.allocationMethod ?? '—'}</span>
        {c.notes && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', marginTop: 4 }}>{c.notes}</div>}
      </div>
      {c.allocations.length === 0 ? <EmptyState title="Not allocated yet" description="Allocate over the posted goods receipt lines, then post." /> : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>SKU</th><th className="num">Allocated</th><th>Method</th><th>Manual</th><th>Override reason</th></tr></thead>
            <tbody>
              {c.allocations.map((a) => (
                <tr key={a.id}>
                  <td style={{ fontWeight: 600 }}>{a.sku ?? a.variantId}</td>
                  <td className="num">{formatInr(a.allocatedAmount)}</td>
                  <td>{a.method}</td>
                  <td>{a.manual ? 'yes' : 'no'}</td>
                  <td>{a.overrideReason ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}
