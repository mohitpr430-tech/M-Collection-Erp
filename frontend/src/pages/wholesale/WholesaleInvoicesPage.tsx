import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal,
} from '../../components/ui';
import { wholesaleApi, type InvoiceView } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

/** WHO-014 wholesale invoice history + detail (printable via browser). */
export default function WholesaleInvoicesPage() {
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [detail, setDetail] = useState<InvoiceView | null>(null);

  const invoices = useQuery({
    queryKey: ['ws-invoices', q, status, page],
    queryFn: () => wholesaleApi.invoices({ q, status, page, size: 15 }),
  });
  const rows = invoices.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader title="Wholesale invoices" subtitle="Unified MC-INV series; due dates from customer credit periods" />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Invoice / customer"><Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} /></Field>
        <Field label="Payment">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option><option value="COMPLETED">Completed</option><option value="CANCELLED">Cancelled</option>
          </Select>
        </Field>
      </div>
      {invoices.isLoading && <Spinner />}
      {invoices.isError && <ErrorState message={(invoices.error as Error).message} />}
      {rows.length === 0 && !invoices.isLoading && !invoices.isError && <EmptyState title="No wholesale invoices yet" description="Generate them from fulfilled sales orders." />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Invoice</th><th>Customer</th><th>Date</th><th>Due</th><th className="num">Total</th><th className="num">Outstanding</th><th>Payment</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((i) => (
                <tr key={i.id} onClick={() => setDetail(i)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{i.invoiceNo}</td>
                  <td>{i.customerName}</td>
                  <td>{i.invoiceDate}</td>
                  <td>{i.dueDate ?? '—'}</td>
                  <td className="num">{formatInr(i.grandTotal)}</td>
                  <td className="num">{formatInr(i.outstanding)}</td>
                  <td><Badge tone={i.paymentStatus === 'PAID' ? 'success' : i.paymentStatus === 'PARTIALLY_PAID' ? 'warning' : 'muted'}>{i.paymentStatus.replaceAll('_', ' ')}</Badge></td>
                  <td><Badge tone={i.status === 'COMPLETED' ? 'success' : 'danger'}>{i.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={invoices.data?.size ?? 15} totalElements={invoices.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
      {detail && (
        <Modal open title={`Invoice ${detail.invoiceNo}`} onClose={() => setDetail(null)} width={760}>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginBottom: 8 }}>
            <Button small onClick={() => window.print()}>Print</Button>
          </div>
          <div style={{ background: '#fff', color: '#111', padding: 20, maxWidth: 680, margin: '0 auto' }}>
            <div style={{ textAlign: 'center', borderBottom: '2px solid #17365d', paddingBottom: 8 }}>
              <b style={{ color: '#17365d', fontSize: '1.1em' }}>M COLLECTION</b>
              <div>Invoice {detail.invoiceNo} · {detail.invoiceDate}{detail.dueDate ? ` · due ${detail.dueDate}` : ''}</div>
              <div style={{ fontSize: 12 }}>{detail.customerName}{detail.customerGstin ? ` · GSTIN ${detail.customerGstin}` : ''}</div>
            </div>
            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13, marginTop: 8 }}>
              <thead><tr>{['Item', 'Qty', 'Rate', 'Disc%', 'Taxable', 'GST', 'Total'].map((h) => (
                <th key={h} style={{ textAlign: 'left', borderBottom: '1px solid #ccc', padding: 4 }}>{h}</th>))}</tr></thead>
              <tbody>
                {detail.items.map((i) => (
                  <tr key={i.id}>
                    <td style={{ padding: 4 }}>{i.productName}<br /><span style={{ color: '#666' }}>{i.sku} · {i.sizeValue ?? ''}</span></td>
                    <td style={{ padding: 4 }}>{i.qty}</td>
                    <td style={{ padding: 4 }}>{formatInr(i.unitPrice)}</td>
                    <td style={{ padding: 4 }}>{i.discountPercent}%</td>
                    <td style={{ padding: 4 }}>{formatInr(i.taxableValue)}</td>
                    <td style={{ padding: 4 }}>{formatInr(i.cgst + i.sgst + i.igst)}</td>
                    <td style={{ padding: 4, textAlign: 'right' }}>{formatInr(i.lineTotal)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div style={{ marginTop: 8, textAlign: 'right' }}>
              <div>Subtotal: {formatInr(detail.subtotal)}</div>
              {detail.discountTotal > 0 && <div>Discounts: −{formatInr(detail.discountTotal)}</div>}
              <div>Tax: {formatInr(detail.taxTotal)}</div>
              <div style={{ fontWeight: 700 }}>Grand total: {formatInr(detail.grandTotal)}</div>
              <div>Paid: {formatInr(detail.paidTotal)} · Credit notes: {formatInr(detail.creditNoteTotal)}</div>
              <div style={{ fontWeight: 700 }}>Outstanding: {formatInr(detail.outstanding)} ({detail.paymentStatus})</div>
              {detail.paymentTerms && <div style={{ fontSize: 12 }}>Terms: {detail.paymentTerms}</div>}
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
