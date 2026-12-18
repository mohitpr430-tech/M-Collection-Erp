import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState,
  StatusBadge, Pagination, Modal, toast,
} from '../../components/ui';
import { warehousesApi, type WarehouseView, type LocationView, type CapacityView } from '../../api/entities';
import { gelaxApi } from '../../api/gelax';
import { ProductThumbnail } from '../../components/ui/ProductThumbnail';
import { shelfState as shelfStateOf, capacityPercent } from '../../lib/stock';
import { useAuth } from '../../auth/AuthContext';

/**
 * WARE-001 Warehouse Overview · WARE-002 Details · WARE-003 Rack Management
 * WARE-004 Rack Detail (default shelf positions, configurable count)
 * WARE-005 Shelf Management · WARE-006 Shelf Capacity Configuration
 * WARE-007 Location-wise Stock · WARE-008 Location Stock Details
 */
const act: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--primary-blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', padding: 0 };

type ShelfState = 'AVAILABLE' | 'PARTIAL' | 'FULL' | 'BLOCKED' | 'MAINTENANCE';

function shelfState(l: LocationView, cap?: CapacityView): ShelfState {
  return shelfStateOf(l.status,
    Number(cap?.occupiedUnits ?? 0),
    cap?.capacityQty != null ? Number(cap.capacityQty) : null);
}

const shelfColor: Record<ShelfState, string> = {
  AVAILABLE: 'var(--success)', PARTIAL: 'var(--warning)', FULL: 'var(--danger)',
  BLOCKED: 'var(--ink-tertiary)', MAINTENANCE: 'var(--ink-tertiary)',
};

