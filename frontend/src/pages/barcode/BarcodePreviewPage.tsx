import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Modal, Field, Input, Select, Spinner, ErrorState, EmptyState, TableWrap, toast,
} from '../../components/ui';
import { authedImageUrl } from '../../api/client';
import { inventoryApi, barcodeExtApi, type BarcodeView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/**
 * BAR-001 Barcode Label Preview · BAR-002 QR Label Preview · BAR-007 History.
 * Images load through the authenticated client (bearer) as object URLs.
 */
export function BarcodePreviewPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const [sku, setSku] = useState('');
  const [symbology, setSymbology] = useState('QR');
  const [variantId, setVariantId] = useState<string | null>(null);
  const [previewing, setPreviewing] = useState<BarcodeView | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [history, setHistory] = useState<BarcodeView[] | null>(null);

  const search = useQuery({
    queryKey: ['inv-sku', sku],
    queryFn: () => inventoryApi.search({ q: sku, size: 1 }),
    enabled: sku.length > 6,
  });
  const matched = (search.data?.content ?? [])[0];

  const generate = useMutation({
    mutationFn: () =>
      import('../../api/client').then((c) =>
        c.post<BarcodeView>(`/variants/${variantId}/generate-barcode?symbology=${symbology}`)),
    onSuccess: (bc) => {
      toast('success', bc.symbology === 'QR'
        ? 'QR generated with a fresh revocable lookup token'
        : 'Code 128 barcode generated');
      setPreviewing(bc);
      void queryClient.invalidateQueries({ queryKey: ['barcode-history', variantId] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  useEffect(() => {
    if (!previewing) { setPreviewUrl(null); return; }
    let url: string | null = null;
    authedImageUrl(`/barcode/${previewing.id}/image.png`).then((u) => { url = u; setPreviewUrl(u); });
    return () => { if (url) URL.revokeObjectURL(url); };
  }, [previewing]);

  const openHistory = async () => {
    const list = await import('../../api/client').then((c) => c.get<BarcodeView[]>(`/variants/${variantId}/barcode`));
    setHistory(list);
  };

  if (!hasPermission('BARCODE_VIEW')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the barcode permission to view this screen.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Barcode / Labels"
        title="Barcode & QR Labels"
        subtitle="Code 128 labels + QR codes with HTTPS lookup URLs — scanning works after stock moves"
      />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'grid', gap: 10, maxWidth: 560 }}>
        <Field label="Variant SKU" hint="Search the SKU you want to label">
          <Input value={sku} onChange={(e) => { setSku(e.target.value); setVariantId(null); }} aria-label="Variant SKU" />
        </Field>
        {sku.length > 6 && (
          matched ? (
            <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
              {matched.product_name} · {matched.sku} · {matched.size_value}
              <Button small style={{ marginLeft: 10 }} onClick={() => setVariantId(matched.variant_id)}>select</Button>
            </div>
          ) : 'Searching…'
        )}
        {variantId && (
          <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
            <div style={{ width: 160 }}>
              <Field label="Symbology">
                <Select value={symbology} onChange={(e) => setSymbology(e.target.value)} aria-label="Symbology">
                  <option value="QR">QR (Google Lens URL)</option>
                  <option value="CODE128">Code 128</option>
                </Select>
              </Field>
            </div>
            <Button onClick={() => generate.mutate()} disabled={generate.isPending}>Generate / regenerate</Button>
            <Button variant="secondary" onClick={() => void openHistory()}>History</Button>
          </div>
        )}
      </div>

      {previewing && (
        <div className="card" style={{ padding: 16, maxWidth: 460 }}>
          {previewUrl ? (
            <img src={previewUrl} alt={`${previewing.symbology} label`} style={{ width: '100%', background: '#fff', border: '1px solid var(--border)', borderRadius: 8 }} />
          ) : <Spinner />}
          <p style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', marginBottom: 0 }}>
            {previewing.symbology} · {previewing.code}
            {previewing.lookupUrl && <> · lookup <code>{previewing.lookupUrl.slice(0, 34)}…</code></>}
          </p>
          {previewing.lookupUrl && (
            <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-tertiary)' }}>
              Print at ≥ 2×2 cm for reliable Google Lens scanning. The token is revocable — regenerating invalidates old labels' QR.
            </p>
          )}
        </div>
      )}

      <Modal open={!!history} onClose={() => setHistory(null)} title="Barcode history" width={560}>
        {(history ?? []).length === 0 ? (
          <EmptyState title="No barcodes" description="Generate one above." />
        ) : (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Symbology</th><th>Code</th><th>Primary</th><th>Status</th><th>Generated</th><th>Retired</th></tr></thead>
              <tbody>
                {history!.map((b) => (
                  <tr key={b.id}>
                    <td>{b.symbology}</td>
                    <td>{b.code}</td>
                    <td>{b.primary ? 'yes' : ''}</td>
                    <td>{b.active ? 'active' : 'retired'}</td>
                    <td>{new Date(b.generatedAt).toLocaleString()}</td>
                    <td>{b.retiredAt ? new Date(b.retiredAt).toLocaleString() : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        )}
      </Modal>
    </>
  );
}
