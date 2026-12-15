import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge, Button, Field, Select, Modal, Textarea, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { requisitionsApi, purchaseOrdersApi } from '../../api/procurement';
import { formatDateOnly, formatInr } from '../../lib/format';
import { procurementLookups } from '../../api/procurement';

/** PUR-003 requisition details with approval + conversion workflow. */
export default function RequisitionDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [converting, setConverting] = useState(false);
  const [rejecting, setRejecting] = useState(false);
  const [reason, setReason] = useState('');

  const req = useQuery({ queryKey: ['requisition', id], queryFn: () => requisitionsApi.get(id!) });

  const act = useMutation({
    mutationFn: ({ action, body }: { action: 'submit' | 'approve' | 'reject' | 'cancel'; body?: unknown }) => {
      if (action === 'submit') return requisitionsApi.submit(id!);
      if (action === 'approve') return requisitionsApi.approve(id!);
      if (action === 'reject') return requisitionsApi.reject(id!, String(body));
      return requisitionsApi.cancel(id!, String(body));
    },
    onSuccess: (_d, v) => {
      toast('success', `Requisition ${v.action === 'submit' ? 'submitted' : v.action === 'approve' ? 'approved' : v.action}`);
      void qc.invalidateQueries({ queryKey: ['requisition', id] });
      setRejecting(false);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const convert = useMutation({
    mutationFn: (warehouseId: string) => requisitionsApi.convert(id!, warehouseId),
    onSuccess: (po) => {
      toast('success', 'Purchase order created (draft)');
      void qc.invalidateQueries({ queryKey: ['requisition', id] });
      setConverting(false);
      navigate(`/purchase/orders/${(po as { id: string }).id}`);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Conversion failed'),
  });

  if (req.isLoading) return <Spinner />;
  if (req.isError) return <ErrorState message={(req.error as Error).message} />;
  const r = req.data!;
  const status = r.status;
  const tone = status === 'APPROVED' || status === 'CONVERTED' ? 'success' : status === 'SUBMITTED' ? 'warning' : status === 'REJECTED' || status === 'CANCELLED' ? 'danger' : 'muted';

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/requisitions')}>Requisitions</button>}
        title={`Requisition ${r.requisitionNo}`}
        subtitle={`${r.priority} priority · requested by ${r.requestedByName}${r.expectedDate ? ` · expected ${formatDateOnly(r.expectedDate)}` : ''}`}
        actions={<>
          <Badge tone={tone as 'success' | 'warning' | 'danger' | 'muted'}>{status}</Badge>
          {status === 'DRAFT' && hasPermission('PURCHASE_SUBMIT') && (
            <Button small onClick={() => act.mutate({ action: 'submit' })} disabled={act.isPending}>Submit</Button>
          )}
          {status === 'SUBMITTED' && hasPermission('PURCHASE_APPROVE') && (
            <>
              <Button small onClick={() => act.mutate({ action: 'approve' })} disabled={act.isPending}>Approve</Button>
              <Button small variant="danger" onClick={() => setRejecting(true)}>Reject</Button>
            </>
          )}
          {status === 'APPROVED' && hasPermission('PURCHASE_CREATE') && (
            <Button small onClick={() => setConverting(true)}>Convert to PO</Button>
          )}
          {['DRAFT', 'SUBMITTED', 'APPROVED'].includes(status) && hasPermission('PURCHASE_CANCEL') && (
            <Button small variant="secondary" onClick={() => { const why = window.prompt('Cancellation reason:'); if (why) act.mutate({ action: 'cancel', body: why }); }}>Cancel</Button>
          )}
          {status === 'CONVERTED' && r.convertedPoId && (
            <Button small variant="secondary" onClick={() => navigate(`/purchase/orders/${r.convertedPoId}`)}>
              View PO {r.convertedPoNumber}
            </Button>
          )}
        </>}
      />

      {r.rejectionReason && (
        <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '10px 14px', borderRadius: 6, marginBottom: 12 }}>
          Rejected: {r.rejectionReason}
        </div>
      )}

      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>#</th><th>Product</th><th>Variant</th><th>SKU</th><th className="num">Qty</th><th>Preferred supplier</th><th className="num">Expected price</th></tr></thead>
          <tbody>
            {r.lines.map((l, i) => (
              <tr key={l.id}>
                <td className="num">{i + 1}</td>
                <td style={{ fontWeight: 600 }}>{l.productName}</td>
                <td>{l.sizeValue ?? '—'}</td>
                <td>{l.sku}</td>
                <td className="num">{l.requestedQty}</td>
                <td>{l.preferredSupplierName ?? '—'}</td>
                <td className="num">{l.expectedUnitPrice != null ? formatInr(l.expectedUnitPrice) : '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>
      {r.lines.length === 0 && <EmptyState title="No lines" />}

      <Modal open={converting} title="Convert requisition to purchase order" onClose={() => setConverting(false)}>
        <ConvertForm onConfirm={(warehouseId) => convert.mutate(warehouseId)} busy={convert.isPending} />
      </Modal>

      <Modal open={rejecting} title="Reject requisition" onClose={() => setRejecting(false)}>
        <form onSubmit={(e) => { e.preventDefault(); act.mutate({ action: 'reject', body: reason }); }} style={{ display: 'grid', gap: 10 }}>
          <Field label="Reason" required>
            <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} required />
          </Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
            <Button type="button" variant="secondary" onClick={() => setRejecting(false)}>Cancel</Button>
            <Button type="submit" variant="danger" disabled={act.isPending}>Reject</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}

function ConvertForm({ onConfirm, busy }: { onConfirm: (warehouseId: string) => void; busy: boolean }) {
  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: procurementLookups.warehouses });
  const [warehouseId, setWarehouseId] = useState('');
  return (
    <form onSubmit={(e) => { e.preventDefault(); onConfirm(warehouseId); }} style={{ display: 'grid', gap: 10 }}>
      <Field label="Receiving warehouse" required>
        <Select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} required>
          <option value="">Select warehouse…</option>
          {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code} — {w.name}</option>)}
        </Select>
      </Field>
      <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', margin: 0 }}>
        Creates a DRAFT purchase order from the approved lines using each line's preferred supplier and expected price.
        The requisition becomes CONVERTED and can no longer change inventory (it never did).
      </p>
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
        <Button type="submit" disabled={busy || !warehouseId}>{busy ? 'Converting…' : 'Convert'}</Button>
      </div>
    </form>
  );
}