export function WarehousePage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [selected, setSelected] = useState<WarehouseView | null>(null);
  const [rackCode, setRackCode] = useState('');
  const [shelfCount, setShelfCount] = useState(4);
  const [shelfCapacity, setShelfCapacity] = useState('24');
  const [shelfDrawer, setShelfDrawer] = useState<LocationView | null>(null);
  const [shelfCap, setShelfCap] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [locationStock, setLocationStock] = useState<LocationView | null>(null);
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState({ code: '', name: '', city: '', state: '' });

  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list });
  const warehouse = selected ?? warehouses.data?.[0] ?? null;

  const locations = useQuery({
    queryKey: ['locations', warehouse?.id],
    queryFn: () => warehousesApi.locations(warehouse!.id),
    enabled: !!warehouse,
  });

  const racksOverview = useQuery({
    queryKey: ['warehouse-racks-overview', warehouse?.id],
    queryFn: () => gelaxApi.warehouseRacksOverview(warehouse!.id),
    enabled: !!warehouse,
  });
  const [expandedRackId, setExpandedRackId] = useState<string | null>(null);
  const [rackFilter, setRackFilter] = useState('');
  const [transferItem, setTransferItem] = useState<any | null>(null);
  const [transferToLocId, setTransferToLocId] = useState('');
  const [transferQty, setTransferQty] = useState('1');
  const [transferReason, setTransferReason] = useState('');

  const doTransfer = useMutation({
    mutationFn: () => gelaxApi.transferRackStock({
      warehouseId: warehouse!.id,
      fromLocationId: transferItem.fromLocationId,
      toLocationId: transferToLocId,
      variantId: transferItem.variantId,
      quantity: Number(transferQty),
      reason: transferReason || undefined,
    }),
    onSuccess: (res) => {
      toast('success', `Transferred ${res.quantity} pairs (${res.movementNo})`);
      setTransferItem(null);
      setTransferToLocId('');
      setTransferQty('1');
      setTransferReason('');
      void queryClient.invalidateQueries({ queryKey: ['warehouse-racks-overview', warehouse?.id] });
      void queryClient.invalidateQueries({ queryKey: ['locations', warehouse?.id] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Transfer failed'),
  });

  const racks = useMemo(
    () => (locations.data ?? []).filter((l) => l.locationType === 'RACK'),
    [locations.data],
  );
  const shelvesByRack = useMemo(() => {
    const map = new Map<string, LocationView[]>();
    for (const l of locations.data ?? []) {
      if (l.locationType === 'SHELF' && l.parentId) {
        if (!map.has(l.parentId)) map.set(l.parentId, []);
        map.get(l.parentId)!.push(l);
      }
    }
    return map;
  }, [locations.data]);

  const createRack = useMutation({
    mutationFn: () => warehousesApi.createRack({
      warehouseId: warehouse!.id, code: rackCode, shelfCount, defaultShelfCapacity: shelfCapacity || undefined,
    }),
    onSuccess: (r) => {
      toast('success', `Rack ${rackCode.toUpperCase()} created with ${r.length} shelves`);
      setRackCode('');
      void queryClient.invalidateQueries({ queryKey: ['locations', warehouse?.id] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const saveShelf = useMutation({
    mutationFn: () => warehousesApi.updateShelf(shelfDrawer!.id, {
      capacityQty: shelfCap || undefined,
      overrideReason: overrideReason || undefined,
    }, shelfDrawer!.version),
    onSuccess: () => {
      toast('success', 'Shelf capacity updated');
      setShelfDrawer(null);
      setOverrideReason('');
      void queryClient.invalidateQueries({ queryKey: ['locations', warehouse?.id] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const createWarehouse = useMutation({
    mutationFn: () => warehousesApi.create(form),
    onSuccess: (w) => {
      toast('success', `Warehouse ${w.code} created`);
      setCreating(false);
      setSelected(w);
      void queryClient.invalidateQueries({ queryKey: ['warehouses'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (warehouses.isLoading) return <Spinner />;
  if (warehouses.isError) return <ErrorState message={String(warehouses.error)} onRetry={() => void warehouses.refetch()} />;

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Warehouse"
        title="Warehouse Management"
        subtitle="Racks, shelves and storage locations — capacity in pair-equivalents"
        actions={hasPermission('WAREHOUSE_CREATE') && <Button onClick={() => setCreating(true)}>+ Add warehouse</Button>}
      />

      {!warehouse ? (
        <div className="card"><EmptyState title="No warehouses" description="Create your first warehouse (WH01 is seeded automatically on a fresh install)." /></div>
      ) : (
        <>
          <div className="card" style={{ padding: 14, marginBottom: 14 }}>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, alignItems: 'baseline' }}>
              <h2 style={{ margin: 0, color: 'var(--navy)' }}>{warehouse.code} — {warehouse.name}</h2>
              <StatusBadge status={warehouse.status} />
              {warehouses.data && warehouses.data.length > 1 && (
                <Select aria-label="Switch warehouse" value={warehouse.id} onChange={(e) => setSelected(warehouses.data!.find((w) => w.id === e.target.value) ?? null)}>
                  {warehouses.data.map((w) => <option key={w.id} value={w.id}>{w.code} — {w.name}</option>)}
                </Select>
              )}
              <span style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>
                {warehouse.city ?? ''}{warehouse.state ? `, ${warehouse.state}` : ''}
              </span>
            </div>
          </div>

          {hasPermission('LOCATION_CREATE') && (
            <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', flexWrap: 'wrap', gap: 8, alignItems: 'flex-end' }}>
              <div style={{ minWidth: 140 }}>
                <Field label="Rack code"><Input value={rackCode} onChange={(e) => setRackCode(e.target.value)} placeholder="R02" aria-label="Rack code" /></Field>
              </div>
              <div style={{ width: 90 }}>
                <Field label="Shelves"><Input type="number" min={1} max={50} value={shelfCount} onChange={(e) => setShelfCount(Number(e.target.value))} aria-label="Shelf count" /></Field>
              </div>
              <div style={{ width: 110 }}>
                <Field label="Capacity/shelf"><Input type="number" min={1} value={shelfCapacity} onChange={(e) => setShelfCapacity(e.target.value)} aria-label="Default shelf capacity" /></Field>
              </div>
              <Button onClick={() => rackCode && createRack.mutate()} disabled={!rackCode || createRack.isPending}>+ Create rack</Button>
              <span style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
                Shelf count is configurable per rack (default 4). Capacity is pair-equivalents.
              </span>
            </div>
          )}

          {locations.isLoading && <Spinner />}
          {racks.length === 0 && !locations.isLoading && (
            <div className="card"><EmptyState title="No racks yet" description="Create rack R01 with its default shelf positions to start storing stock." /></div>
          )}

          {(racksOverview.data?.racks ?? []).length > 0 && (
            <div className="card" style={{ marginBottom: 14, overflowX: 'auto' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10, marginBottom: 12 }}>
                <div>
                  <h3 style={{ margin: 0, color: 'var(--navy)' }}>Real-Time Rack &amp; Shelf Inventory</h3>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                    Racks: {(racksOverview.data?.racks ?? []).length} · Occupied: {(racksOverview.data?.racks ?? []).filter((r: any) => r.status === 'Occupied').length} · Empty: {(racksOverview.data?.racks ?? []).filter((r: any) => r.status !== 'Occupied').length} · Total Pairs: {(racksOverview.data?.racks ?? []).reduce((a: number, r: any) => a + Number(r.totalPairs ?? 0), 0)}
                  </div>
                </div>
                <Input
                  placeholder="Filter by product, code, size, origin..."
                  value={rackFilter}
                  onChange={(e) => setRackFilter(e.target.value)}
                  style={{ width: 250 }}
                />
              </div>
              <table className="table">
                <thead>
                  <tr>
                    <th>Rack</th>
                    <th style={{ textAlign: 'right' }}>Total Pairs</th>
                    <th style={{ textAlign: 'right' }}>Product Models</th>
                    <th style={{ textAlign: 'right' }}>Occupied Shelves</th>
                    <th>Status</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {(racksOverview.data?.racks ?? []).map((r: any) => {
                    const q = rackFilter.trim().toLowerCase();
                    const filteredShelves = (r.shelves ?? []).map((s: any) => ({
                      ...s,
                      items: !q ? (s.items ?? []) : (s.items ?? []).filter((it: any) =>
                        String(it.productCode || '').toLowerCase().includes(q)
                        || String(it.productName || '').toLowerCase().includes(q)
                        || String(it.sizeValue || '').toLowerCase().includes(q)
                        || String(it.origin || '').toLowerCase().includes(q)
                      ),
                    }));
                    const isExpanded = expandedRackId === r.rackId || (Boolean(q) && filteredShelves.some((s: any) => s.items.length > 0));
                    return (
                    <>
                      <tr key={r.rackId}>
                        <td style={{ fontWeight: 600 }}>{r.rackCode} {r.rackName ? `— ${r.rackName}` : ''}</td>
                        <td style={{ textAlign: 'right', fontWeight: 700 }}>{r.totalPairs}</td>
                        <td style={{ textAlign: 'right' }}>{r.productModels}</td>
                        <td style={{ textAlign: 'right' }}>{r.occupiedShelves} / {r.totalShelves}</td>
                        <td><StatusBadge status={r.status} /></td>
                        <td style={{ textAlign: 'right' }}>
                          <button type="button" style={act} onClick={() => setExpandedRackId(expandedRackId === r.rackId ? null : r.rackId)}>
                            {isExpanded ? 'Hide shelves' : 'View shelves'}
                          </button>
                        </td>
                      </tr>
                      {isExpanded && (
                        <tr key={`${r.rackId}-shelves`}>
                          <td colSpan={6} style={{ background: '#F8F9F6', padding: 12 }}>
                            <div style={{ display: 'grid', gap: 8 }}>
                              {filteredShelves.map((s: any) => (
                                <div key={s.locationId} style={{ background: '#fff', border: '1px solid var(--border)', borderRadius: 10, padding: 10 }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 600, marginBottom: 6 }}>
                                    <span>Shelf {s.shelfCode} {s.shelfName ? `(${s.shelfName})` : ''}</span>
                                    <span>{s.totalPairs} pairs</span>
                                  </div>
                                  {(s.items ?? []).length === 0 ? (
                                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Empty shelf</div>
                                  ) : (
                                    <div style={{ display: 'grid', gap: 6 }}>
                                      {s.items.map((it: any, idx: number) => (
                                        <div key={idx} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, background: '#F5F6F3', padding: '6px 10px', borderRadius: 8, border: '1px solid var(--border)', flexWrap: 'wrap' }}>
                                          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                                            <ProductThumbnail mainImageId={it.mainImageId} alt={it.productName} size={32} />
                                            <div style={{ fontSize: 12.5 }}>
                                              <strong>{it.productName}</strong> ({it.productCode}) · {it.origin} · Size <strong>{it.sizeValue}</strong> ({it.packaging === 'WITHOUT_BOX' ? 'No Box' : 'Box'}): <strong>{it.qty} pairs</strong>
                                            </div>
                                          </div>
                                          {hasPermission('INVENTORY_MOVEMENT_CREATE') && it.variantId && (
                                            <Button
                                              type="button"
                                              small
                                              variant="secondary"
                                              onClick={() => {
                                                setTransferItem({ ...it, fromLocationId: s.locationId, fromShelfCode: s.shelfCode });
                                                setTransferQty('1');
                                                setTransferToLocId('');
                                              }}
                                            >
                                              Transfer Stock
                                            </Button>
                                          )}
                                        </div>
                                      ))}
                                    </div>
                                  )}
                                </div>
                              ))}
                            </div>
                          </td>
                        </tr>
                      )}
                    </>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}

          {transferItem && (
            <Modal open={!!transferItem} title="Transfer Stock Between Racks / Shelves" onClose={() => setTransferItem(null)} width={480}>
              <div style={{ display: 'grid', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: 10, background: '#F5F6F3', borderRadius: 10 }}>
                  <ProductThumbnail mainImageId={transferItem.mainImageId} alt={transferItem.productName} size={42} />
                  <div style={{ fontSize: 13 }}>
                    <div style={{ fontWeight: 700 }}>{transferItem.productName} ({transferItem.productCode})</div>
                    <div style={{ color: 'var(--ink-secondary)' }}>
                      {transferItem.origin} · Size {transferItem.sizeValue} · {transferItem.packaging === 'WITHOUT_BOX' ? 'Without Box' : 'With Box'}
                    </div>
                    <div style={{ color: 'var(--ink-muted)' }}>From: <strong>{transferItem.fromShelfCode}</strong> · Available: <strong>{transferItem.qty} pairs</strong></div>
                  </div>
                </div>
                <Field label="Destination Rack / Shelf" required>
                  <Select value={transferToLocId} onChange={(e) => setTransferToLocId(e.target.value)}>
                    <option value="">— Select destination shelf —</option>
                    {(locations.data ?? [])
                      .filter((l) => (l.locationType === 'SHELF' || l.locationType === 'BIN') && l.id !== transferItem.fromLocationId)
                      .map((l) => (
                        <option key={l.id} value={l.id}>{l.code} — {l.name}</option>
                      ))}
                  </Select>
                </Field>
                <Field label="Transfer Quantity (Pairs)" required>
                  <Input type="number" min="1" max={Number(transferItem.qty)} value={transferQty} onChange={(e) => setTransferQty(e.target.value)} />
                </Field>
                <Field label="Transfer Reason">
                  <Input value={transferReason} onChange={(e) => setTransferReason(e.target.value)} placeholder="Rack reorganization" />
                </Field>
                <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 6 }}>
                  <Button type="button" variant="secondary" onClick={() => setTransferItem(null)}>Cancel</Button>
                  <Button
                    type="button"
                    disabled={!transferToLocId || Number(transferQty) <= 0 || Number(transferQty) > Number(transferItem.qty) || doTransfer.isPending}
                    onClick={() => doTransfer.mutate()}
                  >
                    {doTransfer.isPending ? 'Transferring…' : 'Confirm Transfer'}
                  </Button>
                </div>
              </div>
            </Modal>
          )}

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))', gap: 14 }}>
            {racks.map((rack) => (
              <div key={rack.id} className="card" style={{ padding: 14 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: 10 }}>
                  <h3 style={{ margin: 0, color: 'var(--navy)' }}>{rack.code}</h3>
                  <StatusBadge status={rack.status} />
                </div>
                <RackVisual rack={rack} shelves={shelvesByRack.get(rack.id) ?? []} onOpen={setLocationStock} onConfigure={setShelfDrawer} canConfigure={hasPermission('LOCATION_EDIT')} />
              </div>
            ))}
          </div>
        </>
      )}

      {/* WARE-006 shelf capacity drawer */}
      <Drawer open={!!shelfDrawer} onClose={() => { setShelfDrawer(null); setOverrideReason(''); }} title={`Shelf capacity — ${shelfDrawer?.code ?? ''}`}>
        {shelfDrawer && (
          <div style={{ display: 'grid', gap: 12 }}>
            <CapacityBlock locationId={shelfDrawer.id} />
            <Field label="Capacity (pair-equivalents)">
              <Input value={shelfCap} onChange={(e) => setShelfCap(e.target.value)} placeholder={shelfDrawer.capacityQty ?? '24'} aria-label="Shelf capacity" />
            </Field>
            <Field label="Override reason (only needed when reducing below current occupancy)">
              <Input value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} aria-label="Capacity override reason" />
            </Field>
            <Button onClick={() => saveShelf.mutate()} disabled={saveShelf.isPending}>Save capacity</Button>
            <p style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', margin: 0 }}>
              Boxed pairs consume more space than unboxed pairs — configure per-packaging consumption in location capacity rules.
              Overrides are audit-logged.
            </p>
          </div>
        )}
      </Drawer>

      {/* WARE-007/008 location stock drawer */}
      <LocationStockDrawer location={locationStock} onClose={() => setLocationStock(null)} />

      <Modal open={creating} onClose={() => setCreating(false)} title="Add warehouse">
        <div style={{ display: 'grid', gap: 10 }}>
          <Field label="Code"><Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} aria-label="Warehouse code" /></Field>
          <Field label="Name"><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} aria-label="Warehouse name" /></Field>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <Field label="City"><Input value={form.city} onChange={(e) => setForm({ ...form, city: e.target.value })} aria-label="City" /></Field>
            <Field label="State"><Input value={form.state} onChange={(e) => setForm({ ...form, state: e.target.value })} aria-label="State" /></Field>
          </div>
          <Button onClick={() => createWarehouse.mutate()} disabled={!form.code || !form.name || createWarehouse.isPending}>Create warehouse</Button>
        </div>
      </Modal>
    </>
  );
}

function RackVisual({ rack, shelves, onOpen, onConfigure, canConfigure }: {
  rack: LocationView; shelves: LocationView[];
  onOpen: (l: LocationView) => void; onConfigure: (l: LocationView) => void; canConfigure: boolean;
}) {
  return (
    <div style={{ display: 'grid', gap: 8 }}>
      {shelves.map((s) => (
        <ShelfRow key={s.id} shelf={s} onOpen={onOpen} onConfigure={onConfigure} canConfigure={canConfigure} />
      ))}
      {shelves.length === 0 && <span style={{ color: 'var(--ink-tertiary)', fontSize: 'var(--text-sm)' }}>No shelves</span>}
    </div>
  );
}

function ShelfRow({ shelf, onOpen, onConfigure, canConfigure }: {
  shelf: LocationView; onOpen: (l: LocationView) => void; onConfigure: (l: LocationView) => void; canConfigure: boolean;
}) {
  const cap = useQuery({ queryKey: ['capacity', shelf.id], queryFn: () => warehousesApi.capacity(shelf.id) });
  const state = shelfState(shelf, cap.data);
  const occupied = Number(cap.data?.occupiedUnits ?? 0);
  const capacity = Number(cap.data?.capacityQty ?? 0);
  const pct = capacityPercent(occupied, capacity);
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
      <span style={{ width: 8, height: 8, borderRadius: 8, background: shelfColor[state], flexShrink: 0 }} aria-hidden />
      <button onClick={() => onOpen(shelf)} style={{ ...act, flex: 1, textAlign: 'left' }} title="Open shelf stock">
        {shelf.code}
      </button>
      <div style={{ flex: 2, height: 6, background: 'var(--workspace)', borderRadius: 4, overflow: 'hidden' }} aria-hidden>
        <div style={{ width: `${pct}%`, height: '100%', background: shelfColor[state] }} />
      </div>
      <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', minWidth: 70, textAlign: 'right' }}>
        {occupied}/{capacity || '—'}
      </span>
      {canConfigure && <button onClick={() => onConfigure(shelf)} style={act}>config</button>}
      <StatusBadge status={state} />
    </div>
  );
}

function CapacityBlock({ locationId }: { locationId: string }) {
  const cap = useQuery({ queryKey: ['capacity', locationId], queryFn: () => warehousesApi.capacity(locationId) });
  if (cap.isLoading) return <Spinner />;
  const rules = cap.data?.rules ?? [];
  return (
    <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
      <div>Occupied: <strong>{cap.data?.occupiedUnits ?? '0'}</strong> · Available: <strong>{cap.data?.availableUnits ?? '—'}</strong> {cap.data?.capacityQty ? `of ${cap.data.capacityQty}` : ''}</div>
      {rules.length > 0 && (
        <div style={{ marginTop: 4 }}>
          {rules.map((r) => <span key={r.packaging} style={{ marginRight: 12 }}>{r.packaging}: {r.unitsPerItem} units/pair</span>)}
        </div>
      )}
    </div>
  );
}

function LocationStockDrawer({ location, onClose }: { location: LocationView | null; onClose: () => void }) {
  const stock = useQuery({
    queryKey: ['location-stock', location?.id],
    queryFn: () => warehousesApi.locationStock(location!.id),
    enabled: !!location,
  });
  return (
    <Drawer open={!!location} onClose={onClose} title={`Stock at ${location?.code ?? ''}`}>
      {location && (
        stock.isLoading ? <Spinner /> : (
          (stock.data?.content ?? []).length === 0 ? (
            <EmptyState title="Empty shelf" description="No stock is stored at this location yet. Post opening stock or transfer stock here." />
          ) : (
            <TableWrap>
              <table className="erp-table">
                <thead><tr><th>SKU</th><th>Product</th><th>Size</th><th>Available</th><th>On hand</th></tr></thead>
                <tbody>
                  {stock.data!.content.map((r) => (
                    <tr key={String(r.variant_id)}>
                      <td style={{ fontWeight: 600 }}>{String(r.sku)}</td>
                      <td>{String(r.product_name)}</td>
                      <td>{String(r.size_value ?? '—')}</td>
                      <td>{String(r.available_qty)}</td>
                      <td>{String(r.on_hand_qty)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </TableWrap>
          )
        )
      )}
    </Drawer>
  );
}
