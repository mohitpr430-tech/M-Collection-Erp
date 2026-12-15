import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge, Button, Modal, Field, Textarea, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { purchaseOrdersApi, grnApi, type PoView } from '../../api/procurement';
import { formatInr, formatDateOnly } from '../../lib/format';
import { PoStatusBadge } from './PoListPage';

/** PUR-006 order details + PUR-007 approval actions + receiving progress. */
export default function PoDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [rejecting, setRejecting] = useState(false);
  const [reason, setReason] = useState('');

  const po = useQuery({ queryKey: ['purchase-order', id], queryFn: () => purchaseOrdersApi.get(id!) });

  const act = useMutation({
    mutationFn: ({ action, body }: { action: string; body?: unknown }) => {
      switch (action) {
        case 'submit': return purchaseOrdersApi.submit(id!);
        case 'approve': return purchaseOrdersApi.approve(id!);
        case 'reject': return purchaseOrdersApi.reject(id!, String(body));
        case 'send': return purchaseOrdersApi.send(id!, (body as { supplierRefNo?: string })?.supplierRefNo);
        case 'hold': return purchaseOrdersApi.hold(id!, String(body));
        case 'resume': return purchaseOrdersApi.resume(id!);
        case 'cancel': return purchaseOrdersApi.cancel(id!, String(body));
        case 'close': return purchaseOrdersApi.close(id!);
        default: throw new Error('unknown action');
      }
    },
    onSuccess: () => { toast('success', 'Done'); void qc.invalidateQueries({ queryKey: ['purchase-order', id] }); setRejecting(false); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Action failed'),
  });

  if (po.isLoading) return <Spinner />;
  if (po.isError) return <ErrorState message={(po.error as Error).message} />;
  const p = po.data!;
  const st = p.status;
  const canReceive = ['APPROVED', 'SENT_TO_SUPPLIER', 'PARTIALLY_RECEIVED'].includes(st);

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/orders')}>Purchase orders</button>}
        title={`${p.poNumber} · ${p.supplierName}`}
        subtitle={`${p.warehouseCode ?? ''} · ordered ${formatDateOnly(p.orderDate)}${p.expectedDelivery ? ` · expected ${formatDateOnly(p.expectedDelivery)}` : ''}${p.supplierRefNo ? ` · supplier ref ${p.supplierRefNo}` : ''}`}
        actions={<>
          <PoStatusBadge status={st} />
          {st === 'DRAFT' && hasPermission('PURCHASE_EDIT') && (
            <Button small variant="secondary" onClick={() => navigate(`/purchase/orders/${id}/edit`)}>Edit</Button>
          )}
          {['DRAFT', 'REJECTED'].includes(st) && hasPermission('PURCHASE_SUBMIT') && (
            <Button small onClick={() => act.mutate({ action: 'submit' })}>Submit for approval</Button>
          )}
          {['PENDING_APPROVAL', 'SUBMITTED'].includes(st) && hasPermission('PURCHASE_APPROVE') && (
            <>
              <Button small onClick={() => act.mutate({ action: 'approve' })}>Approve</Button>
              <Button small variant="danger" onClick={() => setRejecting(true)}>Reject</Button>
            </>
          )}
          {st === 'APPROVED' && hasPermission('PURCHASE_EDIT') && (
            <Button small onClick={() => {
              const ref = window.prompt('Supplier reference number (optional):');
              if (ref !== null) act.mutate({ action: 'send', body: { supplierRefNo: ref } });
            }}>Send to supplier</Button>
          )}
          {['PENDING_APPROVAL', 'APPROVED', 'SENT_TO_SUPPLIER'].includes(st) && hasPermission('PURCHASE_APPROVE') && (
            <Button small variant="secondary" onClick={() => { const why = window.prompt('Hold reason:'); if (why) act.mutate({ action: 'hold', body: why }); }}>Hold</Button>
          )}
          {st === 'ON_HOLD' && hasPermission('PURCHASE_APPROVE') && (
            <Button small variant="secondary" onClick={() => act.mutate({ action: 'resume' })}>Resume</Button>
          )}
          {canReceive && hasPermission('GRN_CREATE') && (
            <Button small variant="success" onClick={() => navigate(`/purchase/receiving/new?poId=${id}`)}>Receive goods</Button>
          )}
          {['FULLY_RECEIVED', 'PARTIALLY_RECEIVED'].includes(st) && hasPermission('PURCHASE_APPROVE') && (
            <Button small variant="secondary" onClick={() => act.mutate({ action: 'close' })}>Close</Button>
          )}
          {st !== 'CLOSED' && hasPermission('PURCHASE_CANCEL') && (
            <Button small variant="secondary" onClick={() => { const why = window.prompt('Cancellation reason:'); if (why) act.mutate({ action: 'cancel', body: why }); }}>Cancel</Button>
          )}
          <Button small variant="ghost" onClick={() => window.print()}>Print / PDF</Button>
        </>}
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10, marginBottom: 14 }}>
        {[
          ['Ordered', String(p.totalOrderedQty)],
          ['Received', String(p.totalReceivedQty)],
          ['Remaining', String(Number(p.totalOrderedQty) - Number(p.totalReceivedQty))],
          ['Subtotal', formatInr(p.subtotal)],
          ['Discount', formatInr(p.discountTotal)],
          ['Tax', formatInr(p.taxTotal)],
          ['Grand total', formatInr(p.grandTotal)],
        ].map(([l, v]) => (
          <div key={l} className="card" style={{ padding: '10px 14px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
            <div style={{ fontWeight: 700 }}>{v}</div>
          </div>
        ))}
      </div>

      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>#</th><th>SKU</th><th>Article</th><th>Size</th><th>Origin</th><th>Packaging</th><th>Unit</th><th className="num">Ordered</th><th className="num">Received</th><th className="num">Remaining</th><th className="num">Price</th><th className="num">Line total</th></tr></thead>
          <tbody>
            {p.lines.map((l) => (
              <tr key={l.id}>
                <td className="num">{l.lineNo}</td>
                <td style={{ fontWeight: 600 }}>{l.sku}</td>
                <td>{l.article ?? '—'}</td>
                <td>{l.sizeValue ?? '—'}</td>
                <td><Badge tone="muted">{l.origin ?? '—'}</Badge></td>
                <td>{l.packaging}</td>
                <td>{l.unit}</td>
                <td className="num">{l.orderedQty}</td>
                <td className="num">{l.receivedQty}</td>
                <td className="num">{l.remainingQty}</td>
                <td className="num">{formatInr(l.unitPrice)}</td>
                <td className="num">{formatInr(l.lineTotal)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '16px 0 8px' }}>Workflow history</h3>
      {p.approvals.length === 0 && <EmptyState title="No workflow events yet" />}
      <div style={{ display: 'grid', gap: 6 }}>
        {p.approvals.map((a) => (
          <div key={a.id} style={{ fontSize: 'var(--text-sm)', display: 'flex', gap: 10, alignItems: 'baseline' }}>
            <Badge tone={a.action === 'APPROVE' ? 'success' : a.action === 'REJECT' || a.action === 'CANCEL' ? 'danger' : 'muted'}>{a.action}</Badge>
            <span style={{ color: 'var(--ink-secondary)' }}>{new Date(a.actedAt).toLocaleString()}</span>
            <span>{a.actorName ?? ''}</span>
            <span style={{ color: 'var(--ink-muted)' }}>{a.comment ?? ''}</span>
          </div>
        ))}
      </div>

      <Modal open={rejecting} title="Reject purchase order" onClose={() => setRejecting(false)}>
        <form onSubmit={(e) => { e.preventDefault(); act.mutate({ action: 'reject', body: reason }); }} style={{ display: 'grid', gap: 10 }}>
          <Field label="Reason" required><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} required /></Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
            <Button type="button" variant="secondary" onClick={() => setRejecting(false)}>Cancel</Button>
            <Button type="submit" variant="danger">Reject</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

/** PUR-008 print view (browser print → PDF). */
export function PoPrintPage() {
  const { id } = useParams();
  const po = useQuery({ queryKey: ['purchase-order', id], queryFn: () => purchaseOrdersApi.get(id!) });
  if (po.isLoading) return <Spinner />;
  if (po.isError) return <ErrorState message={(po.error as Error).message} />;
  const p = po.data!;
  return (
    <div style={{ maxWidth: 760, margin: '0 auto', padding: 24, background: '#fff', color: '#111' }} id="po-print">
      <div style={{ display: 'flex', justifyContent: 'space-between', borderBottom: '2px solid #17365d', paddingBottom: 12, marginBottom: 16 }}>
        <div>
          <h1 style={{ margin: 0, fontSize: 20, color: '#17365d' }}>M COLLECTION — PURCHASE ORDER</h1>
          <div style={{ color: '#555', fontSize: 13 }}>{p.poNumber} · {p.orderDate}</div>
        </div>
        <div style={{ textAlign: 'right', fontSize: 13, color: '#333' }}>
          <div><b>Supplier:</b> {p.supplierName} ({p.supplierCode})</div>
          <div><b>Warehouse:</b> {p.warehouseCode}</div>
          <div><b>Status:</b> {p.status}</div>
          {p.supplierRefNo && <div><b>Supplier ref:</b> {p.supplierRefNo}</div>}
        </div>
      </div>
      <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13 }}>
        <thead>
          <tr style={{ background: '#eff4ff' }}>
            {['SKU', 'Article', 'Size', 'Origin', 'Qty', 'Unit', 'Price', 'Total'].map((h) => (
              <th key={h} style={{ border: '1px solid #d7dfe8', padding: '6px 8px', textAlign: 'left' }}>{h}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {p.lines.map((l) => (
            <tr key={l.id}>
              {([l.sku, l.article ?? '', l.sizeValue ?? '', l.origin ?? '', String(l.orderedQty), l.unit,
                formatInr(l.unitPrice), formatInr(l.lineTotal)] as string[]).map((c, i) => (
                <td key={i} style={{ border: '1px solid #d7dfe8', padding: '6px 8px', textAlign: i >= 4 ? 'right' : 'left' }}>{c}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <div style={{ marginTop: 16, textAlign: 'right', fontSize: 14 }}>
        <div>Subtotal: {formatInr(p.subtotal)}</div>
        <div>Discount: −{formatInr(p.discountTotal)}</div>
        <div>Tax: {formatInr(p.taxTotal)}</div>
        <div style={{ fontWeight: 700, fontSize: 16 }}>Grand total: {formatInr(p.grandTotal)} {p.currency}</div>
      </div>
      {p.notes && <p style={{ fontSize: 12, color: '#555' }}>Notes: {p.notes}</p>}
      <p style={{ fontSize: 11, color: '#888', marginTop: 24 }}>
        Goods are received only via an approved GRN (MC-GRN-…). This document is generated from the ERP; no signature required for internal approval trail.
      </p>
    </div>
  );
}

export type { PoView };
