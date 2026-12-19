import { useEffect, useState } from 'react';
import { Download, Eye, FileText, Share2, CheckSquare, Square } from 'lucide-react';
import { get } from '../../api/client';
import { gelaxApi } from '../../api/gelax';
import { Badge, Button, Field, Input, Modal, PageHeader, Select } from '../../components/ui';
import { ProductThumbnail } from '../../components/ui/ProductThumbnail';
import { useAuth } from '../../auth/AuthContext';

export default function WholesaleCataloguePage() {
  const { hasPermission } = useAuth();
  const isAdmin = hasPermission('PURCHASE_COST_VIEW');

  const [items, setItems] = useState<any[]>([]);
  const [categories, setCategories] = useState<any[]>([]);
  const [brands, setBrands] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [origin, setOrigin] = useState<'ALL' | 'CHINA' | 'INDIA'>('ALL');
  const [categoryId, setCategoryId] = useState('');
  const [brandId, setBrandId] = useState('');
  const [inStockOnly, setInStockOnly] = useState(true);
  const [sizeValue, setSizeValue] = useState('');
  const [q, setQ] = useState('');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);

  const [busyPdf, setBusyPdf] = useState(false);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);

  const [shareOpen, setShareOpen] = useState(false);
  const [sharePhone, setSharePhone] = useState('');
  const [shareCustomerName, setShareCustomerName] = useState('');
  const [shareNote, setShareNote] = useState('');
  const [shareStatus, setShareStatus] = useState<string | null>(null);
  const [shareUrl, setShareUrl] = useState<string | null>(null);
  const [sharing, setSharing] = useState(false);

  useEffect(() => {
    get<any[]>('/categories').then(setCategories).catch(() => setCategories([]));
    get<any[]>('/brands').then(setBrands).catch(() => setBrands([]));
  }, []);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await gelaxApi.catalogueItems({
        origin: origin === 'ALL' ? undefined : origin,
        categoryId: categoryId || undefined,
        brandId: brandId || undefined,
        inStockOnly,
        sizeValue: sizeValue.trim() || undefined,
        q: q.trim() || undefined,
      });
      setItems(data);
    } catch (e: any) {
      setError(e?.message ?? 'Failed to load catalogue');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (isAdmin) load();
    else setLoading(false);
  }, [isAdmin, origin, categoryId, brandId, inStockOnly]);

  useEffect(() => {
    return () => {
      if (previewUrl) URL.revokeObjectURL(previewUrl);
    };
  }, [previewUrl]);

  if (!isAdmin) {
    return (
      <div className="page">
        <PageHeader title="Product Catalogue" subtitle="Restricted to authorized Admin users" />
        <div className="card">
          <div className="text-muted">You do not have permission to generate or share wholesale catalogues.</div>
        </div>
      </div>
    );
  }

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const selectAllVisible = () => {
    if (selectedIds.length === items.length) setSelectedIds([]);
    else setSelectedIds(items.map((it) => it.productId));
  };

  const buildPdfPayload = () => ({
    origin: origin === 'ALL' ? undefined : origin,
    categoryId: categoryId || undefined,
    brandId: brandId || undefined,
    inStockOnly,
    sizeValue: sizeValue.trim() || undefined,
    q: q.trim() || undefined,
    productIds: selectedIds.length > 0 ? selectedIds : undefined,
  });

  const handleDownloadPdf = async () => {
    setBusyPdf(true);
    setError(null);
    try {
      const blob = await gelaxApi.downloadCataloguePdf(buildPdfPayload());
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `gelax-wholesale-catalogue-${new Date().toISOString().slice(0, 10)}.pdf`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 5000);
    } catch (e: any) {
      setError(e?.message ?? 'Failed to generate PDF');
    } finally {
      setBusyPdf(false);
    }
  };

  const handlePreviewPdf = async () => {
    setBusyPdf(true);
    setError(null);
    try {
      const blob = await gelaxApi.downloadCataloguePdf(buildPdfPayload());
      if (previewUrl) URL.revokeObjectURL(previewUrl);
      const url = URL.createObjectURL(blob);
      setPreviewUrl(url);
    } catch (e: any) {
      setError(e?.message ?? 'Failed to preview PDF');
    } finally {
      setBusyPdf(false);
    }
  };

  const handleShareWhatsApp = async () => {
    if (!sharePhone.trim()) return;
    setSharing(true);
    setShareStatus(null);
    setShareUrl(null);
    try {
      const res = await gelaxApi.shareCatalogueWhatsApp({
        phone: sharePhone.trim(),
        customerName: shareCustomerName.trim() || undefined,
        note: shareNote.trim() || undefined,
      });
      setShareStatus(`Catalogue share logged (status: ${res.status || 'LOGGED'}).`);
      if (res.clickToChatUrl) {
        setShareUrl(res.clickToChatUrl);
      }
    } catch (e: any) {
      setShareStatus(e?.message ?? 'Failed to share via WhatsApp');
    } finally {
      setSharing(false);
    }
  };

  const totalPairs = items.reduce((s, it) => s + Number(it.totalAvailablePairs || 0), 0);

  return (
    <div className="page">
      <PageHeader
        title="Wholesale Product Catalogue"
        subtitle="Live inventory catalogue (excludes prices, costs, profits & rack locations)"
        actions={
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <Button variant="secondary" onClick={handlePreviewPdf} disabled={busyPdf}>
              <Eye size={15} /> Preview PDF
            </Button>
            <Button variant="primary" onClick={handleDownloadPdf} disabled={busyPdf}>
              <Download size={15} /> {busyPdf ? 'Generating...' : 'Download PDF'}
            </Button>
            <Button variant="secondary" onClick={() => { setShareStatus(null); setShareUrl(null); setShareOpen(true); }}>
              <Share2 size={15} /> Share via WhatsApp
            </Button>
          </div>
        }
      />

      {error && <div className="alert-error">{error}</div>}

      <div className="card" style={{ marginBottom: 12 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'flex-end' }}>
          <div style={{ minWidth: 150 }}>
            <Field label="Origin">
              <Select value={origin} onChange={(e) => setOrigin(e.target.value as any)}>
                <option value="ALL">All Origins</option>
                <option value="CHINA">China Products</option>
                <option value="INDIA">India Products</option>
              </Select>
            </Field>
          </div>
          <div style={{ minWidth: 170 }}>
            <Field label="Category">
              <Select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
                <option value="">All Categories</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>{c.name}</option>
                ))}
              </Select>
            </Field>
          </div>
          <div style={{ minWidth: 160 }}>
            <Field label="Brand">
              <Select value={brandId} onChange={(e) => setBrandId(e.target.value)}>
                <option value="">All Brands</option>
                {brands.map((b) => (
                  <option key={b.id} value={b.id}>{b.name}</option>
                ))}
              </Select>
            </Field>
          </div>
          <div style={{ width: 110 }}>
            <Field label="Size">
              <Input
                placeholder="e.g. 8"
                value={sizeValue}
                onChange={(e) => setSizeValue(e.target.value)}
              />
            </Field>
          </div>
          <div style={{ flex: 1, minWidth: 200 }}>
            <Field label="Search Product / Code / Model">
              <Input
                placeholder="Search name, SKU, article..."
                value={q}
                onChange={(e) => setQ(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') load(); }}
              />
            </Field>
          </div>
          <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13, paddingBottom: 8, cursor: 'pointer' }}>
            <input type="checkbox" checked={inStockOnly} onChange={(e) => setInStockOnly(e.target.checked)} />
            In-Stock Only
          </label>
          <Button variant="secondary" onClick={load}>Apply</Button>
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 10, fontSize: 13 }}>
          <div className="text-muted">
            Showing <strong>{items.length}</strong> models · <strong>{totalPairs}</strong> live available pairs (reserved stock excluded)
            {selectedIds.length > 0 && ` · ${selectedIds.length} selected for PDF`}
          </div>
          <Button small variant="ghost" onClick={selectAllVisible}>
            {selectedIds.length === items.length && items.length > 0 ? <CheckSquare size={14} /> : <Square size={14} />}
            {selectedIds.length === items.length && items.length > 0 ? 'Clear Selection' : 'Select All Visible'}
          </Button>
        </div>
      </div>

      {loading ? (
        <div className="card text-muted">Loading live inventory catalogue...</div>
      ) : items.length === 0 ? (
        <div className="card text-muted">No matching products found for the current filters.</div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(310px, 1fr))', gap: 12 }}>
          {items.map((it) => {
            const isSel = selectedIds.includes(it.productId);
            return (
              <div
                key={it.productId}
                className="card"
                onClick={() => toggleSelect(it.productId)}
                style={{
                  cursor: 'pointer',
                  borderColor: isSel ? 'var(--accent)' : undefined,
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 10,
                }}
              >
                <div style={{ display: 'flex', gap: 12, alignItems: 'flex-start' }}>
                  <ProductThumbnail mainImageId={it.mainImageId} alt={it.productName} size={60} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 6 }}>
                      <strong style={{ fontSize: 15, lineHeight: 1.25 }}>{it.productName}</strong>
                      <input type="checkbox" checked={isSel} onChange={() => {}} onClick={(e) => e.stopPropagation()} />
                    </div>
                    <div className="text-muted" style={{ fontSize: 12, marginTop: 2 }}>
                      Code: <code>{it.productCode}</code> · Model: {it.modelName}
                    </div>
                    <div style={{ display: 'flex', gap: 6, marginTop: 6, flexWrap: 'wrap' }}>
                      <Badge tone={it.origin === 'CHINA' ? 'neutral' : 'success'}>{it.origin}</Badge>
                      <Badge tone="muted">{it.packaging === 'WITHOUT_BOX' ? 'Without Box' : 'With Box'}</Badge>
                      <Badge tone="success">{it.totalAvailablePairs} Pairs</Badge>
                    </div>
                  </div>
                </div>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  {(it.sizes || []).map((sz: any) => (
                    <span
                      key={sz.variantId}
                      style={{
                        fontSize: 12,
                        padding: '3px 8px',
                        borderRadius: 8,
                        background: 'var(--bg-subtle, #f3f4f6)',
                        border: '1px solid var(--border)',
                      }}
                    >
                      Size {sz.sizeValue}: <strong>{sz.availableQty}</strong>
                    </span>
                  ))}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {previewUrl && (
        <Modal open title="Wholesale Catalogue PDF Preview" onClose={() => setPreviewUrl(null)} width={920}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span className="text-muted" style={{ fontSize: 12 }}>
                <FileText size={14} style={{ verticalAlign: 'middle' }} /> Stock availability can change and must be reconfirmed before order acceptance.
              </span>
              <Button small variant="primary" onClick={handleDownloadPdf}>
                <Download size={14} /> Download PDF
              </Button>
            </div>
            <iframe
              src={previewUrl}
              title="Catalogue PDF Preview"
              style={{ width: '100%', height: '70vh', border: '1px solid var(--border)', borderRadius: 10 }}
            />
          </div>
        </Modal>
      )}

      {shareOpen && (
        <Modal open title="Share Catalogue via WhatsApp" onClose={() => setShareOpen(false)} width={520}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div className="text-muted" style={{ fontSize: 12 }}>
              Download the generated PDF and share it with your wholesale buyer via Meta Cloud API or WhatsApp Click-to-Chat.
            </div>
            <Field label="Wholesaler WhatsApp Number" required>
              <Input
                placeholder="e.g. 919876543210 or 9876543210"
                value={sharePhone}
                onChange={(e) => setSharePhone(e.target.value)}
              />
            </Field>
            <Field label="Customer / Business Name">
              <Input
                placeholder="e.g. Sharma Footwear"
                value={shareCustomerName}
                onChange={(e) => setShareCustomerName(e.target.value)}
              />
            </Field>
            <Field label="Custom Note">
              <Input
                placeholder="Fresh stock catalogue attached — reply with size & qty"
                value={shareNote}
                onChange={(e) => setShareNote(e.target.value)}
              />
            </Field>
            {shareStatus && <Badge tone="success">{shareStatus}</Badge>}
            {shareUrl && (
              <a
                href={shareUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="btn btn-primary"
                style={{ textAlign: 'center', textDecoration: 'none', padding: '8px 14px', borderRadius: 8, background: '#202124', color: '#fff', fontWeight: 600 }}
              >
                Open WhatsApp Chat
              </a>
            )}
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 6 }}>
              <Button variant="ghost" onClick={() => setShareOpen(false)}>Close</Button>
              <Button variant="primary" onClick={handleShareWhatsApp} disabled={sharing || !sharePhone.trim()}>
                {sharing ? 'Sending...' : 'Send / Log Share'}
              </Button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
