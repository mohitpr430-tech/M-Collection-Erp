import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { PageHeader, TableWrap, Spinner, ErrorState, EmptyState, Select, DebouncedInput } from '../../components/ui';
import { inventoryApi, type LedgerRow } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** INV-004 — Stock Ledger (the authoritative immutable movement history). */
export function LedgerPage() {
  const { hasPermission } = useAuth();
  const [movementType, setMovementType] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const size = 25;

  const ledger = useQuery({
    queryKey: ['ledger', movementType, page],
    queryFn: () => inventoryApi.ledger({ movementType, page, size }),
    enabled: hasPermission('INVENTORY_LEDGER_VIEW'),
  });

  if (!hasPermission('INVENTORY_LEDGER_VIEW')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the inventory ledger permission to view this screen.</div>;
  }

  const content = (ledger.data?.content ?? []).filter((r: LedgerRow) =>
    !q || r.sku.toLowerCase().includes(q.toLowerCase()) || (r.movement_no ?? '').toLowerCase().includes(q.toLowerCase()));

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Ledger"
        title="Stock Ledger"
        subtitle="Append-only movement history — corrections are compensating reversals, never edits"
      />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', flexWrap: 'wrap', gap: 8 }}>
        <DebouncedInput placeholder="Filter by SKU or document…" aria-label="Filter ledger" value={q} onChange={setQ} style={{ maxWidth: 260 }} />
        <Select aria-label="Movement type" value={movementType} onChange={(e) => { setMovementType(e.target.value); setPage(0); }}>
          <option value="">All movement types</option>
          {['OPENING_STOCK', 'INTERNAL_TRANSFER', 'STOCK_ADJUSTMENT', 'STOCK_COUNT_VARIANCE', 'DAMAGE', 'QUARANTINE', 'RELEASE_QUARANTINE', 'RETURN_TO_STOCK', 'ISSUE', 'REVERSAL'].map((t) => (
            <option key={t} value={t}>{t}</option>
          ))}
        </Select>
      </div>
      {ledger.isLoading && <Spinner />}
      {ledger.isError && <ErrorState message={String(ledger.error)} onRetry={() => void ledger.refetch()} />}
      {content.length === 0 && !ledger.isLoading && (
        <div className="card"><EmptyState title="No ledger entries" description="Movements appear as soon as stock is posted (opening stock, transfers, adjustments, counts)." /></div>
      )}
      {content.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>When</th><th>Doc</th><th>Product / SKU</th><th>Type</th><th>From → To</th><th>Δ Qty</th><th>By</th></tr></thead>
            <tbody>
              {content.map((e) => (
                <tr key={e.id}>
                  <td>{new Date(e.created_at).toLocaleString()}</td>
                  <td>{e.movement_no ?? '—'}</td>
                  <td>{e.product_name}<br /><span style={{ color: 'var(--ink-secondary)' }}>{e.sku}</span></td>
                  <td>{e.movement_type}</td>
                  <td>{e.from_location_code ?? '—'} → {e.to_location_code ?? '—'}</td>
                  <td style={{ color: Number(e.quantity_delta) > 0 ? 'var(--success)' : 'var(--danger)', fontWeight: 600 }}>
                    {Number(e.quantity_delta) > 0 ? `+${e.quantity_delta}` : e.quantity_delta}
                  </td>
                  <td>{e.user_email ?? 'system'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {(ledger.data?.totalElements ?? 0) > size && (
        <div style={{ marginTop: 10 }}>
          <button onClick={() => setPage((p) => Math.max(0, p - 1))} disabled={page === 0} className="btn btn-secondary">← Prev</button>
          <span style={{ margin: '0 10px', color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>Page {page + 1}</span>
          <button onClick={() => setPage((p) => p + 1)} className="btn btn-secondary">Next →</button>
        </div>
      )}
    </>
  );
}
