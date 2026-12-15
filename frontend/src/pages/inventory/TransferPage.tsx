import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState, toast, TableWrap, Modal,
} from '../../components/ui';
import { warehousesApi, inventoryApi, movementsApi, type MovementRow } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-007 Stock Movement · INV-008 Location Transfer.
 * Transfers validate available stock + destination capacity server-side;
 * partial quantities are allowed; reversals post compensating movements.
 */
export function TransferPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [drawer, setDrawer] = useState(false);
  const [warehouseId, setWarehouseId] = useState('');
  const [fromId, setFromId] = useState('');
  const [toId, setToId] = useState('');
  const [sku, setSku] = useState('');
  const [qty, setQty] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [reversing, setReversing] = useState<MovementRow | null>(null);
  const [reversalReason, setReversalReason] = useState('');
  const [page, setPage] = useState(0);
  const size = 20;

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
  const movements = useQuery({
    queryKey: ['movements', page],
    queryFn: () => movementsApi.list({ page, size }),
  });

  const transfer = useMutation({
    mutationFn: () => movementsApi.transfer({
      warehouseId, fromLocationId: fromId, toLocationId: toId,
      variantId: matched!.variant_id, quantity: qty,
      reason: 'Shelf transfer', capacityOverrideReason: overrideReason || undefined,
    }, crypto.randomUUID()),
    onSuccess: (r) => {
      toast('success', `Transfer posted: ${r.movementNo}`);
      setDrawer(false); setSku(''); setQty(''); setOverrideReason('');
      void queryClient.invalidateQueries({ queryKey: ['movements'] });
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const reverse = useMutation({
    mutationFn: () => movementsApi.reverse(reversing!.id, reversalReason || 'Reversal'),
    onSuccess: () => {
      toast('success', 'Reversal posted (compensating ledger rows)');
      setReversing(null); setReversalReason('');
      void queryClient.invalidateQueries({ queryKey: ['movements'] });
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (!hasPermission('INVENTORY_VIEW')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the inventory permission to view this screen.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Movements"
        title="Stock Movements & Transfers"
        subtitle="Moving stock between shelves never creates or destroys inventory — source −qty, destination +qty, both in the ledger"
        actions={hasPermission('INVENTORY_MOVEMENT_CREATE') && <Button onClick={() => setDrawer(true)}>+ Transfer stock</Button>}
      />

      {movements.isLoading && <Spinner />}
      {movements.isError && <ErrorState message={String(movements.error)} onRetry={() => void movements.refetch()} />}
      {(movements.data?.content.length ?? 0) === 0 && !movements.isLoading && (
        <div className="card"><EmptyState title="No movements yet" description="Opening stock, transfers, adjustments and count variances all appear here." /></div>
      )}
      {(movements.data?.content.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Doc</th><th>Type</th><th>Product</th><th>From → To</th><th>Qty</th><th>Posted</th><th></th></tr></thead>
            <tbody>
              {movements.data!.content.map((m) => (
                <tr key={m.id}>
                  <td style={{ fontWeight: 600 }}>
                    {m.movement_no}
                    {m.status === 'REVERSED' && <span style={{ color: 'var(--ink-tertiary)' }}> (reversed)</span>}
                  </td>
                  <td>{m.movement_type}</td>
                  <td>{m.product_name}<br /><span style={{ color: 'var(--ink-secondary)' }}>{m.sku}</span></td>
                  <td>{m.from_location_code ?? '—'} → {m.to_location_code ?? '—'}</td>
                  <td style={{ fontWeight: 600 }}>{m.quantity}</td>
                  <td>{new Date(m.posted_at).toLocaleString()}</td>
                  <td>
                    {hasPermission('INVENTORY_MOVEMENT_REVERSE') && m.status === 'POSTED' && (
                      <button className="linklike" onClick={() => setReversing(m)}>reverse</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {(movements.data?.totalElements ?? 0) > size && (
        <div style={{ marginTop: 10 }}>
          <button onClick={() => setPage((p) => Math.max(0, p - 1))} disabled={page === 0} className="btn btn-secondary">← Prev</button>
          <span style={{ margin: '0 10px', color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>Page {page + 1}</span>
          <button onClick={() => setPage((p) => p + 1)} className="btn btn-secondary">Next →</button>
        </div>
      )}

      <Drawer open={drawer} onClose={() => setDrawer(false)} title="Transfer stock between locations">
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="Warehouse">
            <Select value={warehouseId} onChange={(e) => { setWarehouseId(e.target.value); setFromId(''); setToId(''); }} aria-label="Warehouse">
              <option value="">Select…</option>
              {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code}</option>)}
            </Select>
          </Field>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <Field label="From shelf">
              <Select value={fromId} onChange={(e) => setFromId(e.target.value)} aria-label="From" disabled={!warehouseId}>
                <option value="">Select…</option>
                {shelves.map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}
              </Select>
            </Field>
            <Field label="To shelf">
              <Select value={toId} onChange={(e) => setToId(e.target.value)} aria-label="To" disabled={!warehouseId}>
                <option value="">Select…</option>
                {shelves.filter((l) => l.id !== fromId).map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}
              </Select>
            </Field>
          </div>
          <Field label="Variant SKU"><Input value={sku} onChange={(e) => setSku(e.target.value)} aria-label="Variant SKU" /></Field>
          {matched && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>{matched.product_name} · {matched.sku} · available at {matched.location_code}: <strong>{matched.available_qty}</strong></div>}
          <Field label="Quantity (partial transfers allowed)"><Input type="number" min={1} value={qty} onChange={(e) => setQty(e.target.value)} aria-label="Quantity" /></Field>
          <Field label="Capacity override reason (only when the destination shelf would exceed capacity)">
            <Input value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} aria-label="Capacity override reason" />
          </Field>
          <Button onClick={() => transfer.mutate()} disabled={!warehouseId || !fromId || !toId || !matched || !qty || transfer.isPending}>
            Post transfer
          </Button>
        </div>
      </Drawer>

      <Modal open={!!reversing} onClose={() => setReversing(null)} title={`Reverse ${reversing?.movement_no ?? ''}`}>
        <div style={{ display: 'grid', gap: 10 }}>
          <p style={{ margin: 0, color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>
            A compensating REVERSAL movement is posted; ledger history is never edited.
          </p>
          <Field label="Reason"><Input value={reversalReason} onChange={(e) => setReversalReason(e.target.value)} aria-label="Reversal reason" /></Field>
          <Button onClick={() => reverse.mutate()} disabled={reverse.isPending}>Post reversal</Button>
        </div>
      </Modal>
    </>
  );
}
