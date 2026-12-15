import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Package, Layers, Shapes, Tags, Users2, FileUp } from 'lucide-react';
import { dashboardApi, type DashboardStats } from '../../api/entities';
import { PageHeader, Spinner, ErrorState, StatusBadge } from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { formatInr } from '../../lib/format';

/** CORE-001 — Business Dashboard. Real backend data only; honest empty states. */
export function DashboardPage() {
  const { me, hasPermission } = useAuth();
  const { data, isLoading, isError, error, refetch } = useQuery<DashboardStats>({
    queryKey: ['dashboard'],
    queryFn: dashboardApi.stats,
  });

  if (isLoading) return <Spinner label="Loading dashboard" />;
  if (isError) return <ErrorState message={error instanceof Error ? error.message : 'Failed to load'} onRetry={() => void refetch()} />;

  const currency = data?.currency ?? 'INR';
  const stats: { label: string; value: string; hint: string; icon: React.ReactNode; to?: string }[] = [
    { label: 'Products', value: String(data?.products ?? 0), hint: `${data?.productsActive ?? 0} active · ${data?.productsDraft ?? 0} draft`, icon: <Package size={18} />, to: hasPermission('PRODUCT_VIEW') ? '/products' : undefined },
    { label: 'Variants', value: String(data?.variants ?? 0), hint: `${data?.variantsWithSku ?? 0} with SKU`, icon: <Layers size={18} /> },
    { label: 'Categories', value: String(data?.categories ?? 0), hint: 'shoes & clothing tree', icon: <Shapes size={18} />, to: hasPermission('CATEGORY_VIEW') ? '/categories' : undefined },
    { label: 'Brands', value: String(data?.brands ?? 0), hint: 'brand master data', icon: <Tags size={18} />, to: hasPermission('BRAND_VIEW') ? '/brands' : undefined },
    { label: 'Users', value: String(data?.users ?? 0), hint: 'accounts with access', icon: <Users2 size={18} />, to: hasPermission('USER_VIEW') ? '/users' : undefined },
    { label: 'Imports committed', value: String(data?.importJobsCommitted ?? 0), hint: 'CSV batches applied', icon: <FileUp size={18} />, to: hasPermission('IMPORT_JOB_VIEW') ? '/import-export' : undefined },
  ];

  const catalogEmpty = (data?.products ?? 0) === 0;

  return (
    <>
      <PageHeader
        title="Dashboard"
        subtitle={`Welcome back, ${me?.fullName?.split(' ')[0] ?? 'there'} — here's your Phase 1 foundation status.`}
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 14, marginBottom: 20 }}>
        {stats.map((s) => {
          const inner = (
            <div className="card" style={{ padding: 16, display: 'flex', gap: 12, alignItems: 'flex-start', height: '100%' }}>
              <div style={{ width: 34, height: 34, borderRadius: 'var(--radius-md)', background: 'var(--blue-soft)', color: 'var(--blue)', display: 'grid', placeItems: 'center', flexShrink: 0 }}>
                {s.icon}
              </div>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>{s.label}</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: 'var(--navy)', fontVariantNumeric: 'tabular-nums' }}>{s.value}</div>
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{s.hint}</div>
              </div>
            </div>
          );
          return s.to ? <Link key={s.label} to={s.to} style={{ textDecoration: 'none' }}>{inner}</Link> : <div key={s.label}>{inner}</div>;
        })}
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 14 }}>
        <section className="card" aria-label="Catalogue readiness">
          <h3 style={{ color: 'var(--navy)', marginBottom: 10 }}>Catalogue readiness</h3>
          {catalogEmpty ? (
            <div style={{ color: 'var(--ink-secondary)', lineHeight: 1.7 }}>
              <p><StatusBadge status="DRAFT" /> No products yet — this is a genuine zero, not sample data.</p>
              <p style={{ marginTop: 8 }}>To start building the catalogue:</p>
              <ol style={{ margin: '8px 0 0 18px', padding: 0 }}>
                {hasPermission('CATEGORY_VIEW') && <li>Review the <Link to="/categories">category tree</Link> and <Link to="/brands">brands</Link>.</li>}
                {hasPermission('PRODUCT_CREATE') && <li>Create your first <Link to="/products/new">product</Link> (shoes or clothing).</li>}
                {hasPermission('VARIANT_CREATE') && <li>Add size/colour variants, then generate SKUs and barcodes.</li>}
                {hasPermission('PRODUCT_IMPORT') && <li>Or bulk-load via <Link to="/import-export">CSV import</Link>.</li>}
              </ol>
            </div>
          ) : (
            <div style={{ color: 'var(--ink-secondary)', lineHeight: 1.7 }}>
              <p>{data?.products} products · {data?.variants} variants · {data?.variantsWithSku} variants with SKU.</p>
              <p style={{ marginTop: 8 }}>
                Stock value will be reported once Phase 2 (inventory) is live; the current
                foundation carries price and cost metadata only.
              </p>
            </div>
          )}
        </section>

        <section className="card" aria-label="Phase roadmap">
          <h3 style={{ color: 'var(--navy)', marginBottom: 10 }}>What comes next</h3>
          <ul style={{ margin: 0, paddingLeft: 18, color: 'var(--ink-secondary)', lineHeight: 1.9 }}>
            <li><strong>Phase 2</strong> — warehouses, racks, live stock and availability (QR lookup shows location).</li>
            <li><strong>Phase 3</strong> — purchases and suppliers; moving weighted-average cost postings begin.</li>
            <li><strong>Phase 4+</strong> — POS billing, wholesale credit, GST, accounting and analytics.</li>
          </ul>
          <p style={{ marginTop: 10, fontSize: 'var(--text-sm)', color: 'var(--ink-muted)' }}>
            Default currency {formatInr(0, currency).replace('0.00', '')} · Timezone Asia/Kolkata · Single legal entity.
          </p>
        </section>
      </div>
    </>
  );
}
