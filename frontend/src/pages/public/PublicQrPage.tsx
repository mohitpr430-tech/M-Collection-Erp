import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Package, MapPin, ShieldCheck, Clock } from 'lucide-react';
import { gelaxApi } from '../../api/gelax';
import { BrandLogo } from '../../components/brand/BrandLogo';
import { Spinner, ErrorState } from '../../components/ui';

export function PublicQrPage() {
  const { token = '' } = useParams();
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['public-qr', token],
    queryFn: () => gelaxApi.publicQrLookup(token),
    enabled: Boolean(token),
    retry: false,
  });

  if (isLoading) return <Spinner label="Loading product availability" />;
  if (isError) {
    return (
      <div style={{ minHeight: '100vh', background: '#080A09', color: '#FFFFFF', display: 'grid', placeItems: 'center', padding: 20 }}>
        <div style={{ maxWidth: 420, width: '100%', background: '#171A18', borderRadius: 18, padding: 24, border: '1px solid rgba(255,255,255,0.12)' }}>
          <ErrorState message={error instanceof Error ? error.message : 'QR code not found'} />
        </div>
      </div>
    );
  }

  return (
    <div style={{ minHeight: '100vh', background: '#F5F6F3', color: '#202124', padding: '18px 14px 40px' }}>
      <div style={{ maxWidth: 680, margin: '0 auto' }}>
        <div style={{
          background: '#202124', color: '#FFFFFF', borderRadius: 20, padding: '18px 20px',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 16,
        }}>
          <BrandLogo dark scale={0.78} />
          <span style={{
            display: 'inline-flex', alignItems: 'center', gap: 6,
            fontSize: 11.5, fontWeight: 600, color: '#D9FF00',
            background: 'rgba(217,255,0,0.12)', padding: '5px 10px', borderRadius: 999,
          }}>
            <ShieldCheck size={14} /> Live Read-Only Stock
          </span>
        </div>

        <div className="card" style={{ borderRadius: 20, padding: 22, marginBottom: 16 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 12, alignItems: 'center' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
              {data.imageUrl && (
                <img
                  src={data.imageUrl}
                  alt={data.productName}
                  style={{ width: 72, height: 72, objectFit: 'cover', borderRadius: 14, border: '1px solid var(--border)' }}
                />
              )}
              <div>
                <div style={{ fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)', letterSpacing: '0.06em' }}>
                  {data.productCode}
                </div>
                <h1 style={{ fontSize: 22, fontWeight: 700, marginTop: 4 }}>{data.productName}</h1>
                <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)', marginTop: 2 }}>
                  Model: <strong>{data.modelName}</strong> · Origin: <strong>{data.origin}</strong>
                  {data.qualityGrade ? ` · Grade: ${data.qualityGrade}` : ''}
                </div>
              </div>
            </div>
            <div style={{
              background: '#202124', color: '#FFFFFF', borderRadius: 14, padding: '10px 16px',
              textAlign: 'right', minWidth: 130,
            }}>
              <div style={{ fontSize: 11, color: '#A8AEA7' }}>Total Available</div>
              <div style={{ fontSize: 24, fontWeight: 700, color: '#D9FF00', fontVariantNumeric: 'tabular-nums' }}>
                {data.totalAvailablePairs ?? 0} Pairs
              </div>
            </div>
          </div>

          {data.lastUpdated && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--ink-muted)', marginTop: 12 }}>
              <Clock size={13} />
              <span>Last updated: {new Date(data.lastUpdated).toLocaleString('en-IN', { timeZone: 'Asia/Kolkata' })} IST</span>
            </div>
          )}
        </div>

        <div style={{ display: 'grid', gap: 12 }}>
          {(data.sizes ?? []).map((s: any, idx: number) => (
            <div key={idx} className="card" style={{ borderRadius: 16, padding: 16 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 8 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Package size={16} />
                  <span style={{ fontSize: 16, fontWeight: 700 }}>Size {s.sizeValue}</span>
                  <span style={{
                    fontSize: 11.5, padding: '2px 8px', borderRadius: 999,
                    background: '#F5F6F3', border: '1px solid var(--border)',
                  }}>
                    {s.packaging === 'WITHOUT_BOX' ? 'Without Box' : 'With Box'}
                  </span>
                </div>
                <span style={{
                  fontSize: 14, fontWeight: 700,
                  color: Number(s.availableQty) > 0 ? '#16A36A' : '#E45454',
                }}>
                  {s.availableQty} Pairs
                </span>
              </div>

              {(s.locations ?? []).length > 0 ? (
                <div style={{ display: 'grid', gap: 6, paddingTop: 6, borderTop: '1px solid var(--border)' }}>
                  {s.locations.map((loc: any, lIdx: number) => (
                    <div key={lIdx} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 13 }}>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: 'var(--ink-secondary)' }}>
                        <MapPin size={14} />
                        {loc.warehouseName} &gt; {loc.rackCode || '-'} &gt; {loc.shelfCode || '-'}
                      </span>
                      <strong>{loc.qty} pairs</strong>
                    </div>
                  ))}
                </div>
              ) : (
                <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>No shelf stock currently allocated</div>
              )}
            </div>
          ))}
        </div>

        <div style={{ textAlign: 'center', marginTop: 24, fontSize: 11.5, color: 'var(--ink-muted)' }}>
          GELAX ERP · Powered by Geeta Laxmi Enterprise
        </div>
      </div>
    </div>
  );
}
