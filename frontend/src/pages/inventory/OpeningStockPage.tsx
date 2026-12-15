import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Drawer, Field, Input, Select, Spinner, ErrorState, EmptyState, toast, TableWrap,
} from '../../components/ui';
import { warehousesApi, openingStockApi, inventoryApi } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * INV-005 Opening Stock Entry · INV-006 Bulk Opening Stock Import (CSV
 * preview → commit; invalid rows never post).
 */
export function OpeningStockPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [drawer, setDrawer] = useState(false);
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [sku, setSku] = useState('');
  const [qty, setQty] = useState('');
  const [referenceNo, setReferenceNo] = useState('');
  const [reason, setReason] = useState('Existing physical inventory at ERP go-live');
  const [csv, setCsv] = useState('');
  const [jobId, setJobId] = useState<string | null>(null);

  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list });
  const locations = useQuery({
    queryKey: ['locations', warehouseId],
    queryFn: () => warehousesApi.locations(warehouseId),
    enabled: !!warehouseId,
  });
  const job = useQuery({
    queryKey: ['os-job', jobId],
    queryFn: () => openingStockApi.job(jobId!),
    enabled: !!jobId,
  });

  const skuLookup = useQuery({
    queryKey: ['inv-sku', sku],
    queryFn: () => inventoryApi.search({ q: sku, size: 1 }),
    enabled: sku.length > 6,
  });
  const matched = (skuLookup.data?.content ?? [])[0];

  const post = useMutation({
    mutationFn: () => openingStockApi.post({
      warehouseId, referenceNo, reason,
      lines: [{ variantId: matched!.variant_id, locationId, quantity: qty }],
    }, crypto.randomUUID()),
    onSuccess: (r) => {
      toast('success', `Opening stock posted (${r.postedLines} line)`);
      setDrawer(false);
      setSku(''); setQty('');
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const preview = useMutation({
    mutationFn: () => openingStockApi.importPreview(csv, 'opening-stock.csv'),
    onSuccess: (r) => { setJobId(r.jobId); toast('success', `Preview: ${r.validRows} valid, ${r.errorRows} errors`); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const commit = useMutation({
    mutationFn: () => openingStockApi.importCommit(jobId!),
    onSuccess: (r) => {
      toast('success', `Committed ${r.committedRows} rows`);
      setCsv(''); setJobId(null);
      void queryClient.invalidateQueries({ queryKey: ['inventory'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (!hasPermission('INVENTORY_OPENING_STOCK')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the opening-stock permission to view this screen.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Opening stock"
        title="Opening Stock"
        subtitle="Record pre-ERP physical inventory as ledger-backed OPENING_STOCK movements — never direct balance edits"
        actions={<Button onClick={() => setDrawer(true)}>+ Manual entry</Button>}
      />

      <div className="card" style={{ padding: 14, marginBottom: 14 }}>
        <h3 style={{ margin: '0 0 8px', color: 'var(--navy)' }}>Bulk CSV import</h3>
        <p style={{ margin: '0 0 10px', color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>
          Columns: warehouse_code, location_code, sku, quantity, stock_status, reference_no —{' '}
          <a href={openingStockApi.templateUrl} download>download template</a>
        </p>
        <textarea
          className="input" rows={4} aria-label="Opening stock CSV"
          placeholder="WH01,R01-S01,MC-SHO-CH-SMB-SMK1-WHITE-UK08,12,SELLABLE,OS-2026-001"
          value={csv} onChange={(e) => setCsv(e.target.value)}
          style={{ width: '100%', maxWidth: 720, fontFamily: 'monospace', fontSize: 13 }}
        />
        <div style={{ marginTop: 10, display: 'flex', gap: 8 }}>
          <Button variant="secondary" onClick={() => preview.mutate()} disabled={!csv || preview.isPending}>Validate & preview</Button>
          {jobId && <Button onClick={() => commit.mutate()} disabled={commit.isPending || (job.data?.validRows ?? 0) === 0}>Commit {job.data?.validRows ?? 0} valid rows</Button>}
        </div>
        {jobId && job.data && (
          <div style={{ marginTop: 10, fontSize: 'var(--text-sm)', color: job.data.errorRows > 0 ? 'var(--warning)' : 'var(--ink-secondary)' }}>
            Job {jobId.slice(0, 8)}… — status {job.data.status}: {job.data.totalRows} rows, {job.data.validRows} valid, {job.data.errorRows} errors
            {job.data.errorSummary && <pre style={{ whiteSpace: 'pre-wrap', fontSize: 12, color: 'var(--danger)' }}>{job.data.errorSummary}</pre>}
          </div>
        )}
      </div>

      <Drawer open={drawer} onClose={() => setDrawer(false)} title="Manual opening stock entry">
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="Warehouse">
            <Select value={warehouseId} onChange={(e) => { setWarehouseId(e.target.value); setLocationId(''); }} aria-label="Warehouse">
              <option value="">Select…</option>
              {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code} — {w.name}</option>)}
            </Select>
          </Field>
          <Field label="Location (shelf)">
            <Select value={locationId} onChange={(e) => setLocationId(e.target.value)} aria-label="Location" disabled={!warehouseId}>
              <option value="">Select…</option>
              {(locations.data ?? []).filter((l) => l.locationType === 'SHELF').map((l) => (
                <option key={l.id} value={l.id}>{l.code} — {l.name}</option>
              ))}
            </Select>
          </Field>
          <Field label="Variant SKU" hint="Type the SKU — the product is resolved live">
            <Input value={sku} onChange={(e) => setSku(e.target.value)} aria-label="Variant SKU" />
          </Field>
          {sku.length > 6 && (
            <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
              {matched ? <>Found: <strong>{matched.product_name}</strong> · {matched.sku} · size {matched.size_value}</> : 'Searching…'}
            </div>
          )}
          <Field label="Quantity (pairs)"><Input type="number" min={1} value={qty} onChange={(e) => setQty(e.target.value)} aria-label="Quantity" /></Field>
          <Field label="Reference number"><Input value={referenceNo} onChange={(e) => setReferenceNo(e.target.value)} aria-label="Reference number" /></Field>
          <Field label="Reason (required)"><Input value={reason} onChange={(e) => setReason(e.target.value)} aria-label="Reason" /></Field>
          <Button onClick={() => post.mutate()} disabled={!warehouseId || !locationId || !matched || !qty || post.isPending}>
            Post opening stock
          </Button>
        </div>
      </Drawer>
    </>
  );
}

/** Compact summary strip reused by the dashboard (INV-001 data source). */
export function InventorySummaryTiles() {
  const summary = useQuery({ queryKey: ['inv-summary'], queryFn: inventoryApi.summary });
  if (summary.isLoading) return <Spinner />;
  if (summary.isError) return <ErrorState message={String(summary.error)} />;
  const s = summary.data!;
  const tiles: [string, string | number][] = [
    ['Available', s.available], ['On hand', s.sellableOnHand], ['Reserved', s.reserved],
    ['Damaged', s.damaged], ['Quarantined', s.quarantined],
    ['Active reservations', s.activeReservations], ['Movements today', s.movementsToday],
  ];
  return (
    <div className="card" style={{ padding: 14, display: 'flex', flexWrap: 'wrap', gap: 22 }}>
      {tiles.map(([label, v]) => (
        <div key={label}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', textTransform: 'uppercase', letterSpacing: 0.5 }}>{label}</div>
          <div style={{ fontSize: 20, fontWeight: 600, color: 'var(--navy)' }}>{String(v)}</div>
        </div>
      ))}
    </div>
  );
}
