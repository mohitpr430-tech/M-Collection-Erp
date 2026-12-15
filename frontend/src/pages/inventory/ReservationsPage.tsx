import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast, TableWrap,
} from '../../components/ui';
import { warehousesApi, inventoryApi, reservationsApi } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-014 Stock Reservation Overview (+ MOB-003 Mobile Location Lookup via
 * the variant search). Reservations reduce availability, never on-hand.
 */
export function ReservationsPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [drawer, setDrawer] = useState(false);
  const [warehouseId, setWarehouseId] = useState('');
  const [sku, setSku] = useState('');
  const [qty, setQty] = useState('');
  const [source, setSource] = useState('MANUAL');
  const [reference, setReference] = useState('');

  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list });
  const list = useQuery({ queryKey: ['reservations'], queryFn: () => reservationsApi.list() });
  const skuLookup = useQuery({
    queryKey: ['inv-sku', sku],
    queryFn: () => inventoryApi.search({ q: sku, size: 1 }),
    enabled: sku.length > 6,
  });
  const matched = (skuLookup.data?.content ?? [])[0];

  const reserve = useMutation({
    mutationFn: () => reservationsApi.reserve({
      variantId: matched!.variant_id, warehouseId, quantity: qty, source,
      referenceOrderId: reference || undefined,
    }),
    onSuccess: () => {
      toast('success', 'Stock reserved (availability reduced, on-hand untouched)');
      setDrawer(false); setSku(''); setQty(''); setReference('');
      void queryClient.invalidateQueries({ queryKey: ['reservations'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const release = useMutation({
    mutationFn: (id: string) => reservationsApi.release(id, 'Manual release'),
    onSuccess: () => {
      toast('success', 'Reservation released');
      void queryClient.invalidateQueries({ queryKey: ['reservations'] });
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (!hasPermission('INVENTORY_RESERVATION_MANAGE')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the reservation permission to view this screen.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Reservations"
        title="Stock Reservations"
        subtitle="Foundation for future sales channels — idempotent per order reference, expiring"
        actions={<Button onClick={() => setDrawer(true)}>+ Reserve stock</Button>}
      />
      {list.isLoading && <Spinner />}
      {list.isError && <ErrorState message={String(list.error)} />}
      {(list.data?.content ?? []).length === 0 && !list.isLoading && (
        <div className="card"><EmptyState title="No reservations" description="Reservations appear here once POS/wholesale/website integrations (later phases) or manual holds use them." /></div>
      )}
      {(list.data?.content ?? []).length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Variant</th><th>Qty</th><th>Source</th><th>Reference</th><th>Status</th><th>Expires</th><th></th></tr></thead>
            <tbody>
              {list.data!.content.map((r) => (
                <tr key={r.id}>
                  <td>{r.variantId.slice(0, 8)}…</td>
                  <td style={{ fontWeight: 600 }}>{r.quantity}</td>
                  <td>{r.source}</td>
                  <td>{r.referenceOrderId || '—'}</td>
                  <td><StatusBadge status={r.status} /></td>
                  <td>{r.expiresAt ? new Date(r.expiresAt).toLocaleDateString() : '—'}</td>
                  <td>
                    {r.status === 'ACTIVE' && (
                      <button className="linklike" onClick={() => release.mutate(r.id)}>release</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <Drawer open={drawer} onClose={() => setDrawer(false)} title="Reserve stock">
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="Warehouse">
            <Select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} aria-label="Warehouse">
              <option value="">Select…</option>
              {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code}</option>)}
            </Select>
          </Field>
          <Field label="Variant SKU"><Input value={sku} onChange={(e) => setSku(e.target.value)} aria-label="Variant SKU" /></Field>
          {matched && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>{matched.product_name} · {matched.sku} · available <strong>{matched.available_qty}</strong></div>}
          <Field label="Quantity"><Input type="number" min={1} value={qty} onChange={(e) => setQty(e.target.value)} aria-label="Quantity" /></Field>
          <Field label="Source">
            <Select value={source} onChange={(e) => setSource(e.target.value)} aria-label="Source">
              {['MANUAL', 'POS', 'WHOLESALE', 'WEBSITE'].map((s) => <option key={s} value={s}>{s}</option>)}
            </Select>
          </Field>
          <Field label="Reference order ID (makes the reserve idempotent)"><Input value={reference} onChange={(e) => setReference(e.target.value)} aria-label="Reference order" /></Field>
          <Button onClick={() => reserve.mutate()} disabled={!warehouseId || !matched || !qty || reserve.isPending}>Reserve</Button>
        </div>
      </Drawer>
    </>
  );
}
