import { useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Spinner, ErrorState, EmptyState, StatusBadge, Button, Modal, Field, Input, Select, DebouncedInput, toast,
} from '../../components/ui';
import {
  productsApi, variantsApi, barcodeApi, mediaApi, categoriesApi, type VariantView, type MediaView, type BarcodeView,
} from '../../api/entities';
import { gelaxApi } from '../../api/gelax';
import { formatInr } from '../../lib/format';
import { useAuth } from '../../auth/AuthContext';

/** PROD-003 — Product Details (drawer-style page per mockup) + PROD-008/009/010/011/013 surfaces. */
export function ProductDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [tab, setTab] = useState<'variants' | 'media' | 'history'>('variants');
  const [addVariantOpen, setAddVariantOpen] = useState(false);
  const [qrModalOpen, setQrModalOpen] = useState(false);
  const [qrCopies, setQrCopies] = useState(1);
  const [qrInfo, setQrInfo] = useState<{ token: string; productCode: string; productName: string; modelName: string; origin: string; qrPath: string } | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  const product = useQuery({ queryKey: ['product', id], queryFn: () => productsApi.get(id!) });
  const variants = useQuery({ queryKey: ['variants', id], queryFn: () => variantsApi.listByProduct(id!) });
  const media = useQuery({ queryKey: ['media', id], queryFn: () => mediaApi.listForProduct(id!) });
  const history = useQuery({
    queryKey: ['product-history', id],
    queryFn: () => productsApi.history(id!),
    enabled: tab === 'history' && hasPermission('PRODUCT_HISTORY_VIEW'),
  });

  const genSku = useMutation({
    mutationFn: (variantId: string) => variantsApi.generateSku(variantId),
    onSuccess: () => { toast('success', 'SKU generated'); void queryClient.invalidateQueries({ queryKey: ['variants', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'SKU generation failed'),
  });
  const genBarcode = useMutation({
    mutationFn: (variantId: string) => barcodeApi.generate(variantId, 'CODE128'),
    onSuccess: () => { toast('success', 'Barcode generated'); void queryClient.invalidateQueries({ queryKey: ['variants', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Barcode generation failed'),
  });
  const uploadMedia = useMutation({
    mutationFn: (file: File) => mediaApi.upload(id!, file),
    onSuccess: () => { toast('success', 'Image uploaded'); void queryClient.invalidateQueries({ queryKey: ['media', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Upload failed'),
  });
  const setMain = useMutation({
    mutationFn: (mediaId: string) => mediaApi.setMain(id!, mediaId),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['media', id] }),
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const deleteMedia = useMutation({
    mutationFn: (mediaId: string) => mediaApi.remove(id!, mediaId),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['media', id] }),
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (product.isLoading) return <Spinner label="Loading product" />;
  if (product.isError) return <ErrorState message={product.error instanceof Error ? product.error.message : 'Not found'} />;
  const p = product.data!;

  const tabs: { key: typeof tab; label: string }[] = [
    { key: 'variants', label: `Variants (${variants.data?.length ?? 0})` },
    { key: 'media', label: `Images (${media.data?.length ?? 0})` },
    ...(hasPermission('PRODUCT_HISTORY_VIEW') ? [{ key: 'history' as const, label: 'History' }] : []),
  ];

  return (
    <>
      <PageHeader
        breadcrumb={<><Link to="/products">Products</Link> / {p.code}</>}
        title={p.name}
        subtitle={`${p.type} · ${p.category?.name ?? 'no category'} · ${p.brand?.name ?? 'no brand'}${p.articleNo ? ` · Article ${p.articleNo}` : ''}`}
        actions={
          <>
            <StatusBadge status={p.status} />
            <Button
              variant="secondary"
              onClick={async () => {
                try {
                  const info = await gelaxApi.generateProductQr(p.id);
                  setQrInfo(info);
                  setQrModalOpen(true);
                } catch (e) {
                  toast('error', e instanceof Error ? e.message : 'Failed to generate QR');
                }
              }}
            >
              Generate QR / Label
            </Button>
            {hasPermission('PRODUCT_UPDATE') && <Button variant="secondary" onClick={() => navigate(`/products/${p.id}/edit`)}>Edit</Button>}
            {hasPermission('PRODUCT_ARCHIVE') && p.status === 'ACTIVE' && (
              <Button variant="ghost" onClick={async () => {
                try { await productsApi.setStatus(p.id, 'ARCHIVED'); toast('info', 'Product archived'); void queryClient.invalidateQueries({ queryKey: ['product', id] }); }
                catch (e) { toast('error', e instanceof Error ? e.message : 'Failed'); }
              }}>Archive</Button>
            )}
          </>
        }
      />

      <section className="card" style={{ marginBottom: 16 }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: 16 }}>
          {p.attributes.length === 0
            ? <p style={{ color: 'var(--ink-muted)' }}>No dynamic attribute values set.</p>
            : p.attributes.map((a) => (
              <div key={a.attributeCode}>
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', textTransform: 'uppercase' }}>{a.attributeName}</div>
                <div style={{ fontWeight: 600, color: 'var(--ink)' }}>{a.displayValue ?? '—'}</div>
              </div>
            ))}
          <div>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', textTransform: 'uppercase' }}>Origin</div>
            <div style={{ fontWeight: 600 }}>{p.origin ?? '—'}</div>
          </div>
        </div>
        {p.description && <p style={{ marginTop: 14, color: 'var(--ink-secondary)', lineHeight: 1.6 }}>{p.description}</p>}
      </section>

      <div role="tablist" style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--border)', marginBottom: 14 }}>
        {tabs.map((t) => (
          <button key={t.key} role="tab" aria-selected={tab === t.key} onClick={() => setTab(t.key)}
            style={{
              padding: '9px 16px', background: 'none', border: 'none', cursor: 'pointer',
              fontWeight: 600, fontSize: 'var(--text-md)',
              color: tab === t.key ? 'var(--blue)' : 'var(--ink-secondary)',
              borderBottom: tab === t.key ? '2px solid var(--blue)' : '2px solid transparent',
            }}>
            {t.label}
          </button>
        ))}
      </div>

      {tab === 'variants' && (
        <>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
            <p style={{ color: 'var(--ink-muted)', fontSize: 'var(--text-sm)' }}>
              Each variant is an independently sellable identity (own SKU + barcode).
            </p>
            {hasPermission('VARIANT_CREATE') && <Button small onClick={() => setAddVariantOpen(true)}>+ Add variant</Button>}
          </div>
          {variants.isLoading && <Spinner />}
          {variants.data && variants.data.length === 0 && (
            <div className="card"><EmptyState title="No variants yet"
              description="Add size/colour combinations to make this product sellable. A product needs at least one variant with a SKU before activation."
              action={hasPermission('VARIANT_CREATE') ? <Button onClick={() => setAddVariantOpen(true)}>+ Add variant</Button> : undefined} /></div>
          )}
          {variants.data && variants.data.length > 0 && (
            <TableWrap>
              <table className="erp-table">
                <thead>
                  <tr>
                    <th>SKU</th><th>Size</th><th>Colour</th><th>Packaging</th><th className="num">Price</th><th>Barcode</th><th>Status</th><th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {variants.data.map((v: VariantView) => (
                    <tr key={v.id}>
                      <td style={{ fontWeight: 600 }}>{v.sku ?? <span style={{ color: 'var(--ink-muted)' }}>— not generated —</span>}</td>
                      <td>{v.sizeValue ?? '—'}</td>
                      <td>{v.colorName ?? '—'}</td>
                      <td>{v.packaging ?? '—'}</td>
                      <td className="num">{formatInr(v.sellingPrice)}</td>
                      <td style={{ fontSize: 'var(--text-sm)' }}>{v.primaryBarcode ?? '—'}</td>
                      <td><StatusBadge status={v.status} /></td>
                      <td>
                        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                          {!v.sku && hasPermission('SKU_GENERATE') && (
                            <Button small variant="secondary" disabled={genSku.isPending} onClick={() => genSku.mutate(v.id)}>Generate SKU</Button>
                          )}
                          {!v.primaryBarcode && v.sku && hasPermission('BARCODE_GENERATE') && (
                            <Button small variant="secondary" disabled={genBarcode.isPending} onClick={() => genBarcode.mutate(v.id)}>Barcode</Button>
                          )}
                          {v.primaryBarcode && hasPermission('BARCODE_VIEW') && (
                            <BarcodePreviewButton variantId={v.id} />
                          )}
                          {hasPermission('PRICE_UPDATE') && (
                            <PriceButton variant={v} onDone={() => queryClient.invalidateQueries({ queryKey: ['variants', id] })} />
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </TableWrap>
          )}
          {addVariantOpen && (
            <AddVariantModal productId={id!} onClose={() => setAddVariantOpen(false)}
              onCreated={() => { setAddVariantOpen(false); void queryClient.invalidateQueries({ queryKey: ['variants', id] }); }} />
          )}
        </>
      )}

      {tab === 'media' && (
        <>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
            <p style={{ color: 'var(--ink-muted)', fontSize: 'var(--text-sm)' }}>JPEG/PNG/WebP up to 5 MB. First image becomes the main image.</p>
            {hasPermission('MEDIA_UPLOAD') && (
              <>
                <input ref={fileInput} type="file" accept="image/jpeg,image/png,image/webp" hidden
                  onChange={(e) => { const f = e.target.files?.[0]; if (f) uploadMedia.mutate(f); e.target.value = ''; }} />
                <Button small disabled={uploadMedia.isPending} onClick={() => fileInput.current?.click()}>
                  {uploadMedia.isPending ? 'Uploading…' : '+ Upload image'}
                </Button>
              </>
            )}
          </div>
          {media.data && media.data.length === 0 && (
            <div className="card"><EmptyState title="No images yet" description="Upload product photos; mark one as the main image for lists and QR lookup." /></div>
          )}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(160px, 1fr))', gap: 12 }}>
            {media.data?.map((m: MediaView) => (
              <figure key={m.id} className="card" style={{ padding: 10, margin: 0 }}>
                <img src={mediaApi.rawUrl(m.id)} alt={m.fileName} loading="lazy"
                  style={{ width: '100%', height: 120, objectFit: 'cover', borderRadius: 'var(--radius-md)', background: '#F5F6F3' }} />
                <figcaption style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', marginTop: 6, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  {m.main ? '★ main' : `#${m.sortOrder}`}
                  <span>
                    {!m.main && hasPermission('MEDIA_UPLOAD') && <button onClick={() => setMain.mutate(m.id)} style={linkBtn}>set main</button>}
                    {hasPermission('MEDIA_DELETE') && <button onClick={() => deleteMedia.mutate(m.id)} style={{ ...linkBtn, color: 'var(--danger)' }}>delete</button>}
                  </span>
                </figcaption>
              </figure>
            ))}
          </div>
        </>
      )}

      {tab === 'history' && (
        history.data && history.data.length > 0 ? (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>When</th><th>Action</th><th>Actor</th><th>Correlation</th><th>Details</th></tr></thead>
              <tbody>
                {history.data.map((h, i) => (
                  <tr key={i}>
                    <td style={{ whiteSpace: 'nowrap' }}>{new Date(h.occurredAt).toLocaleString('en-IN')}</td>
                    <td style={{ fontWeight: 600 }}>{h.action}</td>
                    <td>{h.actor}</td>
                    <td style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{h.correlationId}</td>
                    <td style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', maxWidth: 380, overflowWrap: 'anywhere' }}>{h.details}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        ) : (
          <div className="card"><EmptyState title="No recorded history yet" description="Changes to this product and its variants appear here once made." /></div>
        )
      )}

      {qrModalOpen && qrInfo && (
        <Modal open={qrModalOpen} title="Master Product QR Label" onClose={() => setQrModalOpen(false)} width={560}>
          <div style={{ display: 'grid', gap: 14 }}>
            <div style={{ display: 'flex', gap: 12, alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap' }}>
              <Field label="Label copies for printing">
                <Input type="number" min={1} max={24} value={qrCopies} onChange={(e) => setQrCopies(Math.max(1, Number(e.target.value || 1)))} style={{ width: 90 }} />
              </Field>
              <div style={{ display: 'flex', gap: 8 }}>
                <a
                  href={`/api/v1/catalog/products/${p.id}/qr-image?baseUrl=${encodeURIComponent(window.location.origin)}`}
                  download={`${qrInfo.productCode}-qr.png`}
                  className="btn btn-secondary"
                  style={{ textDecoration: 'none' }}
                >
                  Download PNG
                </a>
                <Button type="button" onClick={() => window.print()}>Print / Save PDF</Button>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 12 }}>
              {Array.from({ length: qrCopies }).map((_, i) => (
                <div key={i} style={{ border: '1px dashed var(--border-strong)', borderRadius: 12, padding: 12, textAlign: 'center', background: '#fff' }}>
                  <img
                    src={`/api/v1/catalog/products/${p.id}/qr-image?baseUrl=${encodeURIComponent(window.location.origin)}`}
                    alt={`QR ${qrInfo.productCode}`}
                    style={{ width: 140, height: 140, margin: '0 auto' }}
                  />
                  <div style={{ fontWeight: 700, fontSize: 13, marginTop: 6 }}>{qrInfo.productName}</div>
                  <div style={{ fontFamily: 'monospace', fontSize: 12, fontWeight: 600 }}>{qrInfo.productCode}</div>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{qrInfo.origin} · GELAX ERP</div>
                </div>
              ))}
            </div>

            <div style={{ fontSize: 12, color: 'var(--ink-secondary)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
              <span>Public scan URL: <code>{window.location.origin}{qrInfo.qrPath}</code></span>
              <Link to={qrInfo.qrPath} target="_blank" className="btn btn-ghost btn-sm" style={{ textDecoration: 'none' }}>
                Open Public Page
              </Link>
            </div>
          </div>
        </Modal>
      )}
    </>
  );
}

const linkBtn: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-xs)', padding: 0 };

/** PROD-010 — Barcode/QR preview: fetches the variant's registry entries and renders the PNG. */
function BarcodePreviewButton({ variantId }: { variantId: string }) {
  const [open, setOpen] = useState(false);
  const [entries, setEntries] = useState<BarcodeView[] | null>(null);
  const [selected, setSelected] = useState<BarcodeView | null>(null);

  const load = async () => {
    try {
      const list = await barcodeApi.listForVariant(variantId);
      setEntries(list);
      setSelected(list.find((e) => e.primary) ?? list[0] ?? null);
      setOpen(true);
    } catch (e) {
      toast('error', e instanceof Error ? e.message : 'Failed to load barcodes');
    }
  };

  return (
    <>
      <button onClick={load} style={linkBtn}>preview</button>
      {open && (
        <Modal open={open} title="Barcode / QR preview" onClose={() => setOpen(false)} width={480}>
          {entries && entries.length > 1 && (
            <div style={{ marginBottom: 12, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              {entries.map((e) => (
                <button key={e.id} onClick={() => setSelected(e)}
                  style={{ padding: '4px 8px', fontSize: 'var(--text-xs)', borderRadius: 999, cursor: 'pointer',
                    border: '1px solid ' + (selected?.id === e.id ? 'var(--blue)' : 'var(--border-strong)'),
                    background: selected?.id === e.id ? 'var(--blue-soft)' : '#fff' }}>
                  {e.symbology} {e.primary ? '· primary' : ''}{e.active ? '' : ' · retired'}
                </button>
              ))}
            </div>
          )}
          {selected && (
            <>
              <img src={barcodeApi.imageUrl(selected.id)} alt={`Barcode ${selected.code}`}
                style={{ width: '100%', border: '1px solid var(--border)', borderRadius: 'var(--radius-md)', background: '#fff' }} />
              <p style={{ marginTop: 10, fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
                Code: <strong>{selected.code}</strong> · Symbology: {selected.symbology}
                {selected.retiredAt && <> · retired {new Date(selected.retiredAt).toLocaleString('en-IN')}</>}
              </p>
              <p style={{ marginTop: 6, fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>
                QR codes encode the public lookup URL (Google Lens compatible). Print at 300 dpi for labels.
              </p>
            </>
          )}
        </Modal>
      )}
    </>
  );
}

function PriceButton({ variant, onDone }: { variant: VariantView; onDone: () => void }) {
  const [open, setOpen] = useState(false);
  const [price, setPrice] = useState(String(variant.sellingPrice ?? ''));
  const [reason, setReason] = useState('');
  return (
    <>
      <button onClick={() => setOpen(true)} style={linkBtn}>price</button>
      {open && (
        <Modal open={open} title="Change selling price" onClose={() => setOpen(false)}>
          <Field label="New price (INR)" required>
            <Input type="number" min="0" step="0.01" value={price} onChange={(e) => setPrice(e.target.value)} />
          </Field>
          <Field label="Reason">
            <Input value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Season discount, cost change…" />
          </Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
            <Button variant="secondary" onClick={() => setOpen(false)}>Cancel</Button>
            <Button onClick={async () => {
              try {
                await variantsApi.updatePrice(variant.id, Number(price), reason || undefined);
                toast('success', 'Price updated — history recorded');
                setOpen(false);
                onDone();
              } catch (e) { toast('error', e instanceof Error ? e.message : 'Failed'); }
            }}>Save price</Button>
          </div>
        </Modal>
      )}
    </>
  );
}

function AddVariantModal({ productId, onClose, onCreated }: { productId: string; onClose: () => void; onCreated: () => void }) {
  const [form, setForm] = useState({ sizeSystem: 'UK', sizeValue: '', colorName: '', packaging: 'BOX', origin: '', sellingPrice: '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const sizes = useQuery({ queryKey: ['effective-attrs-for-variants', productId], queryFn: async () => {
    const p = await productsApi.get(productId);
    return p.category ? await categoriesApi.effectiveAttributes(p.category.id) : [];
  }});
  const sizeAttr = sizes.data?.find((a) => a.dataType === 'SIZE');

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      await variantsApi.create(productId, {
        sizeSystem: form.sizeSystem || undefined,
        sizeValue: form.sizeValue.trim() || undefined,
        colorName: form.colorName.trim() || undefined,
        packaging: form.packaging || undefined,
        origin: form.origin || undefined,
        sellingPrice: form.sellingPrice === '' ? undefined : Number(form.sellingPrice),
        status: 'ACTIVE',
      });
      toast('success', 'Variant created — generate its SKU next');
      onCreated();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to create variant');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Add variant" onClose={onClose}>
      <div style={{ display: 'grid', gap: 0 }}>
        <Field label="Size system">
          <Select value={form.sizeSystem} onChange={(e) => setForm({ ...form, sizeSystem: e.target.value })}>
            {['UK', 'EU', 'US', 'IND'].map((s) => <option key={s} value={s}>{s}</option>)}
          </Select>
        </Field>
        {sizeAttr ? (
          <Field label="Size" required hint={`Options from ${sizeAttr.name}`}>
            <DebouncedInput value={form.sizeValue} onChange={(v) => setForm({ ...form, sizeValue: v.toUpperCase() })}
              placeholder={sizeAttr.options[0]?.value ?? 'UK 9'} list="size-options" />
            <datalist id="size-options">
              {sizeAttr.options.map((o) => <option key={o.id} value={o.value} />)}
            </datalist>
          </Field>
        ) : (
          <Field label="Size" hint="No SIZE attribute bound to this category — type any value">
            <Input value={form.sizeValue} onChange={(e) => setForm({ ...form, sizeValue: e.target.value.toUpperCase() })} />
          </Field>
        )}
        <Field label="Colour">
          <Input value={form.colorName} onChange={(e) => setForm({ ...form, colorName: e.target.value.toUpperCase() })} placeholder="WHITE" />
        </Field>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
          <Field label="Packaging">
            <Select value={form.packaging} onChange={(e) => setForm({ ...form, packaging: e.target.value })}>
              <option value="">— none —</option>
              <option value="BOX">Box</option>
              <option value="WITHOUT_BOX">Without box</option>
            </Select>
          </Field>
          <Field label="Selling price (INR)">
            <Input type="number" min="0" step="0.01" value={form.sellingPrice} onChange={(e) => setForm({ ...form, sellingPrice: e.target.value })} />
          </Field>
        </div>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)' }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button onClick={submit} disabled={busy}>{busy ? 'Creating…' : 'Create variant'}</Button>
        </div>
      </div>
    </Modal>
  );
}
