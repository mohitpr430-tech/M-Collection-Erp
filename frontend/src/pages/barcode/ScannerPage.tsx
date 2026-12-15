import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { PageHeader, Button, Input, Spinner, EmptyState, StatusBadge } from '../../components/ui';
import { barcodeExtApi } from '../../api/entities';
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
  const videoRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [manual, setManual] = useState('');
  const [scanning, setScanning] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [result, setResult] = useState<ScanResult | null>(null);
  const [lookupCode, setLookupCode] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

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
        breadcrumb="Barcode / Scanner"
        title="Barcode Scanner"
        subtitle="Scan a QR label or type a barcode — stock and shelf resolve live"
        actions={result && <Button variant="secondary" onClick={() => { setResult(null); setLookupCode(null); }}>Scan again</Button>}
      />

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
