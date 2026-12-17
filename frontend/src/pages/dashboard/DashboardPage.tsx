import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import {
  Package, Layers, Shapes, Tags, Users2, FileUp,
  Plus, ShoppingCart, ScanBarcode, ArrowLeftRight, Calculator, BadgeIndianRupee,
} from 'lucide-react';
import { dashboardApi, type DashboardStats } from '../../api/entities';
import { PageHeader, Spinner, ErrorState, StatusBadge } from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { formatInr } from '../../lib/format';
import { get } from '../../api/client';

/** CORE-001 — Enterprise Black Glassmorphism Dashboard (Real backend data only). */
export function DashboardPage() {
  const { me, hasPermission } = useAuth();
  const { data, isLoading, isError, error, refetch } = useQuery<DashboardStats>({
    queryKey: ['dashboard'],
    queryFn: dashboardApi.stats,
  });

  const canFinance = hasPermission('ACCOUNTING_VIEW');
  const finQ = useQuery<Record<string, any>>({
    queryKey: ['dashboard-finance'],
    queryFn: () => get<Record<string, any>>('/accounting/dashboard'),
    enabled: canFinance,
    retry: false,
  });

  if (isLoading) return <Spinner label="Loading dashboard" />;
  if (isError) return <ErrorState message={error instanceof Error ? error.message : 'Failed to load'} onRetry={() => void refetch()} />;

  const currency = data?.currency ?? 'INR';
  const totalProducts = data?.products ?? 0;
  const activeProducts = data?.productsActive ?? 0;
  const draftProducts = data?.productsDraft ?? 0;
  const activePct = totalProducts > 0 ? Math.round((activeProducts / totalProducts) * 100) : 0;

  const stats: { label: string; value: string; hint: string; icon: React.ReactNode; accent: string; to?: string }[] = [
    { label: 'Total Products', value: String(totalProducts), hint: `${activeProducts} active · ${draftProducts} draft`, icon: <Package size={18} />, accent: '#238BFF', to: hasPermission('PRODUCT_VIEW') ? '/products' : undefined },
    { label: 'Total Variants', value: String(data?.variants ?? 0), hint: `${data?.variantsWithSku ?? 0} with SKU`, icon: <Layers size={18} />, accent: '#38BDF8' },
    { label: 'Categories', value: String(data?.categories ?? 0), hint: 'Shoes & clothing tree', icon: <Shapes size={18} />, accent: '#10B981', to: hasPermission('CATEGORY_VIEW') ? '/categories' : undefined },
    { label: 'Brands', value: String(data?.brands ?? 0), hint: 'Brand master data', icon: <Tags size={18} />, accent: '#A855F7', to: hasPermission('BRAND_VIEW') ? '/brands' : undefined },
    { label: 'Users', value: String(data?.users ?? 0), hint: 'Accounts with access', icon: <Users2 size={18} />, accent: '#F59E0B', to: hasPermission('USER_VIEW') ? '/users' : undefined },
    { label: 'Imports Committed', value: String(data?.importJobsCommitted ?? 0), hint: 'CSV batches applied', icon: <FileUp size={18} />, accent: '#38BDF8', to: hasPermission('IMPORT_JOB_VIEW') ? '/import-export' : undefined },
  ];

  const quickActions = [
    hasPermission('PRODUCT_CREATE') && { to: '/products/new', label: 'Add Product', icon: <Plus size={15} /> },
    hasPermission('PURCHASE_CREATE') && { to: '/purchase/orders', label: 'Purchase Order', icon: <ShoppingCart size={15} /> },
    hasPermission('POS_ACCESS') && { to: '/pos', label: 'POS Billing', icon: <ScanBarcode size={15} /> },
    hasPermission('INVENTORY_MOVEMENT_CREATE') && { to: '/inventory/transfers', label: 'Stock Transfer', icon: <ArrowLeftRight size={15} /> },
    hasPermission('ACCOUNTING_VIEW') && { to: '/finance', label: 'Finance & GL', icon: <Calculator size={15} /> },
    hasPermission('GST_VIEW') && { to: '/gst', label: 'GST Compliance', icon: <BadgeIndianRupee size={15} /> },
  ].filter(Boolean) as { to: string; label: string; icon: React.ReactNode }[];

  const r = 46;
  const circ = 2 * Math.PI * r;
  const dashOffset = circ - (activePct / 100) * circ;

  return (
    <>
      <PageHeader
        title="Dashboard"
        subtitle={`Welcome back, ${me?.fullName ?? 'Administrator'} — M COLLECTION ERP live overview.`}
      />

      {/* KPI Cards */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: 14, marginBottom: 18 }}>
        {stats.map((s) => {
          const inner = (
            <div className={`card ${s.to ? 'card-interactive' : ''}`} style={{ padding: 18, display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', height: '100%' }}>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 11, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.07em', fontWeight: 600 }}>{s.label}</div>
                <div style={{ fontSize: 28, fontWeight: 700, color: '#F8FAFC', fontVariantNumeric: 'tabular-nums', margin: '6px 0 4px' }}>{s.value}</div>
                <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>{s.hint}</div>
              </div>
              <div style={{
                width: 38, height: 38, borderRadius: 10,
                background: `${s.accent}22`, border: `1px solid ${s.accent}44`,
                color: s.accent, display: 'grid', placeItems: 'center', flexShrink: 0,
              }}>
                {s.icon}
              </div>
            </div>
          );
          return s.to ? <Link key={s.label} to={s.to} style={{ textDecoration: 'none' }}>{inner}</Link> : <div key={s.label}>{inner}</div>;
        })}
      </div>

      {/* Analytics Row: Catalog Health Donut + Real-Time Finance Snapshot */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 16, marginBottom: 18 }}>
        <section className="card" aria-label="Catalogue Overview">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
            <h3 style={{ fontSize: 16 }}>Catalogue Overview</h3>
            <StatusBadge status={totalProducts === 0 ? 'DRAFT' : 'ACTIVE'} />
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 24, flexWrap: 'wrap' }}>
            <svg width="116" height="116" viewBox="0 0 116 116" aria-label="Active products percentage">
              <circle cx="58" cy="58" r={r} fill="none" stroke="rgba(148,163,184,0.14)" strokeWidth="10" />
              <circle
                cx="58" cy="58" r={r} fill="none"
                stroke="#10B981" strokeWidth="10" strokeLinecap="round"
                strokeDasharray={circ} strokeDashoffset={dashOffset}
                transform="rotate(-90 58 58)"
              />
              <text x="58" y="55" textAnchor="middle" fill="#F8FAFC" fontSize="20" fontWeight="700">{activePct}%</text>
              <text x="58" y="72" textAnchor="middle" fill="#718096" fontSize="10">Active SKUs</text>
            </svg>

            <div style={{ flex: 1, minWidth: 160, display: 'grid', gap: 8, fontSize: 13 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: '#A8B7C8' }}>
                <span>Active Products</span><strong style={{ color: '#10B981', fontVariantNumeric: 'tabular-nums' }}>{activeProducts}</strong>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: '#A8B7C8' }}>
                <span>Draft Products</span><strong style={{ color: '#F59E0B', fontVariantNumeric: 'tabular-nums' }}>{draftProducts}</strong>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: '#A8B7C8' }}>
                <span>Variants with SKU</span><strong style={{ color: '#38BDF8', fontVariantNumeric: 'tabular-nums' }}>{data?.variantsWithSku ?? 0}</strong>
              </div>
              {totalProducts === 0 && (
                <p style={{ fontSize: 12, color: '#718096', marginTop: 4 }}>
                  Genuine zero — create your first <Link to="/products/new">product</Link> or import via <Link to="/import-export">CSV</Link>.
                </p>
              )}
            </div>
          </div>
        </section>

        <section className="card" aria-label="Financial Snapshot">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
            <h3 style={{ fontSize: 16 }}>Financial Snapshot ({currency})</h3>
            {canFinance && <Link to="/finance" style={{ fontSize: 12 }}>Open Finance →</Link>}
          </div>

          {canFinance && finQ.data ? (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              {[
                ['Cash Balance', formatInr(finQ.data.cashBalance ?? 0, currency)],
                ['Bank Balance', formatInr(finQ.data.bankBalance ?? 0, currency)],
                ['Receivables', formatInr(finQ.data.totalReceivables ?? 0, currency)],
                ['Payables', formatInr(finQ.data.totalPayables ?? 0, currency)],
              ].map(([k, v]) => (
                <div key={k} style={{ background: 'rgba(9, 13, 20, 0.72)', border: '1px solid var(--border)', borderRadius: 8, padding: '10px 12px' }}>
                  <div style={{ fontSize: 11, color: '#718096' }}>{k}</div>
                  <div style={{ fontSize: 16, fontWeight: 700, color: '#F8FAFC', marginTop: 3, fontVariantNumeric: 'tabular-nums' }}>{v}</div>
                </div>
              ))}
            </div>
          ) : (
            <div style={{ color: 'var(--ink-secondary)', fontSize: 13, lineHeight: 1.7 }}>
              <p>Currency: <strong>{currency}</strong> · Timezone: <strong>Asia/Kolkata</strong></p>
              <p style={{ marginTop: 6 }}>All inventory, procurement, POS, wholesale, finance and GST modules are active.</p>
            </div>
          )}
        </section>
      </div>

      {/* Quick Actions */}
      {quickActions.length > 0 && (
        <section className="card" aria-label="Quick Actions" style={{ padding: 16 }}>
          <div style={{ fontSize: 12, fontWeight: 600, color: '#718096', textTransform: 'uppercase', letterSpacing: '0.07em', marginBottom: 12 }}>
            Quick Actions
          </div>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
            {quickActions.map((qa) => (
              <Link key={qa.to} to={qa.to} className="btn btn-secondary" style={{ fontSize: 13, padding: '8px 14px' }}>
                {qa.icon} {qa.label}
              </Link>
            ))}
          </div>
        </section>
      )}
    </>
  );
}
