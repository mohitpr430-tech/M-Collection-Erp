import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type QuotationView } from '../../api/wholesale';
import { posApi } from '../../api/pos';
import { formatInr } from '../../lib/format';

/** WHO-007 quotation list + WHO-008 create + WHO-009 details with single conversion. */
export default function QuotationsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [detailId, setDetailId] = useState<string | null>(null);

  const quotations = useQuery({
    queryKey: ['ws-quotes', status, page],
    queryFn: () => wholesaleApi.quotations({ status, page, size: 15 }),
  });
  const send = useMutation({
    mutationFn: (id: string) => wholesaleApi.sendQuotation(id),
    onSuccess: () => { toast('info', 'Quotation sent'); void qc.invalidateQueries({ queryKey: ['ws-quotes'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const decide = useMutation({
    mutationFn: ({ id, accept }: { id: string; accept: boolean }) =>
      accept ? wholesaleApi.acceptQuotation(id) : wholesaleApi.rejectQuotation(id),
    onSuccess: (_d, v) => { toast('success', v.accept ? 'Quotation accepted' : 'Quotation rejected'); void qc.invalidateQueries({ queryKey: ['ws-quotes'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const convert = useMutation({
    mutationFn: (id: string) => wholesaleApi.convertQuotation(id, warehouseId(), crypto.randomUUID()),
    onSuccess: (r) => {
      toast('success', 'Converted to sales order');
      void qc.invalidateQueries({ queryKey: ['ws-quotes'] });
      setDetailId(null);
      navigate(`/wholesale/orders/${r.orderId}`);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  function warehouseId() {
    // default primary warehouse (WH01) — wholesale reservation/fulfillment home
    return localStorage.getItem('mc-wh01-id') ?? '';
  }
  const warehouses = useQuery({
    queryKey: ['mc-wh01'],
    queryFn: () => import('../../api/procurement').then((m) => m.procurementLookups.warehouses()),
    staleTime: 300000,
  });
  if (warehouses.data && !localStorage.getItem('mc-wh01-id')) {
    const wh01 = warehouses.data.find((w) => w.code === 'WH01');
    if (wh01) localStorage.setItem('mc-wh01-id', wh01.id);
  }

  const rows = quotations.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Quotations"
        subtitle="Send → accept → convert exactly once. Quotations never move stock."
        actions={hasPermission('QUOTATION_CREATE') && <Button onClick={() => setCreating(true)}>+ New quotation</Button>}
      />
      <div className="card" style={{ marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['DRAFT', 'SENT', 'ACCEPTED', 'REJECTED', 'EXPIRED', 'CONVERTED', 'CANCELLED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {quotations.isLoading && <Spinner />}
      {quotations.isError && <ErrorState message={(quotations.error as Error).message} />}
      {rows.length === 0 && !quotations.isLoading && !quotations.isError && <EmptyState title="No quotations" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Quote</th><th>Customer</th><th className="num">Total</th><th>Valid until</th><th>Salesperson</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((q) => (
                <tr key={q.id} onClick={() => setDetailId(q.id)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{q.quoteNo}</td>
                  <td>{q.customerName}</td>
                  <td className="num">{formatInr(q.grandTotal)}</td>
                  <td>{q.validUntil ?? '—'}</td>
                  <td>{q.salespersonName ?? '—'}</td>
                  <td><Badge tone={q.status === 'ACCEPTED' ? 'success' : q.status === 'CONVERTED' ? 'neutral' : 'muted'}>{q.status}</Badge></td>
                  <td onClick={(e) => e.stopPropagation()}>
                    {q.status === 'DRAFT' && hasPermission('QUOTATION_CREATE') && <Button small variant="secondary" onClick={() => send.mutate(q.id)}>Send</Button>}
                    {q.status === 'SENT' && hasPermission('QUOTATION_APPROVE') && <>
                      <Button small variant="success" onClick={() => decide.mutate({ id: q.id, accept: true })}>Accept</Button>{' '}
                      <Button small variant="ghost" onClick={() => decide.mutate({ id: q.id, accept: false })}>Reject</Button>
                    </>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={quotations.data?.size ?? 15} totalElements={quotations.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      {creating && <QuoteModal onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['ws-quotes'] }); }} />}
      {detailId && <QuoteDetail id={detailId} onClose={() => setDetailId(null)} onConvert={() => convert.mutate(detailId)} converting={convert.isPending} />}
    </div>
  );
}

/** WHO-008 create quotation — prices resolve from the customer's price lists. */
export function QuoteModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [customerId, setCustomerId] = useState('');
  const [validUntil, setValidUntil] = useState('');
  const [paymentTerms, setPaymentTerms] = useState('');
  const [deliveryNotes, setDeliveryNotes] = useState('');
  const [lines, setLines] = useState<{ variantId: string; qty: number; sku: string; name: string }[]>([]);
  const [search, setSearch] = useState('');
  const products = useQuery({
    queryKey: ['ws-quote-variants', search],
    queryFn: () => posApi.search('', search, undefined, 10),
    enabled: search.length >= 2,
  });
  const customers = useQuery({ queryKey: ['ws-customers-all'], queryFn: () => wholesaleApi.customers({ size: 50 }) });
  const create = useMutation({
    mutationFn: () => wholesaleApi.createQuotation({
      customerId, validUntil: validUntil || undefined, paymentTerms: paymentTerms || undefined,
      deliveryNotes: deliveryNotes || undefined,
      items: lines.map((l) => ({ variantId: l.variantId, qty: l.qty })),
    }),
    onSuccess: () => { toast('success', 'Quotation created — prices frozen from the applicable list'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New quotation" onClose={onClose} width={700}>
      <div style={{ display: 'grid', gap: 10 }}>
        <Field label="Customer" required>
          <Select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">Select customer…</option>
            {(customers.data?.content ?? []).map((c) => <option key={c.id} value={c.id}>{c.code} — {c.businessName}</option>)}
          </Select>
        </Field>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
          <Field label="Valid until"><Input type="date" value={validUntil} onChange={(e) => setValidUntil(e.target.value)} /></Field>
          <Field label="Payment terms"><Input value={paymentTerms} onChange={(e) => setPaymentTerms(e.target.value)} /></Field>
        </div>
        <Field label="Delivery notes"><Input value={deliveryNotes} onChange={(e) => setDeliveryNotes(e.target.value)} /></Field>
        <Field label="Add products" hint="type to search; quantities price against the customer's list">
          <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="SKU / name…" />
        </Field>
        {products.data?.map((v) => (
          <div key={v.variantId} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', borderBottom: '1px solid var(--border)', padding: '4px 0' }}>
            <span style={{ fontSize: 'var(--text-sm)' }}>{v.sku} — {v.productName} ({v.sizeValue}) · {formatInr(v.sellingPrice)} · {v.availableQty} available</span>
            <Button small variant="secondary" onClick={() => {
              setLines((p) => p.some((l) => l.variantId === v.variantId) ? p : [...p, { variantId: v.variantId, qty: 10, sku: v.sku, name: v.productName }]);
            }}>Add</Button>
          </div>
        ))}
        {lines.map((l) => (
          <div key={l.variantId} style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <span style={{ flex: 1, fontSize: 'var(--text-sm)' }}>{l.sku}</span>
            <Input type="number" min="1" style={{ width: 90 }} value={l.qty}
              onChange={(e) => setLines((p) => p.map((x) => x.variantId === l.variantId ? { ...x, qty: Number(e.target.value) } : x))} />
            <Button small variant="ghost" onClick={() => setLines((p) => p.filter((x) => x.variantId !== l.variantId))}>✕</Button>
          </div>
        ))}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button disabled={!customerId || lines.length === 0 || create.isPending} onClick={() => create.mutate()}>
            {create.isPending ? 'Creating…' : 'Create quotation'}
          </Button>
        </div>
      </div>
    </Modal>
  );
}

/** WHO-009 quotation detail with the single-conversion action. */
function QuoteDetail({ id, onClose, onConvert, converting }: {
  id: string; onClose: () => void; onConvert: () => void; converting: boolean;
}) {
  const quote = useQuery({ queryKey: ['ws-quote', id], queryFn: () => wholesaleApi.quotation(id) });
  if (quote.isLoading) return <Spinner />;
  if (quote.isError) return <ErrorState message={(quote.error as Error).message} />;
  const q = quote.data!;
  return (
    <Modal open title={`Quotation ${q.quoteNo}`} onClose={onClose} width={760}>
      <div style={{ display: 'grid', gap: 10 }}>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          <Badge tone="muted">{q.status}</Badge>
          <span>{q.customerName}</span>
          {q.salespersonName && <span style={{ color: 'var(--ink-secondary)' }}>Salesperson: {q.salespersonName}</span>}
          {q.validUntil && <span style={{ color: 'var(--ink-secondary)' }}>Valid until {q.validUntil}</span>}
          {q.paymentTerms && <span style={{ color: 'var(--ink-secondary)' }}>{q.paymentTerms}</span>}
          {q.canConvert && <Button onClick={onConvert} disabled={converting}>
            {converting ? 'Converting…' : 'Convert to sales order'}</Button>}
          {q.convertedOrderId && <Button variant="secondary" onClick={() => {
            window.location.hash = `/wholesale/orders/${q.convertedOrderId}`;
            onClose();
          }}>View order</Button>}
        </div>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>#</th><th>SKU</th><th>Item</th><th className="num">Qty</th><th className="num">Rate</th><th>Source</th><th className="num">Total</th></tr></thead>
            <tbody>
              {q.items.map((i) => (
                <tr key={i.id}>
                  <td className="num">{i.lineNo}</td>
                  <td style={{ fontWeight: 600 }}>{i.sku}</td>
                  <td>{i.productName} {i.sizeValue ?? ''}</td>
                  <td className="num">{i.qty}</td>
                  <td className="num">{formatInr(i.unitPrice)}</td>
                  <td><Badge tone="muted">{i.priceSource ?? ''}</Badge></td>
                  <td className="num">{formatInr(i.lineTotal)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
        <div style={{ textAlign: 'right' }}>
          Subtotal {formatInr(q.subtotal)} · Discounts −{formatInr(q.discountTotal)} · Tax {formatInr(q.taxTotal)} · <b>Grand total {formatInr(q.grandTotal)}</b>
        </div>
        {q.deliveryNotes && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>Delivery: {q.deliveryNotes}</div>}
        {q.internalNotes && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>Notes: {q.internalNotes}</div>}
      </div>
    </Modal>
  );
}
