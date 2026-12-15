import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge, Field, Input, Button,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { reportApi } from '../../api/pos';
import { formatInr } from '../../lib/format';

const today = () => new Date().toISOString().slice(0, 10);

/** POS-013 daily report + POS-014 product report + POS-015 cashier report. */
export default function ReportsPage() {
  const { hasPermission } = useAuth();
  const [tab, setTab] = useState<'daily' | 'products' | 'cashiers'>('daily');
  const [from, setFrom] = useState(today());
  const [to, setTo] = useState('');

  const daily = useQuery({
    queryKey: ['pos-report-daily', from, to],
    queryFn: () => reportApi.daily(from, to || undefined),
    enabled: tab === 'daily' && hasPermission('POS_VIEW_SALES_REPORT'),
  });
  const products = useQuery({
    queryKey: ['pos-report-products', from, to],
    queryFn: () => reportApi.products(from, to || undefined),
    enabled: tab === 'products' && hasPermission('POS_VIEW_SALES_REPORT'),
  });
  const cashiers = useQuery({
    queryKey: ['pos-report-cashiers', from, to],
    queryFn: () => reportApi.cashiers(from, to || undefined),
    enabled: tab === 'cashiers' && hasPermission('POS_VIEW_CASHIER_REPORT'),
  });

  return (
    <div className="page">
      <PageHeader title="Sales reports" subtitle="Every figure aggregates real posted transactions — no estimates" />
      <div className="card" style={{ display: 'flex', gap: 10, alignItems: 'flex-end', flexWrap: 'wrap', marginBottom: 12 }}>
        <Field label="From" required><Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></Field>
        <Field label="To"><Input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></Field>
        <div style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--border)' }}>
          {(['daily', 'products', 'cashiers'] as const).map((t) => (
            <button key={t} onClick={() => setTab(t)} style={{
              padding: '8px 14px', border: 'none', background: 'transparent', cursor: 'pointer',
              borderBottom: tab === t ? '2px solid var(--blue)' : '2px solid transparent',
              fontWeight: tab === t ? 600 : 400,
              color: tab === t ? 'var(--blue)' : 'var(--ink-secondary)',
              textTransform: 'capitalize',
            }}>{t}</button>
          ))}
        </div>
      </div>

      {tab === 'daily' && (
        !hasPermission('POS_VIEW_SALES_REPORT') ? <ErrorState message="POS_VIEW_SALES_REPORT required" /> :
        daily.isLoading ? <Spinner /> : daily.isError ? <ErrorState message={(daily.error as Error).message} /> : (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12, marginBottom: 14 }}>
              {[
                ['Invoices', daily.data?.invoices],
                ['Gross sales', formatInr(daily.data?.gross_sales ?? 0)],
                ['Discounts', formatInr(daily.data?.discounts ?? 0)],
                ['Tax', formatInr(daily.data?.tax ?? 0)],
                ['Net sales', formatInr(daily.data?.net_sales ?? 0)],
                ['Collected', formatInr(daily.data?.collected ?? 0)],
                ['Outstanding', formatInr(daily.data?.outstanding ?? 0)],
                ['Refunds', formatInr(daily.data?.refunds ?? 0)],
                ['Cancelled', daily.data?.cancelled_invoices],
              ].map(([l, v]) => (
                <div key={l as string} className="card" style={{ padding: '10px 14px' }}>
                  <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
                  <div style={{ fontWeight: 700 }}>{v as string | number}</div>
                </div>
              ))}
            </div>
            <div className="card" style={{ padding: 14 }}>
              <b style={{ fontSize: 'var(--text-sm)' }}>Collections by method (verified payments)</b>
              <div style={{ display: 'flex', gap: 16, marginTop: 8 }}>
                <Badge tone="success">Cash {formatInr(daily.data?.cash_collection ?? 0)}</Badge>
                <Badge tone="neutral">UPI {formatInr(daily.data?.upi_collection ?? 0)}</Badge>
                <Badge tone="muted">Card {formatInr(daily.data?.card_collection ?? 0)}</Badge>
              </div>
            </div>
          </>
        )
      )}

      {tab === 'products' && (
        !hasPermission('POS_VIEW_SALES_REPORT') ? <ErrorState message="POS_VIEW_SALES_REPORT required" /> :
        products.isLoading ? <Spinner /> : products.isError ? <ErrorState message={(products.error as Error).message} /> :
        (products.data?.length ?? 0) === 0 ? <EmptyState title="No sales in range" /> : (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>SKU</th><th>Product</th><th>Size</th><th>Colour</th><th className="num">Sold</th><th className="num">Sales value</th><th className="num">Returns</th><th className="num">Net qty</th></tr></thead>
              <tbody>
                {products.data!.map((r) => (
                  <tr key={r.sku}>
                    <td style={{ fontWeight: 600 }}>{r.sku}</td>
                    <td>{r.product_name}</td>
                    <td>{r.size_value ?? '—'}</td>
                    <td>{r.color_name ?? '—'}</td>
                    <td className="num">{r.qty_sold}</td>
                    <td className="num">{formatInr(r.sales_value)}</td>
                    <td className="num">{r.qty_returned}</td>
                    <td className="num">{r.net_qty}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        )
      )}

      {tab === 'cashiers' && (
        !hasPermission('POS_VIEW_CASHIER_REPORT') ? <ErrorState message="POS_VIEW_CASHIER_REPORT required" /> :
        cashiers.isLoading ? <Spinner /> : cashiers.isError ? <ErrorState message={(cashiers.error as Error).message} /> :
        (cashiers.data?.length ?? 0) === 0 ? <EmptyState title="No sales in range" /> : (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Cashier</th><th className="num">Invoices</th><th className="num">Sales value</th><th className="num">Discounts</th><th className="num">Collected</th><th className="num">Cash</th><th className="num">UPI</th><th className="num">Card</th><th className="num">Refunds</th></tr></thead>
              <tbody>
                {cashiers.data!.map((r) => (
                  <tr key={r.cashier}>
                    <td style={{ fontWeight: 600 }}>{r.cashier}</td>
                    <td className="num">{r.invoices}</td>
                    <td className="num">{formatInr(r.sales_value)}</td>
                    <td className="num">{formatInr(r.discounts)}</td>
                    <td className="num">{formatInr(r.collected)}</td>
                    <td className="num">{formatInr(r.cash)}</td>
                    <td className="num">{formatInr(r.upi)}</td>
                    <td className="num">{formatInr(r.card)}</td>
                    <td className="num">{formatInr(r.refunds)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        )
      )}
    </div>
  );
}
