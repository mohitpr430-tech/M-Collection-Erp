import { useQuery } from '@tanstack/react-query';
import { PageHeader, TableWrap, Spinner, ErrorState, EmptyState, StatusBadge } from '../../components/ui';
import { inventoryApi } from '../../api/entities';

/**
 * INV-003 Variant Stock Details + INV-004 Stock Ledger (per variant).
 * MOB-002 Mobile Stock Details: the same stacked layout is the mobile face.
 */
export function VariantStockPage({ variantId }: { variantId: string }) {
  const stock = useQuery({ queryKey: ['variant-stock', variantId], queryFn: () => inventoryApi.variantStock(variantId) });
  const ledger = useQuery({
    queryKey: ['variant-ledger', variantId],
    queryFn: () => inventoryApi.ledger({ variantId, size: 20 }),
  });

  if (stock.isLoading) return <Spinner />;
  if (stock.isError) return <ErrorState message={String(stock.error)} onRetry={() => void stock.refetch()} />;
  const s = stock.data;

  return (
    <>
      <PageHeader breadcrumb="Warehouse & Inventory / Variant stock" title="Variant stock" subtitle={`All locations and the immutable movement history for this variant`} />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', flexWrap: 'wrap', gap: 18 }}>
        <Tile label="Available" value={s?.available} strong />
        <Tile label="On hand" value={s?.onHand} />
        <Tile label="Reserved" value={s?.reserved} />
        <Tile label="Damaged" value={s?.damaged} />
        <Tile label="Quarantined" value={s?.quarantined} />
        <Tile label="Blocked" value={s?.blocked} />
      </div>

      <h3 style={{ color: 'var(--navy)' }}>Locations</h3>
      {(s?.locations ?? []).length === 0 ? (
        <div className="card"><EmptyState title="No stock" description="This variant has no stock at any location yet." /></div>
      ) : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Warehouse</th><th>Location</th><th>Status</th><th>Available</th><th>On hand</th><th>Reserved</th></tr></thead>
            <tbody>
              {s!.locations.map((l, i) => (
                <tr key={i}>
                  <td>{l.warehouse_code}</td>
                  <td style={{ fontWeight: 600 }}>{l.location_code}</td>
                  <td><StatusBadge status={l.stock_status} /></td>
                  <td style={{ fontWeight: 600 }}>{l.available_qty}</td>
                  <td>{l.on_hand_qty}</td>
                  <td>{l.reserved_qty}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ color: 'var(--navy)', marginTop: 20 }}>Stock ledger</h3>
      {ledger.isLoading && <Spinner />}
      {(ledger.data?.content.length ?? 0) === 0 ? (
        <div className="card"><EmptyState title="No movements" description="Ledger entries appear when stock is posted for this variant." /></div>
      ) : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>When</th><th>Doc</th><th>Type</th><th>From → To</th><th>Δ Qty</th><th>By</th><th>Reason</th></tr></thead>
            <tbody>
              {ledger.data!.content.map((e) => (
                <tr key={e.id}>
                  <td>{new Date(e.created_at).toLocaleString()}</td>
                  <td>{e.movement_no ?? '—'}</td>
                  <td>{e.movement_type}</td>
                  <td>{e.from_location_code ?? '—'} → {e.to_location_code ?? '—'}</td>
                  <td style={{ color: Number(e.quantity_delta) > 0 ? 'var(--success)' : 'var(--danger)', fontWeight: 600 }}>
                    {Number(e.quantity_delta) > 0 ? `+${e.quantity_delta}` : e.quantity_delta}
                  </td>
                  <td>{e.user_email ?? 'system'}</td>
                  <td>{e.reason ?? ''}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </>
  );
}

function Tile({ label, value, strong }: { label: string; value?: string; strong?: boolean }) {
  return (
    <div>
      <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', textTransform: 'uppercase', letterSpacing: 0.5 }}>{label}</div>
      <div style={{ fontSize: strong ? 22 : 18, fontWeight: 600, color: 'var(--navy)' }}>{value ?? '0'}</div>
    </div>
  );
}
