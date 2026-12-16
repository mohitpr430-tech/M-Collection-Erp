import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type OrderView } from '../../api/wholesale';
import { posApi } from '../../api/pos';
import { formatInr } from '../../lib/format';

function wh01Id() {
  return localStorage.getItem('mc-wh01-id') ?? '';
}

/** WHO-010 order list + WHO-011 create + WHO-012/013 details (confirm, reserve, fulfill, invoice, cancel). */
export default function OrdersPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [detailId, setDetailId] = useState<string | null>(null);

  const orders = useQuery({
    queryKey: ['ws-orders', status, page],
    queryFn: () => wholesaleApi.orders({ status, page, size: 15 }),
  });

  const rows = orders.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Sales orders"
        subtitle="Bulk B2B orders — confirm runs the credit engine; fulfillment moves stock exactly once"
        actions={hasPermission('SALES_ORDER_CREATE') && <Button onClick={() => setCreating(true)}>+ New order</Button>}
      />
      <div className="card" style={{ marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'PENDING_APPROVAL', 'CONFIRMED', 'PARTIALLY_RESERVED', 'RESERVED', 'PARTIALLY_FULFILLED',
              'FULFILLED', 'PARTIALLY_INVOICED', 'INVOICED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {orders.isLoading && <Spinner />}
      {orders.isError && <ErrorState message={(orders.error as Error).message} />}
      {rows.length === 0 && !orders.isLoading && !orders.isError && <EmptyState title="No sales orders" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Order</th><th>Customer</th><th className="num">Total</th><th>Salesperson</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((o) => (
                <tr key={o.id} onClick={() => setDetailId(o.id)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{o.orderNo}</td>
                  <td>{o.customerName}</td>
                  <td className="num">{formatInr(o.grandTotal)}</td>
                  <td>{o.salespersonName ?? '—'}</td>
                  <td><Badge tone={o.status === 'CANCELLED' ? 'danger' : o.status.includes('INVOIC') ? 'success' : 'muted'}>{o.status.replaceAll('_', ' ')}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={orders.data?.size ?? 15} totalElements={orders.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
      {creating && <OrderModal onClose={() => setCreating(false)}
        onSaved={(id) => { setCreating(false); void qc.invalidateQueries({ queryKey: ['ws-orders'] }); setDetailId(id); }} />}
      {detailId && <OrderDetail id={detailId} onClose={() => setDetailId(null)} />}
    </div>
  );
}

function OrderModal({ onClose, onSaved }: { onClose: () => void; onSaved: (orderId: string) => void }) {
  const [customerId, setCustomerId] = useState('');
  const [lines, setLines] = useState<{ variantId: string; qty: number; sku: string; name: string }[]>([]);
  const [qty, setQty] = useState('10');
  const [search, setSearch] = useState('');
  const products = useQuery({
    queryKey: ['ws-order-variants', search],
    queryFn: () => posApi.search(wh01Id(), search, undefined, 10),
    enabled: search.length >= 2 && !!wh01Id(),
  });
  const customers = useQuery({ queryKey: ['ws-customers-all'], queryFn: () => wholesaleApi.customers({ size: 50 }) });
  const create = useMutation({
    mutationFn: (submit: boolean) => wholesaleApi.createOrder({
      customerId, warehouseId: wh01Id(),
      items: lines.map((l) => ({ variantId: l.variantId, qty: l.qty })),
    }, submit),
    onSuccess: (o) => { toast('success', `Order ${o.orderNo} created`); onSaved(o.id); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New sales order" onClose={onClose} width={700}>
      <div style={{ display: 'grid', gap: 10 }}>
        <Field label="Customer" required>
          <Select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">Select customer…</option>
            {(customers.data?.content ?? []).map((c) => <option key={c.id} value={c.id}>{c.code} — {c.businessName} (limit {formatInr(c.creditLimit)})</option>)}
          </Select>
        </Field>
        <Field label="Add products"><Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="SKU / name…" /></Field>
        {products.data?.map((v) => (
          <div key={v.variantId} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderBottom: '1px solid var(--border)', padding: '4px 0' }}>
            <span style={{ fontSize: 'var(--text-sm)' }}>{v.sku} — {v.productName} ({v.sizeValue}) · {formatInr(v.sellingPrice)} · {v.availableQty} available</span>
            <Button small variant="secondary" onClick={() => setLines((p) => p.some((l) => l.variantId === v.variantId) ? p : [...p, { variantId: v.variantId, qty: Number(qty) || 10, sku: v.sku, name: v.productName }])}>Add</Button>
          </div>
        ))}
        {lines.map((l) => (
          <div key={l.variantId} style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <span style={{ flex: 1, fontSize: 'var(--text-sm)' }}>{l.sku}</span>
            <Input type="number" min="1" style={{ width: 100 }} value={l.qty}
              onChange={(e) => setLines((p) => p.map((x) => x.variantId === l.variantId ? { ...x, qty: Number(e.target.value) } : x))} />
            <Button small variant="ghost" onClick={() => setLines((p) => p.filter((x) => x.variantId !== l.variantId))}>✕</Button>
          </div>
        ))}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button variant="secondary" disabled={!customerId || lines.length === 0 || create.isPending} onClick={() => create.mutate(false)}>Save draft</Button>
          <Button disabled={!customerId || lines.length === 0 || create.isPending} onClick={() => create.mutate(true)}>
            {create.isPending ? 'Saving…' : 'Save + submit for approval'}
          </Button>
        </div>
      </div>
    </Modal>
  );
}

/** WHO-012 details + WHO-013 fulfillment flow with credit-exception dialog. */
export function OrderDetail({ id, onClose }: { id: string; onClose: () => void }) {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [fulfillQty, setFulfillQty] = useState<Record<string, string>>({});
  const [overrideReason, setOverrideReason] = useState('');
  const [showOverride, setShowOverride] = useState(false);
  const [cancelReason, setCancelReason] = useState('');
  const [showCancel, setShowCancel] = useState(false);

  const order = useQuery({ queryKey: ['ws-order', id], queryFn: () => wholesaleApi.order(id) });
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['ws-order', id] }); void qc.invalidateQueries({ queryKey: ['ws-orders'] }); };

  const submit = useMutation({ mutationFn: () => wholesaleApi.submitOrder(id), onSuccess: () => { toast('info', 'Submitted for approval'); refresh(); }, onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed') });
  const confirm = useMutation({
    mutationFn: (override: boolean) => wholesaleApi.confirmOrder(id, override ? { overrideApproved: true, overrideReason } : {}, crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Order confirmed — credit validated'); setShowOverride(false); refresh(); },
    onError: (e) => {
      const msg = e instanceof Error ? e.message : 'Failed';
      if (msg.toLowerCase().includes('credit')) setShowOverride(true);
      toast('error', msg);
    },
  });
  const reserve = useMutation({ mutationFn: () => wholesaleApi.reserveOrder(id, crypto.randomUUID()), onSuccess: () => { toast('success', 'Stock reserved'); refresh(); }, onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed') });
  const cancel = useMutation({ mutationFn: () => wholesaleApi.cancelOrder(id, cancelReason), onSuccess: () => { toast('info', 'Order cancelled — reservations released'); setShowCancel(false); refresh(); }, onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed') });
  const fulfill = useMutation({
    mutationFn: () => wholesaleApi.fulfillOrder(id, {
      notes: 'Counter dispatch',
      lines: Object.entries(fulfillQty).filter(([, v]) => Number(v) > 0)
        .map(([orderItemId, v]) => ({ orderItemId, qty: Number(v) })),
    }, crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Fulfilled — stock issued'); setFulfillQty({}); refresh(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const invoice = useMutation({
    mutationFn: () => wholesaleApi.invoiceOrder(id, crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Invoice generated from fulfilled quantities'); refresh(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (order.isLoading) return <Spinner />;
  if (order.isError) return <ErrorState message={(order.error as Error).message} />;
  const o = order.data!;
  return (
    <Modal open title={`Order ${o.orderNo}`} onClose={onClose} width={820}>
      <div style={{ display: 'grid', gap: 10 }}>
        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
          <Badge tone={o.status === 'CANCELLED' ? 'danger' : 'muted'}>{o.status.replaceAll('_', ' ')}</Badge>
          <span>{o.customerName}</span>
          {o.creditException && <Badge tone="warning">credit exception</Badge>}
          {o.quotationNo && <span style={{ color: 'var(--ink-secondary)' }}>from quote {o.quotationNo}</span>}
          {o.salespersonName && <span style={{ color: 'var(--ink-secondary)' }}>Salesperson: {o.salespersonName}</span>}
          <span style={{ marginLeft: 'auto', fontWeight: 700 }}>{formatInr(o.grandTotal)}</span>
        </div>
        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
          {o.status === 'DRAFT' && hasPermission('SALES_ORDER_CREATE') && <Button small onClick={() => submit.mutate()}>Submit for approval</Button>}
          {o.status === 'PENDING_APPROVAL' && hasPermission('SALES_ORDER_APPROVE') && <Button small variant="success" onClick={() => confirm.mutate(false)}>Confirm (credit check)</Button>}
          {['CONFIRMED', 'PARTIALLY_RESERVED', 'RESERVED'].includes(o.status) && hasPermission('ORDER_FULFILL') && <Button small variant="secondary" onClick={() => reserve.mutate()}>Reserve stock</Button>}
          {['CONFIRMED', 'PARTIALLY_RESERVED', 'RESERVED', 'PARTIALLY_FULFILLED'].includes(o.status) && hasPermission('ORDER_FULFILL') && Object.values(fulfillQty).some((v) => Number(v) > 0) && <Button small disabled={fulfill.isPending} onClick={() => fulfill.mutate()}>Fulfill entered quantities</Button>}
          {['PARTIALLY_FULFILLED', 'FULFILLED'].includes(o.status) && hasPermission('SALES_ORDER_APPROVE') && <Button small variant="success" disabled={invoice.isPending} onClick={() => invoice.mutate()}>Generate invoice</Button>}
          {!['CANCELLED', 'INVOICED', 'PARTIALLY_INVOICED'].includes(o.status) && hasPermission('SALES_ORDER_CANCEL') && <Button small variant="danger" onClick={() => setShowCancel(true)}>Cancel order</Button>}
        </div>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>SKU</th><th>Item</th><th className="num">Qty</th><th className="num">Rate</th><th>Source</th><th className="num">Reserved</th><th className="num">Fulfilled</th><th className="num">Invoiced</th><th>Fulfill now</th></tr></thead>
            <tbody>
              {o.items.map((i) => (
                <tr key={i.id}>
                  <td style={{ fontWeight: 600 }}>{i.sku}</td>
                  <td>{i.productName} {i.sizeValue ?? ''}{i.priceOverridden && <Badge tone="warning">override</Badge>}</td>
                  <td className="num">{i.qty}</td>
                  <td className="num">{formatInr(i.unitPrice)}</td>
                  <td><Badge tone="muted">{i.priceSource ?? ''}</Badge></td>
                  <td className="num">{i.reservedQty}</td>
                  <td className="num">{i.fulfilledQty}</td>
                  <td className="num">{i.invoicedQty}</td>
                  <td>
                    {hasPermission('ORDER_FULFILL') && Number(i.qty) - Number(i.fulfilledQty) > 0 && (
                      <Input type="number" min="0" max={Number(i.qty) - Number(i.fulfilledQty)} style={{ width: 80 }}
                        value={fulfillQty[i.id] ?? ''}
                        onChange={(e) => setFulfillQty((p) => ({ ...p, [i.id]: e.target.value }))} />
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
        {o.cancelReason && <div role="alert" style={{ color: 'var(--danger)', fontSize: 'var(--text-sm)' }}>Cancelled: {o.cancelReason}</div>}
      </div>

      {showOverride && (
        <Modal open title="Credit exception approval" onClose={() => setShowOverride(false)}>
          <form onSubmit={(e) => { e.preventDefault(); confirm.mutate(true); }} style={{ display: 'grid', gap: 10 }}>
            <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>
              Credit validation failed — a CREDIT_OVERRIDE_APPROVE holder must approve with a reason (recorded in the audit trail).
            </div>
            <Field label="Approval reason" required><Textarea rows={2} value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} required /></Field>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
              <Button type="button" variant="secondary" onClick={() => setShowOverride(false)}>Back</Button>
              <Button type="submit" variant="danger" disabled={confirm.isPending}>Approve exception + confirm</Button>
            </div>
          </form>
        </Modal>
      )}
      {showCancel && (
        <Modal open title="Cancel order" onClose={() => setShowCancel(false)}>
          <form onSubmit={(e) => { e.preventDefault(); cancel.mutate(); }} style={{ display: 'grid', gap: 10 }}>
            <Field label="Reason" required><Textarea rows={2} value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} required /></Field>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
              <Button type="button" variant="secondary" onClick={() => setShowCancel(false)}>Keep</Button>
              <Button type="submit" variant="danger">Cancel order (releases reservations)</Button>
            </div>
          </form>
        </Modal>
      )}
    </Modal>
  );
}
