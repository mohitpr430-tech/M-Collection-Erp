import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, Textarea, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { salesApi, type SaleView } from '../../api/pos';
import { formatInr } from '../../lib/format';

function PayStatusBadge({ status }: { status: string }) {
  const tone = status === 'PAID' ? 'success' : status === 'PARTIALLY_PAID' ? 'warning' : 'muted';
  return <Badge tone={tone as 'success' | 'warning' | 'muted'}>{status.replaceAll('_', ' ')}</Badge>;
}

/** POS-007 sales history with invoice search + filters. */
export default function SalesHistoryPage() {
  const navigate = useNavigate();
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [paymentStatus, setPaymentStatus] = useState('');
  const [mobile, setMobile] = useState('');
  const [page, setPage] = useState(0);
  const sales = useQuery({
    queryKey: ['pos-sales', q, status, paymentStatus, mobile, page],
    queryFn: () => salesApi.list({ q, status, paymentStatus, mobile: mobile || undefined, page, size: 15 }),
  });
  const rows = sales.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader title="Sales history" subtitle="Every invoice, searchable — reprint and manage from the detail view" />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Invoice / customer"><Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="MC-INV-…" /></Field>
        <Field label="Customer mobile"><Input value={mobile} onChange={(e) => { setMobile(e.target.value); setPage(0); }} /></Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option><option value="COMPLETED">Completed</option><option value="CANCELLED">Cancelled</option>
          </Select>
        </Field>
        <Field label="Payment">
          <Select value={paymentStatus} onChange={(e) => { setPaymentStatus(e.target.value); setPage(0); }}>
            <option value="">All</option><option value="PAID">Paid</option><option value="PARTIALLY_PAID">Partially paid</option><option value="PENDING">Pending</option>
          </Select>
        </Field>
      </div>
      {sales.isLoading && <Spinner />}
      {sales.isError && <ErrorState message={(sales.error as Error).message} />}
      {rows.length === 0 && !sales.isLoading && !sales.isError && <EmptyState title="No sales yet" description="Completed POS invoices appear here." />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Invoice</th><th>Cashier</th><th>Customer</th><th>Methods</th><th className="num">Total</th><th className="num">Paid</th><th className="num">Balance</th><th>Status</th><th>Payment</th></tr></thead>
            <tbody>
              {rows.map((s) => (
                <tr key={s.id} onClick={() => navigate(`/pos/sales/${s.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{s.invoiceNo}</td>
                  <td>{s.cashierName}</td>
                  <td>{s.customerName ?? 'Walk-in'}</td>
                  <td><Badge tone="muted">{s.paymentMethods || '—'}</Badge></td>
                  <td className="num">{formatInr(s.grandTotal)}</td>
                  <td className="num">{formatInr(s.paidTotal)}</td>
                  <td className="num">{s.balanceDue > 0 ? formatInr(s.balanceDue) : '—'}</td>
                  <td><Badge tone={s.status === 'COMPLETED' ? 'success' : 'danger'}>{s.status}</Badge></td>
                  <td><PayStatusBadge status={s.paymentStatus} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={sales.data?.size ?? 15} totalElements={sales.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </div>
  );
}

/** POS-008 sale details: invoice view/reprint, payment verification, cancel, returns. */
export function SaleDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [invoice, setInvoice] = useState<SaleView | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState('');

  const sale = useQuery({ queryKey: ['pos-sale', id], queryFn: () => salesApi.get(id!) });
  const returns = useQuery({ queryKey: ['pos-sale-returns', id], queryFn: () => salesApi.returnsForSale(id!) });

  const reprint = useMutation({
    mutationFn: () => salesApi.invoice(id!, true),
    onSuccess: (s) => { setInvoice(s); toast('info', 'Reprint recorded in audit'); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Reprint failed'),
  });
  const verify = useMutation({
    mutationFn: (pid: string) => salesApi.verify(id!, pid, true),
    onSuccess: () => { toast('success', 'Payment verified'); void qc.invalidateQueries({ queryKey: ['pos-sale', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Verification failed'),
  });
  const fail = useMutation({
    mutationFn: (pid: string) => salesApi.verify(id!, pid, false),
    onSuccess: () => { toast('info', 'Payment marked failed'); void qc.invalidateQueries({ queryKey: ['pos-sale', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const cancel = useMutation({
    mutationFn: () => salesApi.cancel(id!, reason),
    onSuccess: () => { toast('success', 'Sale cancelled — stock reversed'); setCancelling(false); void qc.invalidateQueries({ queryKey: ['pos-sale', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Cancellation failed'),
  });

  if (sale.isLoading) return <Spinner />;
  if (sale.isError) return <ErrorState message={(sale.error as Error).message} />;
  const s = sale.data!;
  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/pos/sales')}>Sales</button>}
        title={`Invoice ${s.invoiceNo}`}
        subtitle={`${s.cashierName} · ${new Date(s.createdAt).toLocaleString('en-IN')} · ${s.warehouseCode}`}
        actions={<>
          <Badge tone={s.status === 'COMPLETED' ? 'success' : 'danger'}>{s.status}</Badge>
          <PayStatusBadge status={s.paymentStatus} />
          {hasPermission('POS_REPRINT_INVOICE') && <Button small variant="secondary" onClick={() => reprint.mutate()}>Reprint</Button>}
          {hasPermission('POS_CREATE_RETURN') && s.status === 'COMPLETED' && (
            <Button small onClick={() => navigate(`/pos/sales/${id}/return`)}>Return / exchange</Button>
          )}
          {s.canCancel && <Button small variant="danger" onClick={() => setCancelling(true)}>Cancel sale</Button>}
        </>}
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 10, marginBottom: 12 }}>
        {[
          ['Subtotal', s.subtotal], ['Discounts', s.itemDiscountTotal + s.invoiceDiscount],
          ['Tax', s.taxTotal], ['Grand total', s.grandTotal], ['Paid', s.paidTotal],
          ['Balance due', s.balanceDue], ['Change due', s.changeDue],
        ].map(([l, v]) => (
          <div key={l as string} className="card" style={{ padding: '10px 14px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
            <div style={{ fontWeight: 700 }}>{formatInr(v as number)}</div>
          </div>
        ))}
      </div>

      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>#</th><th>SKU</th><th>Item</th><th>Size</th><th className="num">Qty</th><th className="num">Rate</th><th className="num">Disc</th><th className="num">Tax</th><th className="num">Total</th></tr></thead>
          <tbody>
            {s.items.map((i) => (
              <tr key={i.id}>
                <td className="num">{i.lineNo}</td>
                <td style={{ fontWeight: 600 }}>{i.sku}</td>
                <td>{i.productName}{i.priceOverridden && <Badge tone="warning">override</Badge>}</td>
                <td>{i.sizeValue ?? '—'}</td>
                <td className="num">{i.qty}</td>
                <td className="num">{formatInr(i.unitPrice)}</td>
                <td className="num">{i.discountPercent}%</td>
                <td className="num">{formatInr(i.cgst + i.sgst + i.igst)}</td>
                <td className="num">{formatInr(i.lineTotal)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '14px 0 8px' }}>Payments</h3>
      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>Method</th><th className="num">Amount</th><th>Reference</th><th>Status</th><th>Verified by</th><th></th></tr></thead>
          <tbody>
            {s.payments.map((p) => (
              <tr key={p.id}>
                <td><Badge tone="muted">{p.method}</Badge></td>
                <td className="num">{formatInr(p.amount)}{p.tenderedAmount && p.tenderedAmount > p.amount ? ` (tendered ${formatInr(p.tenderedAmount)})` : ''}</td>
                <td>{p.txnId ?? p.referenceNo ?? '—'}</td>
                <td><Badge tone={p.status === 'PAID' ? 'success' : p.status === 'PENDING' ? 'warning' : 'muted'}>{p.status.replaceAll('_', ' ')}</Badge></td>
                <td>{p.verifiedByName ?? '—'}</td>
                <td>
                  {p.status === 'PENDING' && hasPermission('POS_VERIFY_UPI') && (
                    <>
                      <Button small variant="success" onClick={() => verify.mutate(p.id)}>Verify</Button>{' '}
                      <Button small variant="ghost" onClick={() => fail.mutate(p.id)}>Mark failed</Button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>

      {(returns.data?.length ?? 0) > 0 && (
        <>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: '14px 0 8px' }}>Returns</h3>
          {returns.data!.map((r) => (
            <div key={r.id} style={{ fontSize: 'var(--text-sm)', display: 'flex', gap: 10, alignItems: 'baseline' }}>
              <Badge tone={r.status === 'POSTED' ? 'success' : 'muted'}>{r.returnNo}</Badge>
              <span>{formatInr(r.refundAmount)} via {r.refundMethod}</span>
              <span style={{ color: 'var(--ink-secondary)' }}>{r.status}</span>
            </div>
          ))}
        </>
      )}

      {invoice && <InvoicePreview sale={invoice} onClose={() => setInvoice(null)} />}
      <Modal open={cancelling} title="Cancel sale" onClose={() => setCancelling(false)}>
        <form onSubmit={(e) => { e.preventDefault(); cancel.mutate(); }} style={{ display: 'grid', gap: 10 }}>
          <Field label="Reason" required hint="Stock returns to the pick locations; payments are cancelled">
            <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} required />
          </Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
            <Button type="button" variant="secondary" onClick={() => setCancelling(false)}>Keep</Button>
            <Button type="submit" variant="danger" disabled={cancel.isPending}>Cancel sale</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

function InvoicePreview({ sale, onClose }: { sale: SaleView; onClose: () => void }) {
  return (
    <Modal open title={`Reprint ${sale.invoiceNo}`} onClose={onClose} width={720}>
      <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 8 }}>
        <Button small onClick={() => window.print()}>Print</Button>
      </div>
      <div style={{ background: '#fff', color: '#111', padding: 20, maxWidth: 640, margin: '0 auto' }}>
        <div style={{ textAlign: 'center', borderBottom: '2px solid #17365d', paddingBottom: 8 }}>
          <b style={{ color: '#17365d' }}>M COLLECTION — {sale.invoiceNo}</b>
          <div style={{ fontSize: 12 }}>{new Date(sale.createdAt).toLocaleString('en-IN')} · REPRINT</div>
        </div>
        <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13, marginTop: 8 }}>
          <tbody>
            {sale.items.map((i) => (
              <tr key={i.id}><td style={{ padding: 4 }}>{i.qty} × {i.sku}</td><td style={{ padding: 4, textAlign: 'right' }}>{formatInr(i.lineTotal)}</td></tr>
            ))}
          </tbody>
        </table>
        <div style={{ textAlign: 'right', marginTop: 8 }}>Grand total: <b>{formatInr(sale.grandTotal)}</b></div>
        {sale.invoiceFooter && <div style={{ textAlign: 'center', marginTop: 8, fontSize: 12 }}>{sale.invoiceFooter}</div>}
      </div>
    </Modal>
  );
}
