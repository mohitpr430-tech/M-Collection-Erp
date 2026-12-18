import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Package, QrCode, Search, ArrowLeft } from 'lucide-react';
import { gelaxApi } from '../../api/gelax';
import { PageHeader, Spinner, ErrorState, StatusBadge } from '../../components/ui';
import { ProductThumbnail } from '../../components/ui/ProductThumbnail';

export function CatalogOverviewPage() {
  const [origin, setOrigin] = useState<'ALL' | 'CHINA' | 'INDIA'>('ALL');
  const [packaging, setPackaging] = useState<'ALL' | 'BOX' | 'WITHOUT_BOX'>('ALL');
  const [q, setQ] = useState('');

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ['catalog-overview', origin, packaging, q],
    queryFn: () => gelaxApi.catalogOverview({ origin, packaging, q }),
  });

  if (isLoading) return <Spinner label="Loading China & India product overview" />;
  if (isError) return <ErrorState message={error instanceof Error ? error.message : 'Failed to load'} onRetry={() => void refetch()} />;

  const items: any[] = data?.items ?? [];

  return (
    <>
      <PageHeader
        title="Product Overview — China & India"
        subtitle="Unique shoe models with live size-wise stock, packaging, and warehouse rack/shelf allocations"
        actions={
          <div style={{ display: 'flex', gap: 8 }}>
            <Link to="/" className="btn btn-secondary" style={{ textDecoration: 'none' }}>
              <ArrowLeft size={15} /> Dashboard
            </Link>
            <Link to="/products/new" className="btn btn-primary" style={{ textDecoration: 'none' }}>
              + Add Product
            </Link>
          </div>
        }
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 14, marginBottom: 18 }}>
        <button
          type="button"
          onClick={() => setOrigin(origin === 'CHINA' ? 'ALL' : 'CHINA')}
          className="card card-interactive"
          style={{
            textAlign: 'left', cursor: 'pointer', borderRadius: 16,
            borderColor: origin === 'CHINA' ? '#202124' : 'var(--border)',
            background: origin === 'CHINA' ? '#202124' : '#FFFFFF',
            color: origin === 'CHINA' ? '#FFFFFF' : '#202124',
          }}
        >
          <div style={{ fontSize: 12, opacity: 0.75, fontWeight: 600 }}>CHINA PRODUCTS</div>
          <div style={{ fontSize: 28, fontWeight: 700, margin: '6px 0 2px', fontVariantNumeric: 'tabular-nums' }}>
            {data?.chinaProducts ?? 0}
          </div>
          <div style={{ fontSize: 12, color: origin === 'CHINA' ? '#D9FF00' : 'var(--ink-secondary)' }}>
            {data?.chinaPairs ?? 0} pairs available
          </div>
        </button>

        <button
          type="button"
          onClick={() => setOrigin(origin === 'INDIA' ? 'ALL' : 'INDIA')}
          className="card card-interactive"
          style={{
            textAlign: 'left', cursor: 'pointer', borderRadius: 16,
            borderColor: origin === 'INDIA' ? '#202124' : 'var(--border)',
            background: origin === 'INDIA' ? '#202124' : '#FFFFFF',
            color: origin === 'INDIA' ? '#FFFFFF' : '#202124',
          }}
        >
          <div style={{ fontSize: 12, opacity: 0.75, fontWeight: 600 }}>INDIA PRODUCTS</div>
          <div style={{ fontSize: 28, fontWeight: 700, margin: '6px 0 2px', fontVariantNumeric: 'tabular-nums' }}>
            {data?.indiaProducts ?? 0}
          </div>
          <div style={{ fontSize: 12, color: origin === 'INDIA' ? '#D9FF00' : 'var(--ink-secondary)' }}>
            {data?.indiaPairs ?? 0} pairs available
          </div>
        </button>

        <div className="card" style={{ borderRadius: 16 }}>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600 }}>TOTAL UNIQUE MODELS</div>
          <div style={{ fontSize: 28, fontWeight: 700, margin: '6px 0 2px', fontVariantNumeric: 'tabular-nums' }}>
            {data?.totalProducts ?? 0}
          </div>
          <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>
            {data?.totalPairs ?? 0} total pairs across all sizes
          </div>
        </div>
      </div>

      <div className="card" style={{ borderRadius: 16, marginBottom: 16 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div style={{ position: 'relative', flex: '1 1 240px' }}>
            <Search size={15} style={{ position: 'absolute', left: 10, top: '50%', transform: 'translateY(-50%)', color: 'var(--ink-muted)' }} />
            <input
              className="input"
              style={{ paddingLeft: 34 }}
              placeholder="Search by product name, model, or code..."
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
          <select className="input" style={{ width: 160 }} value={origin} onChange={(e) => setOrigin(e.target.value as any)}>
            <option value="ALL">All Origins</option>
            <option value="CHINA">China</option>
            <option value="INDIA">India</option>
          </select>
          <select className="input" style={{ width: 180 }} value={packaging} onChange={(e) => setPackaging(e.target.value as any)}>
            <option value="ALL">All Packaging</option>
            <option value="BOX">With Box</option>
            <option value="WITHOUT_BOX">Without Box</option>
          </select>
        </div>
      </div>

      <div className="card" style={{ borderRadius: 16, overflowX: 'auto' }}>
        <table className="table">
          <thead>
            <tr>
              <th>Product / Model</th>
              <th>Code</th>
              <th>Origin</th>
              <th>Packaging</th>
              <th>Available Sizes</th>
              <th>Warehouse &gt; Rack &gt; Shelf</th>
              <th style={{ textAlign: 'right' }}>Total Pairs</th>
              <th style={{ textAlign: 'right' }}>Actions</th>
            </tr>
          </thead>
          <tbody>
            {items.length === 0 ? (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', padding: 32, color: 'var(--ink-muted)' }}>
                  <Package size={24} style={{ margin: '0 auto 8px', display: 'block', opacity: 0.5 }} />
                  No products match the selected filters.
                </td>
              </tr>
            ) : items.map((p) => (
              <tr key={p.id}>
                <td>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <ProductThumbnail mainImageId={p.mainImageId} alt={p.name} size={40} />
                    <div>
                      <div style={{ fontWeight: 600, color: '#202124' }}>{p.name}</div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                        {p.modelName}{p.qualityGrade ? ` · ${p.qualityGrade}` : ''}
                      </div>
                    </div>
                  </div>
                </td>
                <td style={{ fontFamily: 'monospace', fontWeight: 600 }}>{p.code}</td>
                <td>
                  <StatusBadge status={p.origin} />
                </td>
                <td>{p.packagingDefault === 'WITHOUT_BOX' ? 'Without Box' : 'With Box'}</td>
                <td>
                  <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
                    {(p.sizes ?? []).map((s: any) => (
                      <span
                        key={s.variantId}
                        style={{
                          fontSize: 11.5, padding: '2px 7px', borderRadius: 6,
                          background: '#F5F6F3', border: '1px solid var(--border)',
                          fontVariantNumeric: 'tabular-nums',
                        }}
                      >
                        {s.sizeValue}: <strong>{s.availableQty}</strong>
                      </span>
                    ))}
                  </div>
                </td>
                <td style={{ fontSize: 12 }}>
                  {(p.sizes ?? []).flatMap((s: any) =>
                    (s.locations ?? []).map((l: any, idx: number) => (
                      <div key={`${s.variantId}-${idx}`}>
                        Size {s.sizeValue}: {l.warehouseName} &gt; {l.rackCode || '-'} &gt; {l.shelfCode || '-'} ({l.qty})
                      </div>
                    ))
                  )}
                </td>
                <td style={{ textAlign: 'right', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
                  {p.totalAvailablePairs}
                </td>
                <td style={{ textAlign: 'right' }}>
                  <div style={{ display: 'inline-flex', gap: 6 }}>
                    <Link to={`/products/${p.id}`} className="btn btn-secondary btn-sm" style={{ textDecoration: 'none' }}>
                      Details
                    </Link>
                    {p.qrToken && (
                      <Link to={`/q/${p.qrToken}`} className="btn btn-secondary btn-sm" style={{ textDecoration: 'none' }} title="Open public QR view">
                        <QrCode size={14} />
                      </Link>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
