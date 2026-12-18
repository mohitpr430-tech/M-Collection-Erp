import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { QrCode, Search } from 'lucide-react';
import { PageHeader, Button, Input, Spinner, EmptyState, StatusBadge, Modal, Field, toast } from '../../components/ui';
import { ProductThumbnail } from '../../components/ui/ProductThumbnail';
import { barcodeExtApi } from '../../api/entities';
import { gelaxApi } from '../../api/gelax';
import { useAuth } from '../../auth/AuthContext';

/**
 * BAR-003 Mobile Barcode Scanner · BAR-004 Lookup Result.
 * Camera: native BarcodeDetector (Chrome/Android) with graceful fallback to
 * manual entry everywhere else — no unapproved third-party decoder. Honest
 * device note: real-device testing is a UAT item (Android Chrome / iOS Safari).
 */
type ScanResult = {
  productName?: string; sku?: string; size?: string; color?: string; packaging?: string;
  availability?: { available: string; status: string };
  locations?: { warehouse: string; rack: string; shelf: string; locationCode: string; available: string }[];
  imageUrl?: string;
};

export function ScannerPage() {
  const { hasPermission } = useAuth();
  const [mode, setMode] = useState<'labels' | 'scan'>('labels');
  const [searchQ, setSearchQ] = useState('');
  const [qrProduct, setQrProduct] = useState<any | null>(null);
  const [qrInfo, setQrInfo] = useState<any | null>(null);
  const [qrCopies, setQrCopies] = useState(1);

  const videoRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [manual, setManual] = useState('');
  const [scanning, setScanning] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [result, setResult] = useState<ScanResult | null>(null);
  const [lookupCode, setLookupCode] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const catalogQ = useQuery({
    queryKey: ['scanner-products', searchQ],
    queryFn: () => gelaxApi.catalogOverview({ origin: 'ALL', packaging: 'ALL', q: searchQ }),
    enabled: mode === 'labels',
  });

  const supportsDetector = typeof (window as unknown as { BarcodeDetector?: unknown }).BarcodeDetector !== 'undefined';

  useEffect(() => {
    if (!scanning || !supportsDetector) return;
    let cancelled = false;
    let detector: { detect: (v: HTMLVideoElement) => Promise<{ rawValue: string }[]> };
    (async () => {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: 'environment' } }, audio: false,
        });
        if (cancelled) { stream.getTracks().forEach((t) => t.stop()); return; }
        streamRef.current = stream;
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          await videoRef.current.play();
        }
        const BD = (window as unknown as { BarcodeDetector: new (o?: { formats?: string[] }) => typeof detector })
          .BarcodeDetector;
        detector = new BD({ formats: ['qr_code', 'code_128', 'ean_13', 'code_39'] });
        const loop = async () => {
          if (cancelled || !videoRef.current) return;
          try {
            const codes = await detector.detect(videoRef.current);
            if (codes.length > 0) {
              const raw = codes[0].rawValue;
              // QR payloads carry the lookup URL — extract the token; plain codes are barcodes
              const token = raw.includes('/l/') ? raw.slice(raw.lastIndexOf('/') + 1) : null;
              stopCamera();
              if (token) {
                const r = await barcodeExtApi.publicTokenLookup(token);
                setResult(r as ScanResult);
              } else {
                setLookupCode(raw);
              }
              return;
            }
          } catch { /* frame not ready */ }
          requestAnimationFrame(() => void loop());
        };
        void loop();
      } catch (e) {
        setCameraError(e instanceof Error && e.name === 'NotAllowedError'
          ? 'Camera permission denied — use manual entry below.'
          : 'Camera unavailable on this device — use manual entry below.');
        setScanning(false);
      }
    })();
    return () => { cancelled = true; stopCamera(); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scanning]);

  function stopCamera() {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setScanning(false);
  }

  const authedLookup = useQuery({
    queryKey: ['barcode-lookup', lookupCode],
    queryFn: () => import('../../api/client').then((c) => c.get<ScanResult>(`/barcode/lookup/${lookupCode}`)),
    enabled: !!lookupCode,
  });
  useEffect(() => { if (authedLookup.data) setResult(authedLookup.data); }, [authedLookup.data]);

  if (!hasPermission('BARCODE_SCAN')) {
    return <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>You need the barcode-scan permission to use the scanner.</div>;
  }

  return (
    <>
      <PageHeader
        breadcrumb="Scanner & Labels"
        title="Product QR & Barcode Labels"
        subtitle="Generate mobile-ready QR labels (Google Lens / Camera) using each product's master code"
        actions={
          <div style={{ display: 'flex', gap: 8 }}>
            <Button variant={mode === 'labels' ? 'primary' : 'secondary'} onClick={() => setMode('labels')}>
              QR Label Creation
            </Button>
            <Button variant={mode === 'scan' ? 'primary' : 'secondary'} onClick={() => setMode('scan')}>
              Quick Scan
            </Button>
          </div>
        }
      />

      {mode === 'labels' ? (
        <>
          <div className="card" style={{ padding: 14, marginBottom: 14 }}>
            <div style={{ position: 'relative', maxWidth: 420 }}>
              <Search size={15} style={{ position: 'absolute', left: 10, top: '50%', transform: 'translateY(-50%)', color: 'var(--ink-muted)' }} />
              <Input
                style={{ paddingLeft: 34 }}
                placeholder="Search products by name, model, or code..."
                value={searchQ}
                onChange={(e) => setSearchQ(e.target.value)}
              />
            </div>
          </div>

          {catalogQ.isLoading ? (
            <Spinner label="Loading registered products" />
          ) : (
            <div className="card" style={{ overflowX: 'auto' }}>
              <table className="table">
                <thead>
                  <tr>
                    <th>Product</th>
                    <th>Master Code</th>
                    <th>Origin</th>
                    <th>Available Sizes</th>
                    <th>Warehouse &gt; Rack &gt; Shelf</th>
                    <th style={{ textAlign: 'right' }}>Total Pairs</th>
                    <th style={{ textAlign: 'right' }}>Label</th>
                  </tr>
                </thead>
                <tbody>
                  {(catalogQ.data?.items ?? []).length === 0 ? (
                    <tr><td colSpan={7} style={{ textAlign: 'center', padding: 28, color: 'var(--ink-muted)' }}>No products found.</td></tr>
                  ) : (catalogQ.data?.items ?? []).map((p: any) => (
                    <tr key={p.id}>
                      <td>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                          <ProductThumbnail mainImageId={p.mainImageId} alt={p.name} size={40} />
                          <div>
                            <div style={{ fontWeight: 600 }}>{p.name}</div>
                            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{p.modelName}</div>
                          </div>
                        </div>
                      </td>
                      <td style={{ fontFamily: 'monospace', fontWeight: 600 }}>{p.code}</td>
                      <td><StatusBadge status={p.origin} /></td>
                      <td>
                        <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
                          {(p.sizes ?? []).map((s: any) => (
                            <span key={s.variantId} style={{ fontSize: 11.5, padding: '2px 7px', borderRadius: 6, background: '#F5F6F3', border: '1px solid var(--border)' }}>
                              {s.sizeValue}: <strong>{s.availableQty}</strong>
                            </span>
                          ))}
                        </div>
                      </td>
                      <td style={{ fontSize: 12 }}>
                        {(p.sizes ?? []).flatMap((s: any) =>
                          (s.locations ?? []).map((l: any, idx: number) => (
                            <div key={`${s.variantId}-${idx}`}>{l.warehouseName} &gt; {l.rackCode || '-'} &gt; {l.shelfCode || '-'} ({l.qty})</div>
                          ))
                        )}
                      </td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{p.totalAvailablePairs}</td>
                      <td style={{ textAlign: 'right' }}>
                        <Button
                          small
                          onClick={async () => {
                            try {
                              const info = await gelaxApi.generateProductQr(p.id);
                              setQrProduct(p);
                              setQrInfo(info);
                              setQrCopies(1);
                            } catch (e) {
                              toast('error', e instanceof Error ? e.message : 'Failed to generate QR');
                            }
                          }}
                        >
                          <QrCode size={14} /> Generate QR / Barcode
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {qrProduct && qrInfo && (
            <Modal open={!!qrInfo} title={`QR Label — ${qrInfo.productCode}`} onClose={() => { setQrInfo(null); setQrProduct(null); }} width={580}>
              <div style={{ display: 'grid', gap: 14 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12, padding: 10, background: '#F5F6F3', borderRadius: 12 }}>
                  <ProductThumbnail mainImageId={qrProduct.mainImageId} alt={qrProduct.name} size={52} />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 700 }}>{qrProduct.name} ({qrProduct.modelName})</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>
                      Code: <strong>{qrInfo.productCode}</strong> · Origin: <strong>{qrInfo.origin}</strong> · Total Available: <strong>{qrProduct.totalAvailablePairs} pairs</strong>
                    </div>
                  </div>
                </div>

                <div style={{ display: 'flex', gap: 12, alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap' }}>
                  <Field label="Label copies">
                    <Input type="number" min={1} max={24} value={qrCopies} onChange={(e) => setQrCopies(Math.max(1, Number(e.target.value || 1)))} style={{ width: 90 }} />
                  </Field>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <a
                      href={`/api/v1/catalog/products/${qrProduct.id}/qr-image?baseUrl=${encodeURIComponent(window.location.origin)}`}
                      download={`${qrInfo.productCode}-qr.png`}
                      className="btn btn-secondary"
                      style={{ textDecoration: 'none' }}
                    >
                      Download QR
                    </a>
                    <Button type="button" onClick={() => window.print()}>Print / Save PDF</Button>
                  </div>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 12 }}>
                  {Array.from({ length: qrCopies }).map((_, i) => (
                    <div key={i} style={{ border: '1px dashed var(--border-strong)', borderRadius: 12, padding: 12, textAlign: 'center', background: '#fff' }}>
                      <img
                        src={`/api/v1/catalog/products/${qrProduct.id}/qr-image?baseUrl=${encodeURIComponent(window.location.origin)}`}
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
                  <span>Google Lens / Mobile URL: <code>{window.location.origin}{qrInfo.qrPath}</code></span>
                  <Link to={qrInfo.qrPath} target="_blank" className="btn btn-ghost btn-sm" style={{ textDecoration: 'none' }}>
                    Open Public Page
                  </Link>
                </div>
              </div>
            </Modal>
          )}
        </>
      ) : (
      <>
      <div className="card" style={{ padding: 14, marginBottom: 14 }}>
        {scanning ? (
          <video ref={videoRef} style={{ width: '100%', maxWidth: 480, borderRadius: 8, background: '#000' }} muted playsInline />
        ) : (
          <div style={{ padding: 20, textAlign: 'center' }}>
            <Button onClick={() => { setCameraError(null); setScanning(true); }}>Open camera</Button>
            <p style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)', marginBottom: 0 }}>
              {supportsDetector
                ? 'Live scanning uses this device camera (rear preferred).'
                : 'This browser has no native barcode decoder — use manual entry below.'}
            </p>
            {cameraError && <p style={{ color: 'var(--warning)', fontSize: 'var(--text-sm)' }}>{cameraError}</p>}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
          <Input placeholder="…or type barcode / SKU" aria-label="Manual barcode entry" value={manual}
                 onChange={(e) => setManual(e.target.value)}
                 onKeyDown={(e) => { if (e.key === 'Enter' && manual) { stopCamera(); setLookupCode(manual.trim()); setResult(null); } }} />
          <Button variant="secondary" onClick={() => { if (manual) { stopCamera(); setLookupCode(manual.trim()); setResult(null); } }}>Look up</Button>
        </div>
      </div>

      {lookupCode && !result && (authedLookup.isLoading || authedLookup.isFetching) && <Spinner />}
      {authedLookup.isError && <div className="card"><EmptyState title="Unknown barcode" description="No active barcode matches this code." /></div>}

      {result && <LookupResultCard result={result} copied={copied} onCopy={() => {
        void navigator.clipboard.writeText(result.sku ?? '');
        setCopied(true);
        window.setTimeout(() => setCopied(false), 1500);
      }} />}
      </>
      )}
    </>
  );
}

/** BAR-004 — the product result screen (also BAR-005 fields when opened from /l/). */
export function LookupResultCard({ result, copied, onCopy, publicView }: {
  result: ScanResult; copied?: boolean; onCopy?: () => void; publicView?: boolean;
}) {
  return (
    <div className="card" style={{ padding: 16, maxWidth: 520 }}>
      {result.imageUrl && (
        <img src={result.imageUrl} alt="Product" style={{ width: '100%', maxHeight: 220, objectFit: 'contain', borderRadius: 8, marginBottom: 12 }} />
      )}
      <h2 style={{ margin: '0 0 4px', color: 'var(--navy)' }}>{result.productName ?? 'Product'}</h2>
      <div style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 10 }}>
        <code style={{ fontWeight: 600 }}>{result.sku}</code>
        {onCopy && <button className="linklike" onClick={onCopy}>{copied ? 'copied' : 'copy SKU'}</button>}
      </div>
      <dl style={{ display: 'grid', gridTemplateColumns: 'auto 1fr', gap: '4px 14px', fontSize: 'var(--text-sm)', margin: 0 }}>
        {result.size && <><dt style={{ color: 'var(--ink-secondary)' }}>Size</dt><dd style={{ margin: 0 }}>{result.size}</dd></>}
        {result.color && <><dt style={{ color: 'var(--ink-secondary)' }}>Colour</dt><dd style={{ margin: 0 }}>{result.color}</dd></>}
        {result.packaging && <><dt style={{ color: 'var(--ink-secondary)' }}>Packaging</dt><dd style={{ margin: 0 }}>{result.packaging}</dd></>}
      </dl>
      {result.availability && (
        <div style={{ marginTop: 14 }}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', textTransform: 'uppercase', letterSpacing: 0.5 }}>Stock availability</div>
          <div style={{ display: 'flex', gap: 10, alignItems: 'baseline' }}>
            <strong style={{ fontSize: 22, color: 'var(--navy)' }}>{result.availability.available}</strong>
            <StatusBadge status={result.availability.status} />
          </div>
        </div>
      )}
      {result.locations && result.locations.length > 0 && (
        <div style={{ marginTop: 14 }}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', textTransform: 'uppercase', letterSpacing: 0.5 }}>
            Location{result.locations.length > 1 ? 's' : ''}
          </div>
          {result.locations.map((l, i) => (
            <div key={i} style={{ display: 'flex', gap: 12, marginTop: 6, fontSize: 'var(--text-sm)' }}>
              <strong>{l.warehouse}</strong><span>Rack {l.rack}</span><span>Shelf {l.shelf}</span>
              {l.available != null && <span>· {l.available} available</span>}
            </div>
          ))}
          {result.locations.length > 1 && (
            <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', marginBottom: 0 }}>
              Stock is distributed across multiple shelves — all locations shown.
            </p>
          )}
        </div>
      )}
      {!publicView && (
        <div style={{ display: 'flex', gap: 8, marginTop: 16 }}>
          <a className="btn btn-secondary" href={`/inventory/variants`} style={{ textDecoration: 'none' }}>View inventory</a>
          <a className="btn btn-secondary" href={`/inventory/ledger`} style={{ textDecoration: 'none' }}>View stock ledger</a>
        </div>
      )}
    </div>
  );
}
