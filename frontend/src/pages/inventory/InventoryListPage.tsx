import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Button, Spinner, ErrorState, EmptyState, StatusBadge, DebouncedInput, Select,
} from '../../components/ui';
import { inventoryApi, type InventoryRow } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-002 Inventory Listing (+ MOB-001 mobile inventory search — the same
 * server-filtered table collapses to single-column cards under 640px).
 */
export function InventoryListPage({ onOpenVariant }: { onOpenVariant?: (variantId: string) => void }) {
  const { hasPermission } = useAuth();
  const [q, setQ] = useState('');
  const [stockFilter, setStockFilter] = useState('');
  const [stockStatus, setStockStatus] = useState('');
  const [page, setPage] = useState(0);
  const size = 20;

  const rows = useQuery({
    queryKey: ['inventory', q, stockFilter, stockStatus, page],
    queryFn: () => inventoryApi.search({ q, stockFilter, stockStatus, page, size }),
  });

  const openVariant = (r: InventoryRow) => {
    if (onOpenVariant) onOpenVariant(r.variant_id);
    else window.location.assign(`/inventory/variants/${r.variant_id}`);
  };

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Inventory"
        title="Inventory"
        subtitle="Stock balances by variant and location — availability never includes reserved, damaged or quarantined units"
      />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', flexWrap: 'wrap', gap: 8, alignItems: 'center' }}>
        <DebouncedInput placeholder="Search SKU, product, code, article…" aria-label="Search inventory" value={q} onChange={(v) => { setQ(v); setPage(0); }} style={{ maxWidth: 320 }} />
        <Select aria-label="Stock filter" value={stockFilter} onChange={(e) => { setStockFilter(e.target.value); setPage(0); }}>
          <option value="">All stock</option>
          <option value="IN_STOCK">In stock</option>
          <option value="LOW_STOCK">Low stock</option>
          <option value="OUT_OF_STOCK">Out of stock</option>
          <option value="RESERVED">Reserved</option>
          <option value="DAMAGED">Damaged</option>
          <option value="QUARANTINED">Quarantined</option>
        </Select>
        <Select aria-label="Stock status" value={stockStatus} onChange={(e) => { setStockStatus(e.target.value); setPage(0); }}>
          <option value="">SELLABLE (default)</option>
          <option value="DAMAGED">DAMAGED</option>
          <option value="QUARANTINED">QUARANTINED</option>
          <option value="BLOCKED">BLOCKED</option>
        </Select>
      </div>
      {rows.isLoading && <Spinner />}
      {rows.isError && <ErrorState message={String(rows.error)} onRetry={() => void rows.refetch()} />}
      {!rows.isLoading && (rows.data?.content.length ?? 0) === 0 && (
        <div className="card"><EmptyState
          title="No stock yet"
          description={hasPermission('INVENTORY_OPENING_STOCK')
            ? 'Post opening stock to record the inventory that physically exists today, or transfer stock between shelves.'
            : 'No stock has been posted yet. Inventory rows appear as soon as opening stock or movements are recorded.'}
        /></div>
      )}
      {(rows.data?.content.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead>
              <tr><th>Product</th><th>SKU</th><th>Size</th><th>Location</th><th>Available</th><th>Reserved</th><th>On hand</th><th>Status</th></tr>
            </thead>
            <tbody>
              {rows.data!.content.map((r) => (
                <tr key={r.balance_id} onClick={() => openVariant(r)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{r.product_name}</td>
                  <td>{r.sku}</td>
                  <td>{r.size_value ?? '—'}{r.color_name ? ` · ${r.color_name}` : ''}</td>
                  <td>{r.location_code}</td>
                  <td style={{ fontWeight: 600 }}>{r.available_qty}</td>
                  <td>{r.reserved_qty}</td>
                  <td>{r.on_hand_qty}</td>
                  <td><StatusBadge status={r.stock_status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {(rows.data?.totalElements ?? 0) > size && (
        <div style={{ marginTop: 10 }}>
          <button onClick={() => setPage((p) => Math.max(0, p - 1))} disabled={page === 0} className="btn btn-secondary">← Prev</button>
          <span style={{ margin: '0 10px', color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>
            Page {page + 1} · {rows.data!.totalElements} rows
          </span>
          <button onClick={() => setPage((p) => p + 1)} disabled={(page + 1) * size >= rows.data!.totalElements} className="btn btn-secondary">Next →</button>
        </div>
      )}
    </>
  );
}
