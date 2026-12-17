import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import {
  Package, Layers, Shapes, Tags, Users2, FileUp, ArrowUpRight,
  Plus, ShoppingCart, ScanBarcode, ArrowLeftRight, Calculator, BadgeIndianRupee, Sun,
} from 'lucide-react';
import { dashboardApi, type DashboardStats } from '../../api/entities';
import { Spinner, ErrorState, StatusBadge } from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { formatInr } from '../../lib/format';
import { get } from '../../api/client';

/**
 * CORE-001 — GELAX ERP Dashboard (Vault Reference Composition).
 * 100% real backend data; honest zero/empty states.
 */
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
  const totalVariants = data?.variants ?? 0;
  const variantsWithSku = data?.variantsWithSku ?? 0;
  const activePct = totalProducts > 0 ? Math.round((activeProducts / totalProducts) * 100) : 0;
  const skuPct = totalVariants > 0 ? Math.round((variantsWithSku / totalVariants) * 100) : 0;
  const firstName = me?.fullName?.split(' ')[0] ?? 'there';

  const stats: { label: string; value: string; hint: string; icon: React.ReactNode; featured?: boolean; to?: string; tone?: string }[] = [
    { label: 'Total Products', value: String(totalProducts), hint: `${activeProducts} active · ${draftProducts} draft`, icon: <Package size={17} />, featured: true, to: hasPermission('PRODUCT_VIEW') ? '/products' : undefined },
    { label: 'Total Variants', value: String(totalVariants), hint: `${variantsWithSku} with SKU`, icon: <Layers size={17} />, tone: '#B9E600' },
    { label: 'Categories', value: String(data?.categories ?? 0), hint: 'Shoes & clothing tree', icon: <Shapes size={17} />, to: hasPermission('CATEGORY_VIEW') ? '/categories' : undefined, tone: '#16A36A' },
    { label: 'Brands', value: String(data?.brands ?? 0), hint: 'Brand master data', icon: <Tags size={17} />, to: hasPermission('BRAND_VIEW') ? '/brands' : undefined, tone: '#E7A52D' },
    { label: 'Users & Imports', value: `${data?.users ?? 0} / ${data?.importJobsCommitted ?? 0}`, hint: 'Active users · CSV batches', icon: <Users2 size={17} />, to: hasPermission('USER_VIEW') ? '/users' : undefined, tone: '#202124' },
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

  // Real-data bar heights (normalized cleanly against max metric so chart stays honest)
  const chartBars = [
    { label: 'Products', value: totalProducts },
    { label: 'Active', value: activeProducts },
    { label: 'Variants', value: totalVariants },
    { label: 'SKUs', value: variantsWithSku },
    { label: 'Categories', value: data?.categories ?? 0 },
    { label: 'Brands', value: data?.brands ?? 0 },
    { label: 'Imports', value: data?.importJobsCommitted ?? 0 },
  ];
  const maxBar = Math.max(1, ...chartBars.map((b) => b.value));

  return (
    <>
      {/* Vault Greeting Header */}
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 12, marginBottom: 20 }}>
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <Sun size={22} style={{ color: '#E7A52D' }} />
            <h1 style={{ fontSize: 'clamp(1.45rem, 2.2vw, 1.8rem)', fontWeight: 700, color: '#202124' }}>
              Hello {firstName}
            </h1>
          </div>
          <p style={{ color: 'var(--ink-muted)', fontSize: 13.5, marginTop: 4 }}>
            GELAX ERP live operational overview · Powered by Geeta Laxmi Enterprise
          </p>
        </div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          <span style={{
            fontSize: 12, fontWeight: 600, color: '#202124',
            background: '#FFFFFF', border: '1px solid var(--border)',
            borderRadius: 999, padding: '6px 12px',
          }}>
            {currency} · Asia/Kolkata
          </span>
        </div>
      </div>

      {/* Top KPI Row (Vault: 1 Dark Featured Card + Glossy White Cards) */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(195px, 1fr))', gap: 14, marginBottom: 18 }}>
        {stats.map((s) => {
          const isDark = Boolean(s.featured);
          const inner = (
            <div
              className={`card ${s.to ? 'card-interactive' : ''}`}
              style={{
                padding: 18,
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'space-between',
                height: '100%',
                borderRadius: 16,
                background: isDark ? '#202124' : '#FFFFFF',
                borderColor: isDark ? '#202124' : 'var(--border)',
                color: isDark ? '#FFFFFF' : '#202124',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
                <div style={{
                  width: 34, height: 34, borderRadius: '50%',
                  background: isDark ? 'rgba(217, 255, 0, 0.16)' : '#F5F6F3',
                  border: isDark ? '1px solid rgba(217, 255, 0, 0.35)' : '1px solid var(--border)',
                  color: isDark ? '#D9FF00' : '#202124',
                  display: 'grid', placeItems: 'center',
                }}>
                  {s.icon}
                </div>
                {s.to && (
                  <span style={{
                    width: 26, height: 26, borderRadius: '50%',
                    border: isDark ? '1px solid rgba(255,255,255,0.16)' : '1px solid var(--border)',
                    display: 'grid', placeItems: 'center',
                    color: isDark ? '#D9FF00' : 'var(--ink-muted)',
                  }}>
                    <ArrowUpRight size={14} />
                  </span>
                )}
              </div>
              <div>
                <div style={{ fontSize: 12, color: isDark ? '#A8AEA7' : 'var(--ink-muted)', fontWeight: 500 }}>{s.label}</div>
                <div style={{ fontSize: 28, fontWeight: 700, color: isDark ? '#FFFFFF' : '#202124', fontVariantNumeric: 'tabular-nums', margin: '4px 0' }}>{s.value}</div>
                <div style={{ fontSize: 11.5, color: isDark ? '#D9FF00' : 'var(--ink-secondary)' }}>{s.hint}</div>
              </div>
            </div>
          );
          return s.to ? <Link key={s.label} to={s.to} style={{ textDecoration: 'none' }}>{inner}</Link> : <div key={s.label}>{inner}</div>;
        })}
      </div>

      {/* Middle Analytics Row (Vault Chart + Capacity Guide Donut) */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 16, marginBottom: 18 }}>
        <section className="card" aria-label="Master Data Distribution" style={{ borderRadius: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
            <div>
              <h3 style={{ fontSize: 16 }}>Catalogue &amp; Operations Pulse</h3>
              <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>Live record distribution from database</p>
            </div>
            <span style={{
              fontSize: 11, fontWeight: 600, padding: '4px 10px', borderRadius: 999,
              background: 'rgba(217, 255, 0, 0.28)', color: '#202124',
            }}>
              Real Data
            </span>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: `repeat(${chartBars.length}, 1fr)`, gap: 10, alignItems: 'end', height: 132, paddingTop: 12 }}>
            {chartBars.map((b) => {
              const hPct = b.value === 0 ? 6 : Math.max(14, Math.round((b.value / maxBar) * 100));
              return (
                <div key={b.label} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, height: '100%', justifyContent: 'flex-end' }}>
                  <span style={{ fontSize: 11, fontWeight: 700, color: '#202124', fontVariantNumeric: 'tabular-nums' }}>{b.value}</span>
                  <div
                    title={`${b.label}: ${b.value}`}
                    style={{
                      width: '100%',
                      maxWidth: 34,
                      height: `${hPct}%`,
                      borderRadius: '8px 8px 4px 4px',
                      background: b.value > 0
                        ? 'linear-gradient(180deg, #D9FF00 0%, #B9E600 100%)'
                        : '#EFF1EC',
                      border: b.value > 0 ? '1px solid #A6D600' : '1px solid #E7E9E4',
                      transition: 'height 220ms ease',
                    }}
                  />
                  <span style={{ fontSize: 10.5, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>{b.label}</span>
                </div>
              );
            })}
          </div>
        </section>

        <section className="card" aria-label="Capacity & Catalogue Guide" style={{ borderRadius: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
            <div>
              <h3 style={{ fontSize: 16 }}>Catalogue Guide</h3>
              <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>Monitor product &amp; SKU readiness</p>
            </div>
            <StatusBadge status={totalProducts === 0 ? 'DRAFT' : 'ACTIVE'} />
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 24, flexWrap: 'wrap' }}>
            <svg width="116" height="116" viewBox="0 0 116 116" aria-label="Active products percentage">
              <circle cx="58" cy="58" r={r} fill="none" stroke="#EFF1EC" strokeWidth="11" />
              <circle
                cx="58" cy="58" r={r} fill="none"
                stroke="#B9E600" strokeWidth="11" strokeLinecap="round"
                strokeDasharray={circ} strokeDashoffset={dashOffset}
                transform="rotate(-90 58 58)"
              />
              <text x="58" y="55" textAnchor="middle" fill="#202124" fontSize="20" fontWeight="700">{activePct}%</text>
              <text x="58" y="72" textAnchor="middle" fill="#777D78" fontSize="10">Active SKUs</text>
            </svg>

            <div style={{ flex: 1, minWidth: 160, display: 'grid', gap: 9, fontSize: 13 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--ink-secondary)' }}>
                <span>Active Products</span><strong style={{ color: '#16A36A', fontVariantNumeric: 'tabular-nums' }}>{activeProducts}</strong>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--ink-secondary)' }}>
                <span>Draft Products</span><strong style={{ color: '#E7A52D', fontVariantNumeric: 'tabular-nums' }}>{draftProducts}</strong>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--ink-secondary)' }}>
                <span>SKU Coverage</span><strong style={{ color: '#202124', fontVariantNumeric: 'tabular-nums' }}>{skuPct}% ({variantsWithSku})</strong>
              </div>
              {totalProducts === 0 && (
                <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                  No products yet — create your first <Link to="/products/new">product</Link> or import via <Link to="/import-export">CSV</Link>.
                </p>
              )}
            </div>
          </div>
        </section>
      </div>

      {/* Bottom Row: Financial Snapshot + Quick Actions */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 16 }}>
        <section className="card" aria-label="Financial Snapshot" style={{ borderRadius: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
            <div>
              <h3 style={{ fontSize: 16 }}>Financial Overview ({currency})</h3>
              <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>Posted General Ledger balances</p>
            </div>
            {canFinance && <Link to="/finance" style={{ fontSize: 12 }}>Open Finance →</Link>}
          </div>

          {canFinance && finQ.data ? (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              {[
                ['Cash Balance', formatInr(finQ.data.cashBalance ?? 0, currency)],
                ['Bank Balance', formatInr(finQ.data.bankBalance ?? 0, currency)],
                ['Receivables', formatInr(finQ.data.totalReceivables ?? 0, currency)],
                ['Payables', formatInr(finQ.data.totalPayables ?? 0, currency)],
              ].map(([k, v]) => (
                <div key={k} style={{ background: '#F5F6F3', border: '1px solid var(--border)', borderRadius: 10, padding: '10px 12px' }}>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{k}</div>
                  <div style={{ fontSize: 16, fontWeight: 700, color: '#202124', marginTop: 3, fontVariantNumeric: 'tabular-nums' }}>{v}</div>
                </div>
              ))}
            </div>
          ) : (
            <div style={{ color: 'var(--ink-secondary)', fontSize: 13, lineHeight: 1.7 }}>
              <p>Base currency: <strong>{currency}</strong> · Timezone: <strong>Asia/Kolkata</strong></p>
              <p style={{ marginTop: 6 }}>Inventory, warehouse, procurement, POS, wholesale, finance and GST modules are active.</p>
            </div>
          )}
        </section>

        {quickActions.length > 0 && (
          <section className="card" aria-label="Quick Actions" style={{ borderRadius: 16 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
              <div>
                <h3 style={{ fontSize: 16 }}>Quick Actions</h3>
                <p style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>Jump directly to core ERP workflows</p>
              </div>
              <FileUp size={16} style={{ color: 'var(--ink-muted)' }} />
            </div>
            <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
              {quickActions.map((qa) => (
                <Link key={qa.to} to={qa.to} className="btn btn-secondary" style={{ fontSize: 13, padding: '9px 14px', borderRadius: 10 }}>
                  {qa.icon} {qa.label}
                </Link>
              ))}
            </div>
          </section>
        )}
      </div>
    </>
  );
}
