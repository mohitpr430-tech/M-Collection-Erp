import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { purchaseOrdersApi, suppliersApi, type PoView } from '../../api/procurement';
import { formatInr, formatDateOnly } from '../../lib/format';

function PoStatusBadge({ status }: { status: string }) {
  const tone = status === 'APPROVED' || status === 'SENT_TO_SUPPLIER' || status === 'FULLY_RECEIVED' || status === 'CLOSED'
    ? 'success' : status === 'PARTIALLY_RECEIVED' ? 'warning'
    : status === 'CANCELLED' || status === 'REJECTED' ? 'danger'
    : status === 'PENDING_APPROVAL' || status === 'SUBMITTED' || status === 'ON_HOLD' ? 'warning' : 'muted';
  return <Badge tone={tone as 'success' | 'warning' | 'danger' | 'muted'}>{status.replaceAll('_', ' ')}</Badge>;
}
export { PoStatusBadge };

/** PUR-004 purchase order listing. */
export default function PoListPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const [status, setStatus] = useState('');
  const [supplierId, setSupplierId] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);

  const suppliers = useQuery({ queryKey: ['supplier-options-po'], queryFn: () => suppliersApi.list({ size: 100 }) });
  const pos = useQuery({
    queryKey: ['purchase-orders', status, supplierId, q, page],
    queryFn: () => purchaseOrdersApi.list({ status, supplierId: supplierId || undefined, q, page, size: 15 }),
  });
  const rows = pos.data?.content ?? [];

  return (
    <div className="page">
      <PageHeader
        title="Purchase orders"
        subtitle="Orders only commit purchasing intent — inventory moves when a GRN is posted"
        actions={hasPermission('PURCHASE_CREATE') && <Button onClick={() => navigate('/purchase/orders/new')}>+ New order</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Search"><Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="PO number / supplier ref…" /></Field>
        <Field label="Supplier">
          <Select value={supplierId} onChange={(e) => { setSupplierId(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {(suppliers.data?.content ?? []).map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </Select>
        </Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'SENT_TO_SUPPLIER', 'PARTIALLY_RECEIVED', 'FULLY_RECEIVED', 'CLOSED', 'REJECTED', 'CANCELLED', 'ON_HOLD'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {pos.isLoading && <Spinner />}
      {pos.isError && <ErrorState message={(pos.error as Error).message} onRetry={() => void pos.refetch()} />}
      {rows.length === 0 && !pos.isLoading && !pos.isError && (
        <EmptyState title="No purchase orders" description="Create an order manually or convert an approved requisition." />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>PO number</th><th>Supplier</th><th>Order date</th><th>Expected</th><th className="num">Ordered</th><th className="num">Received</th><th className="num">Value</th><th>Origin</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((po) => (
                <tr key={po.id} onClick={() => navigate(`/purchase/orders/${po.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{po.poNumber}</td>
                  <td>{po.supplierName}</td>
                  <td>{formatDateOnly(po.orderDate)}</td>
                  <td>{po.expectedDelivery ? formatDateOnly(po.expectedDelivery) : '—'}</td>
                  <td className="num">{po.totalOrderedQty}</td>
                  <td className="num">{po.totalReceivedQty}</td>
                  <td className="num">{formatInr(po.grandTotal)}</td>
                  <td><Badge tone="muted">{po.origin ?? '—'}</Badge></td>
                  <td><PoStatusBadge status={po.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={pos.data?.size ?? 15} totalElements={pos.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </div>
  );
}

/** PUR-005 create purchase order (manual entry; conversion from requisitions uses the dedicated flow). */
export function PoFormPage() {
  const qc = useQueryClient();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const [f, setF] = useState({ supplierId: '', warehouseId: '', expectedDelivery: '', supplierRefNo: '', paymentTerms: '', deliveryTerms: '', notes: '' });
  const [lines, setLines] = useState([{ variantId: '', orderedQty: '', unitPrice: '', discountPercent: '0', taxRatePercent: '0', origin: '' }]);
  const [error, setError] = useState('');

  const suppliers = useQuery({ queryKey: ['supplier-options-po'], queryFn: () => suppliersApi.list({ size: 100, status: 'ACTIVE' }), enabled: hasPermission('PURCHASE_CREATE') });
  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: () => import('../../api/procurement').then((m) => m.procurementLookups.warehouses()) });

  const create = useMutation({
    mutationFn: () => purchaseOrdersApi.create({
      supplierId: f.supplierId, warehouseId: f.warehouseId,
      expectedDelivery: f.expectedDelivery || undefined,
      supplierRefNo: f.supplierRefNo || undefined,
      paymentTerms: f.paymentTerms || undefined,
      deliveryTerms: f.deliveryTerms || undefined,
      notes: f.notes || undefined,
      lines: lines.map((l) => ({
        variantId: l.variantId, orderedQty: Number(l.orderedQty), unitPrice: Number(l.unitPrice),
        discountPercent: Number(l.discountPercent) || 0, taxRatePercent: Number(l.taxRatePercent) || 0,
        origin: l.origin || undefined,
      })),
    }),
    onSuccess: (po) => {
      toast('success', `Purchase order ${po.poNumber} created`);
      void qc.invalidateQueries({ queryKey: ['purchase-orders'] });
      navigate(`/purchase/orders/${po.id}`);
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Save failed'),
  });

  const setLine = (i: number, k: string, v: string) => setLines((p) => p.map((l, idx) => (idx === i ? { ...l, [k]: v } : l)));
  const set = (k: string, v: string) => setF((p) => ({ ...p, [k]: v }));

  return (
    <div className="page">
      <PageHeader breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/orders')}>Purchase orders</button>}
        title="New purchase order" subtitle="Units derive from the product type (SHOES → pairs, CLOTHING → pieces)" />
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }} style={{ display: 'grid', gap: 12 }}>
        <section className="card" style={{ padding: 14 }}>
          <div style={{ display: 'grid', gap: 10, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))' }}>
            <Field label="Supplier" required>
              <Select value={f.supplierId} onChange={(e) => set('supplierId', e.target.value)} required>
                <option value="">Select supplier…</option>
                {(suppliers.data?.content ?? []).map((s) => <option key={s.id} value={s.id}>{s.name} ({s.origin})</option>)}
              </Select>
            </Field>
            <Field label="Warehouse" required>
              <Select value={f.warehouseId} onChange={(e) => set('warehouseId', e.target.value)} required>
                <option value="">Select warehouse…</option>
                {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code} — {w.name}</option>)}
              </Select>
            </Field>
            <Field label="Expected delivery"><Input type="date" value={f.expectedDelivery} onChange={(e) => set('expectedDelivery', e.target.value)} /></Field>
            <Field label="Supplier reference no."><Input value={f.supplierRefNo} onChange={(e) => set('supplierRefNo', e.target.value)} /></Field>
            <Field label="Payment terms"><Input value={f.paymentTerms} onChange={(e) => set('paymentTerms', e.target.value)} /></Field>
            <Field label="Delivery terms"><Input value={f.deliveryTerms} onChange={(e) => set('deliveryTerms', e.target.value)} /></Field>
          </div>
        </section>
        <section className="card" style={{ padding: 14 }}>
          <div style={{ fontWeight: 600, marginBottom: 8, fontSize: 'var(--text-sm)' }}>Order lines</div>
          {lines.map((l, i) => (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1fr 0.8fr 0.8fr 1fr auto', gap: 8, marginBottom: 8, alignItems: 'end' }}>
              <Field label="Variant ID" required><Input value={l.variantId} onChange={(e) => setLine(i, 'variantId', e.target.value)} placeholder="uuid" required /></Field>
              <Field label="Qty" required><Input type="number" min="1" step="1" value={l.orderedQty} onChange={(e) => setLine(i, 'orderedQty', e.target.value)} required /></Field>
              <Field label="Unit price ₹" required><Input type="number" min="0" step="0.01" value={l.unitPrice} onChange={(e) => setLine(i, 'unitPrice', e.target.value)} required /></Field>
              <Field label="Disc %"><Input type="number" min="0" max="100" step="0.01" value={l.discountPercent} onChange={(e) => setLine(i, 'discountPercent', e.target.value)} /></Field>
              <Field label="Tax %"><Input type="number" min="0" max="100" step="0.01" value={l.taxRatePercent} onChange={(e) => setLine(i, 'taxRatePercent', e.target.value)} /></Field>
              <Field label="Origin" hint="defaults to the product"><Input value={l.origin} onChange={(e) => setLine(i, 'origin', e.target.value)} placeholder="CHINA/INDIA" /></Field>
              <Button type="button" variant="ghost" small onClick={() => setLines((p) => p.filter((_, idx) => idx !== i))} disabled={lines.length === 1}>✕</Button>
            </div>
          ))}
          <Button type="button" variant="secondary" small onClick={() => setLines((p) => [...p, { variantId: '', orderedQty: '', unitPrice: '', discountPercent: '0', taxRatePercent: '0', origin: '' }])}>+ Add line</Button>
        </section>
        <Field label="Notes"><Input value={f.notes} onChange={(e) => set('notes', e.target.value)} /></Field>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={() => navigate('/purchase/orders')}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Creating…' : 'Create order'}</Button>
        </div>
      </form>
    </div>
  );
}

export type { PoView };
