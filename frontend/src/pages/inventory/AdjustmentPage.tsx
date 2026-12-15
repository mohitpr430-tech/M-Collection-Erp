import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast, TableWrap, Modal,
} from '../../components/ui';
import { warehousesApi, inventoryApi, adjustmentsApi, type AdjustmentView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-009 Stock Adjustment (create + submit) · INV-010 Adjustment Approval
 * (approve/reject/post). Self-approval is blocked server-side by policy;
 * every line records before/after quantities.
 */
const REASONS = ['PHYSICAL_MISMATCH', 'DAMAGE', 'MISSING_STOCK', 'FOUND_STOCK', 'INCORRECT_ENTRY', 'OTHER'];

export function AdjustmentPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [drawer, setDrawer] = useState(false);
  const [warehouseId, setWarehouseId] = useState('');
  const [reasonCode, setReasonCode] = useState('PHYSICAL_MISMATCH');
  const [reasonNote, setReasonNote] = useState('');
  const [sku, setSku] = useState('');
  const [newQty, setNewQty] = useState('');
  const [lineLocation, setLineLocation] = useState('');
  const [rejection, setRejection] = useState<AdjustmentView | null>(null);
  const [rejectionReason, setRejectionReason] = useState('');
  const [page, setPage] = useState(0);

  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list });
  const locations = useQuery({
    queryKey: ['locations', warehouseId],
    queryFn: () => warehousesApi.locations(warehouseId),
    enabled: !!warehouseId,
  });
  const shelves = (locations.data ?? []).filter((l) => l.locationType === 'SHELF');
  const skuLookup = useQuery({
    queryKey: ['inv-sku', sku],
    queryFn: () => inventoryApi.search({ q: sku, size: 1 }),
    enabled: sku.length > 6,
  });
  const matched = (skuLookup.data?.content ?? [])[0];

  const list = useQuery({
    queryKey: ['adjustments', page],
    queryFn: () => adjustmentsApi.list(),
  });

  const create = useMutation({
    mutationFn: () => adjustmentsApi.create({
      warehouseId, reasonCode, reasonNote,
      lines: [{ variantId: matched!.variant_id, locationId: lineLocation, newQty }],
    }),
    onSuccess: () => {
      toast('success', 'Adjustment created as draft — submit it for approval');
      setDrawer(false); setSku(''); setNewQty(''); setReasonNote('');
      void queryClient.invalidateQueries({ queryKey: ['adjustments'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const act = useMutation({
    mutationFn: ({ id, action }: { id: string; action: 'submit' | 'approve' | 'post' }) =>
      action === 'submit' ? adjustmentsApi.submit(id) : action === 'approve' ? adjustmentsApi.approve(id) : adjustmentsApi.post(id),
    onSuccess: (_d, v) => {
      toast('success', `Adjustment ${v.action}`);
      void queryClient.invalidateQueries({ queryKey: ['adjustments'] });
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const reject = useMutation({
    mutationFn: () => adjustmentsApi.reject(rejection!.id, rejectionReason),
    onSuccess: () => { toast('success', 'Adjustment rejected'); setRejection(null); setRejectionReason(''); void queryClient.invalidateQueries({ queryKey: ['adjustments'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (!hasPermission('INVENTORY_VIEW')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the inventory permission to view this screen.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Adjustments"
        title="Stock Adjustments"
        subtitle="Controlled corrections with before/after quantities and an approval workflow — stock is never silently overwritten"
        actions={hasPermission('INVENTORY_ADJUSTMENT_CREATE') && <Button onClick={() => setDrawer(true)}>+ New adjustment</Button>}
      />
      {list.isLoading && <Spinner />}
      {list.isError && <ErrorState message={String(list.error)} onRetry={() => void list.refetch()} />}
      {(list.data?.content.length ?? 0) === 0 && !list.isLoading && (
        <div className="card"><EmptyState title="No adjustments" description="Create an adjustment when physical stock differs from the system (mismatch, damage, found stock)." /></div>
      )}
      {(list.data?.content ?? []).length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Doc</th><th>Reason</th><th>Lines</th><th>Status</th><th>Created</th><th>Actions</th></tr></thead>
            <tbody>
              {list.data!.content.map((a) => (
                <tr key={a.id}>
                  <td style={{ fontWeight: 600 }}>{a.adjustmentNo}</td>
                  <td>{a.reasonCode}<br /><span style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-xs)' }}>{a.reasonNote}</span></td>
                  <td>{a.lines.length}</td>
                  <td><StatusBadge status={a.status} /></td>
                  <td>{a.submittedAt ? new Date(a.submittedAt).toLocaleDateString() : '—'}</td>
                  <td>
                    <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                      {a.status === 'DRAFT' && hasPermission('INVENTORY_ADJUSTMENT_CREATE') && (
                        <button className="linklike" onClick={() => act.mutate({ id: a.id, action: 'submit' })}>submit</button>
                      )}
                      {a.status === 'SUBMITTED' && hasPermission('INVENTORY_ADJUSTMENT_APPROVE') && (
                        <>
                          <button className="linklike" onClick={() => act.mutate({ id: a.id, action: 'approve' })}>approve</button>
                          <button className="linklike" style={{ color: 'var(--danger)' }} onClick={() => setRejection(a)}>reject</button>
                        </>
                      )}
                      {a.status === 'APPROVED' && hasPermission('INVENTORY_ADJUSTMENT_APPROVE') && (
                        <button className="linklike" onClick={() => act.mutate({ id: a.id, action: 'post' })}>post to stock</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {(list.data?.totalElements ?? 0) > 20 && (
        <div style={{ marginTop: 10 }}>
          <button onClick={() => setPage((p) => Math.max(0, p - 1))} disabled={page === 0} className="btn btn-secondary">← Prev</button>
          <button onClick={() => setPage((p) => p + 1)} className="btn btn-secondary">Next →</button>
        </div>
      )}

      <Drawer open={drawer} onClose={() => setDrawer(false)} title="New stock adjustment">
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="Warehouse">
            <Select value={warehouseId} onChange={(e) => { setWarehouseId(e.target.value); setLineLocation(''); }} aria-label="Warehouse">
              <option value="">Select…</option>
              {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code}</option>)}
            </Select>
          </Field>
          <Field label="Reason code">
            <Select value={reasonCode} onChange={(e) => setReasonCode(e.target.value)} aria-label="Reason code">
              {REASONS.map((r) => <option key={r} value={r}>{r}</option>)}
            </Select>
          </Field>
          <Field label="Reason note (mandatory)"><Input value={reasonNote} onChange={(e) => setReasonNote(e.target.value)} aria-label="Reason note" /></Field>
          <Field label="Variant SKU"><Input value={sku} onChange={(e) => setSku(e.target.value)} aria-label="Variant SKU" /></Field>
          {matched && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>{matched.product_name} · current on hand at {matched.location_code}: <strong>{matched.on_hand_qty}</strong></div>}
          <Field label="Location">
            <Select value={lineLocation} onChange={(e) => setLineLocation(e.target.value)} aria-label="Location" disabled={!warehouseId}>
              <option value="">Select…</option>
              {shelves.map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}
            </Select>
          </Field>
          <Field label="Correct quantity (after adjustment)"><Input type="number" min={0} value={newQty} onChange={(e) => setNewQty(e.target.value)} aria-label="New quantity" /></Field>
          <Button onClick={() => create.mutate()} disabled={!warehouseId || !lineLocation || !matched || !newQty || !reasonNote || create.isPending}>
            Create adjustment
          </Button>
        </div>
      </Drawer>

      <Modal open={!!rejection} onClose={() => setRejection(null)} title={`Reject ${rejection?.adjustmentNo ?? ''}`}>
        <div style={{ display: 'grid', gap: 10 }}>
          <Field label="Rejection reason (mandatory)"><Input value={rejectionReason} onChange={(e) => setRejectionReason(e.target.value)} aria-label="Rejection reason" /></Field>
          <Button onClick={() => reject.mutate()} disabled={!rejectionReason || reject.isPending}>Reject adjustment</Button>
        </div>
      </Modal>
    </>
  );
}
