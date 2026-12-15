import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast, TableWrap,
} from '../../components/ui';
import { warehousesApi, countsApi, inventoryApi, type CountView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-011 Physical Stock Count · INV-012 Variance Review.
 * MOB-004 Mobile Stock Count: the entries drawer is large-touch and works on
 * phones. Saving a count NEVER changes inventory — only approved + posted
 * variances post STOCK_COUNT_VARIANCE movements.
 */
export function StockCountPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [drawer, setDrawer] = useState(false);
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [scope, setScope] = useState('LOCATION');
  const [note, setNote] = useState('');
  const [active, setActive] = useState<CountView | null>(null);
  const [countInput, setCountInput] = useState('');

  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list });
  const locations = useQuery({
    queryKey: ['locations', warehouseId],
    queryFn: () => warehousesApi.locations(warehouseId),
    enabled: !!warehouseId,
  });
  const shelves = (locations.data ?? []).filter((l) => l.locationType === 'SHELF');
  const list = useQuery({ queryKey: ['counts'], queryFn: () => countsApi.list() });

  const create = useMutation({
    mutationFn: () => countsApi.create({
      warehouseId, locationId: locationId || undefined, scope, note: note || undefined,
    }),
    onSuccess: (c) => {
      toast('success', `Count ${c.countNo} created (${c.lines.length} lines snapshotted)`);
      setDrawer(false); setNote('');
      setActive(c);
      void queryClient.invalidateQueries({ queryKey: ['counts'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const refresh = useMutation({
    mutationFn: (id: string) => countsApi.get(id),
    onSuccess: (c) => { setActive(c); void queryClient.invalidateQueries({ queryKey: ['counts'] }); },
  });

  const saveEntry = useMutation({
    mutationFn: (args: { variantId: string; locationId: string; countedQty: string }) =>
      countsApi.entry(active!.id, { variantId: args.variantId, locationId: args.locationId, countedQty: args.countedQty }),
    onSuccess: () => {
      toast('success', 'Counted quantity saved');
      setCountInput('');
      void refresh.mutateAsync(active!.id);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const act = useMutation({
    mutationFn: ({ id, action }: { id: string; action: 'submit' | 'approve' | 'post' }) =>
      action === 'submit' ? countsApi.submit(id) : action === 'approve' ? countsApi.approve(id) : countsApi.post(id),
    onSuccess: (_d, v) => {
      toast('success', v.action === 'post' ? 'Variances posted to inventory' : `Count ${v.action}`);
      setActive(null);
      void queryClient.invalidateQueries({ queryKey: ['counts'] });
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (!hasPermission('INVENTORY_VIEW')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the inventory permission to view this screen.</div>;
  }

  const pendingVariances = (active?.lines ?? []).filter((l) => l.varianceQty && Number(l.varianceQty) !== 0).length;

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Stock counts"
        title="Physical Stock Count"
        subtitle="Count a warehouse, zone or shelf; review variances; only approved counts touch inventory"
        actions={hasPermission('INVENTORY_STOCK_COUNT') && <Button onClick={() => setDrawer(true)}>+ New count</Button>}
      />
      {list.isLoading && <Spinner />}
      {list.isError && <ErrorState message={String(list.error)} />}
      {(list.data?.content ?? []).length === 0 && !list.isLoading && (
        <div className="card"><EmptyState title="No counts yet" description="Create a count session — system quantities are snapshotted so variances are computed against go-live values." /></div>
      )}
      {(list.data?.content ?? []).length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Count</th><th>Scope</th><th>Status</th><th>Created</th><th>Actions</th></tr></thead>
            <tbody>
              {list.data!.content.map((c) => (
                <tr key={c.id}>
                  <td style={{ fontWeight: 600 }}>{c.countNo}</td>
                  <td>{c.scope}{c.locationId ? ' (location)' : ''}</td>
                  <td><StatusBadge status={c.status} /></td>
                  <td>{new Date(c.submittedAt ?? '').toLocaleDateString() !== 'Invalid Date' ? new Date(c.submittedAt ?? '').toLocaleDateString() : '—'}</td>
                  <td>
                    <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                      <button className="linklike" onClick={() => { setActive(c); }}>open</button>
                      {c.status === 'IN_PROGRESS' && hasPermission('INVENTORY_STOCK_COUNT') && (
                        <button className="linklike" onClick={() => act.mutate({ id: c.id, action: 'submit' })}>submit</button>
                      )}
                      {c.status === 'SUBMITTED' && hasPermission('INVENTORY_STOCK_COUNT_APPROVE') && (
                        <button className="linklike" onClick={() => act.mutate({ id: c.id, action: 'approve' })}>approve</button>
                      )}
                      {c.status === 'APPROVED' && hasPermission('INVENTORY_STOCK_COUNT_APPROVE') && (
                        <button className="linklike" onClick={() => act.mutate({ id: c.id, action: 'post' })}>post variances</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <Drawer open={drawer} onClose={() => setDrawer(false)} title="New stock count">
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="Warehouse">
            <Select value={warehouseId} onChange={(e) => { setWarehouseId(e.target.value); setLocationId(''); }} aria-label="Warehouse">
              <option value="">Select…</option>
              {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code}</option>)}
            </Select>
          </Field>
          <Field label="Scope">
            <Select value={scope} onChange={(e) => setScope(e.target.value)} aria-label="Scope">
              <option value="FULL">Full warehouse</option>
              <option value="LOCATION">Single shelf</option>
            </Select>
          </Field>
          {scope === 'LOCATION' && (
            <Field label="Shelf">
              <Select value={locationId} onChange={(e) => setLocationId(e.target.value)} aria-label="Shelf">
                <option value="">Select…</option>
                {shelves.map((l) => <option key={l.id} value={l.id}>{l.code}</option>)}
              </Select>
            </Field>
          )}
          <Field label="Note"><Input value={note} onChange={(e) => setNote(e.target.value)} aria-label="Note" /></Field>
          <Button onClick={() => create.mutate()} disabled={!warehouseId || create.isPending}>Create count</Button>
        </div>
      </Drawer>

      <Drawer open={!!active} onClose={() => setActive(null)} title={`Count ${active?.countNo ?? ''} — enter physical quantities`}>
        {active && (
          <>
            <p style={{ marginTop: 0, color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>
              {pendingVariances} line(s) with variance. Status: <StatusBadge status={active.status} />
            </p>
            <div style={{ display: 'grid', gap: 10 }}>
              {active.lines.map((l) => (
                <div key={l.id} style={{ border: '1px solid var(--border, #e2e8f0)', borderRadius: 8, padding: 10 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 'var(--text-sm)' }}>
                    <span>variant {l.variantId.slice(0, 8)}… · system <strong>{l.systemQty}</strong></span>
                    {l.varianceQty != null && (
                      <span style={{ color: Number(l.varianceQty) === 0 ? 'var(--ink-secondary)' : Number(l.varianceQty) > 0 ? 'var(--success)' : 'var(--danger)', fontWeight: 600 }}>
                        variance {Number(l.varianceQty) > 0 ? `+${l.varianceQty}` : l.varianceQty}
                      </span>
                    )}
                  </div>
                  {l.countedQty == null && active.status === 'IN_PROGRESS' && (
                    <div style={{ display: 'flex', gap: 8, marginTop: 8 }}>
                      <Input type="number" min={0} value={countInput} onChange={(e) => setCountInput(e.target.value)} aria-label="Counted quantity" placeholder="Counted" />
                      <Button small onClick={() => saveEntry.mutate({ variantId: l.variantId, locationId: l.locationId, countedQty: countInput })} disabled={!countInput}>
                        Save
                      </Button>
                    </div>
                  )}
                  {l.countedQty != null && <div style={{ marginTop: 6, fontSize: 'var(--text-sm)' }}>Counted: <strong>{l.countedQty}</strong></div>}
                </div>
              ))}
            </div>
          </>
        )}
      </Drawer>
    </>
  );
}
