import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  PageHeader, EmptyState, ErrorState, Spinner, Badge, Button, Field, Input, Select, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { purchaseOrdersApi, grnApi, procurementLookups } from '../../api/procurement';
import { formatInr } from '../../lib/format';

/**
 * GRN-002 create receipt + GRN-003 barcode receiving + GRN-004 quality inspection
 * (also the responsive mobile receiving screen — MOB-001/002/003).
 * Nothing touches inventory until the GRN is posted from its detail page.
 */
export default function GrnCreatePage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [params] = useSearchParams();
  const [poId, setPoId] = useState(params.get('poId') ?? '');
  const [poInput, setPoInput] = useState('');
  const [challan, setChallan] = useState('');
  const [transport, setTransport] = useState('');
  const [notes, setNotes] = useState('');
  const [scanCode, setScanCode] = useState('');
  const [scanned, setScanned] = useState<string | null>(null);
  const [idemKey] = useState(() => crypto.randomUUID());

  // eligible POs for receiving (approved / sent / partially received)
  const pos = useQuery({
    queryKey: ['po-options-receiving'],
    queryFn: async () => {
      const all = await Promise.all(
        ['APPROVED', 'SENT_TO_SUPPLIER', 'PARTIALLY_RECEIVED'].map((s) => purchaseOrdersApi.list({ status: s, size: 50 })));
      return all.flatMap((r) => r.content);
    },
  });

  const scaffold = useQuery({
    queryKey: ['grn-scaffold', poId],
    queryFn: () => grnApi.scaffold(poId),
    enabled: !!poId,
  });

  const locations = useQuery({
    queryKey: ['locations', scaffold.data?.warehouseId],
    queryFn: () => procurementLookups.locations(scaffold.data!.warehouseId),
    enabled: !!scaffold.data,
  });
  const shelves = useMemo(
    () => (locations.data ?? []).filter((l) => ['SHELF', 'BIN'].includes(l.locationType) && l.status === 'ACTIVE'),
    [locations.data]);

  // barcode identify — reuses the Phase 2 lookup; identifies variant → matching scaffold line
  const barcode = useQuery({
    queryKey: ['barcode-lookup', scanCode],
    queryFn: () => procurementLookups.barcodeLookup(scanCode),
    enabled: scanCode.length >= 4,
  });
  const doScan = () => {
    if (!barcode.data) { toast('error', 'Barcode not recognised'); return; }
    const line = scaffold.data?.lines.find((l) => l.variantId === (barcode.data as unknown as { variantId: string }).variantId);
    if (!line) { toast('error', 'This variant has no remaining quantity on the selected PO'); return; }
    setScanned(line.poLineId);
    toast('info', `${line.sku} — ${line.productName} (remaining ${line.remainingQty})`);
  };

  const [qtys, setQtys] = useState<Record<string, { received: string; damaged: string; rejected: string; shelf: string; quarantine: string }>>({});
  const lineState = (poLineId: string) => qtys[poLineId] ?? { received: '', damaged: '0', rejected: '0', shelf: shelves[0]?.id ?? '', quarantine: '' };
  const setLineState = (poLineId: string, patch: Partial<ReturnType<typeof lineState>>) =>
    setQtys((p) => ({ ...p, [poLineId]: { ...lineState(poLineId), ...patch } }));

  const create = useMutation({
    mutationFn: () => grnApi.create({
      poId,
      supplierChallanNo: challan || undefined,
      transportRef: transport || undefined,
      notes: notes || undefined,
      lines: Object.entries(qtys)
        .filter(([, v]) => Number(v.received) > 0)
        .map(([poLineId, v]) => ({
          poLineId,
          variantId: scaffold.data!.lines.find((l) => l.poLineId === poLineId)!.variantId,
          shelfLocationId: v.shelf,
          receivedQty: Number(v.received),
          damagedQty: Number(v.damaged) || 0,
          rejectedQty: Number(v.rejected) || 0,
          quarantineLocationId: Number(v.rejected) > 0 && v.quarantine ? v.quarantine : undefined,
        })),
    }),
    onSuccess: (g) => {
      toast('success', `GRN ${g.grnNumber} created — inspect, then post to move stock`);
      void qc.invalidateQueries({ queryKey: ['grns'] });
      navigate(`/purchase/receiving/${g.id}`);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed to create GRN'),
  });

  if (!hasPermission('GRN_CREATE')) return <ErrorState message="You need GRN_CREATE permission" />;

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/receiving')}>Receiving</button>}
        title="Receive goods"
        subtitle="Step 1 of 3 — create the receipt (no stock effect). Inspect and post from the GRN page."
      />

      <section className="card" style={{ padding: 14, marginBottom: 14 }}>
        <div style={{ display: 'grid', gap: 10, gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))' }}>
          <Field label="Purchase order" required>
            <Select value={poId} onChange={(e) => { setPoId(e.target.value); setQtys({}); setScanned(null); }}>
              <option value="">Select an approved PO…</option>
              {(pos.data ?? []).map((po) => (
                <option key={po.id} value={po.id}>
                  {po.poNumber} · {po.supplierName} · received {po.totalReceivedQty}/{po.totalOrderedQty}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Supplier delivery challan"><Input value={challan} onChange={(e) => setChallan(e.target.value)} /></Field>
          <Field label="Transport reference"><Input value={transport} onChange={(e) => setTransport(e.target.value)} /></Field>
        </div>
        <Field label="Notes"><Input value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
      </section>

      {scaffold.isLoading && <Spinner label="Loading remaining quantities" />}
      {scaffold.isError && <ErrorState message={(scaffold.error as Error).message} onRetry={() => void scaffold.refetch()} />}

      {scaffold.data && (
        <>
          <section className="card" style={{ padding: 14, marginBottom: 14 }}>
            <div style={{ display: 'flex', gap: 10, alignItems: 'flex-end', flexWrap: 'wrap' }}>
              <Field label="Barcode / SKU scan" hint="Scan or type a code, then Identify">
                <Input value={scanCode} onChange={(e) => setScanCode(e.target.value)} placeholder="e.g. scan variant barcode" />
              </Field>
              <Button variant="secondary" small onClick={doScan} disabled={!barcode.data}>Identify</Button>
              {barcode.isFetching && <Spinner label="" />}
              {scanned && <Badge tone="success">identified — highlighted below</Badge>}
            </div>
          </section>

          <div className="card" style={{ padding: 14 }}>
            <div style={{ display: 'grid', gap: 6, fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', marginBottom: 10 }}>
              <span>{scaffold.data.poNumber} · {scaffold.data.supplierName} · warehouse {scaffold.data.warehouseCode} · PO status {scaffold.data.poStatus}</span>
            </div>
            {scaffold.data.lines.map((l) => {
              const st = lineState(l.poLineId);
              const highlighted = scanned === l.poLineId;
              return (
                <div key={l.poLineId} style={{
                  border: highlighted ? '2px solid var(--blue)' : '1px solid var(--border)',
                  borderRadius: 8, padding: 12, marginBottom: 10, background: highlighted ? 'var(--blue-soft)' : undefined,
                }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 6 }}>
                    <div>
                      <b>{l.sku}</b> — {l.productName} {l.sizeValue ? `(${l.sizeValue})` : ''}
                      <span style={{ color: 'var(--ink-muted)' }}> · {l.unit} · {l.origin ?? '—'}</span>
                    </div>
                    <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
                      ordered {l.orderedQty} · received {l.alreadyReceivedQty} · <b style={{ color: 'var(--ink)' }}>remaining {l.remainingQty}</b> · net {formatInr(l.unitPriceNet)}
                    </div>
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 8, marginTop: 8 }}>
                    <Field label="Received qty" required>
                      <Input type="number" min="1" step="1" value={st.received} onChange={(e) => setLineState(l.poLineId, { received: e.target.value })} />
                    </Field>
                    <Field label="Damaged">
                      <Input type="number" min="0" step="1" value={st.damaged} onChange={(e) => setLineState(l.poLineId, { damaged: e.target.value })} />
                    </Field>
                    <Field label="Rejected">
                      <Input type="number" min="0" step="1" value={st.rejected} onChange={(e) => setLineState(l.poLineId, { rejected: e.target.value })} />
                    </Field>
                    <Field label="Shelf" required>
                      <Select value={st.shelf} onChange={(e) => setLineState(l.poLineId, { shelf: e.target.value })}>
                        <option value="">Select shelf…</option>
                        {shelves.map((s) => <option key={s.id} value={s.id}>{s.code}</option>)}
                      </Select>
                    </Field>
                    {Number(st.rejected) > 0 && (
                      <Field label="Quarantine shelf" required>
                        <Select value={st.quarantine} onChange={(e) => setLineState(l.poLineId, { quarantine: e.target.value })}>
                          <option value="">Select…</option>
                          {shelves.map((s) => <option key={s.id} value={s.id}>{s.code}</option>)}
                        </Select>
                      </Field>
                    )}
                  </div>
                </div>
              );
            })}
          </div>

          {scaffold.data.lines.length === 0 && <EmptyState title="Nothing to receive" description="All lines on this order are fully received." />}

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 12 }}>
            <Button variant="secondary" onClick={() => navigate('/purchase/receiving')}>Cancel</Button>
            <Button onClick={() => create.mutate()} disabled={create.isPending || Object.keys(qtys).length === 0}>
              {create.isPending ? 'Creating…' : 'Create GRN (draft)'}
            </Button>
          </div>
          <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', marginTop: 8 }}>
            Draft GRNs do not touch stock. Open the GRN, record the quality inspection and POST — posting moves the stock ledger, updates the weighted-average cost and advances the PO.
          </p>
        </>
      )}
      {idemKey && null}
    </div>
  );
}
