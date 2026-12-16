import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge, Field, Input,
} from '../../components/ui';
import { wholesaleApi } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

const today = () => new Date().toISOString().slice(0, 10);

/** WHO-001 wholesale dashboard/summary + WHO-020 salesperson report + sales/product/collection reports. */
export default function WholesaleDashboardPage() {
  const [from, setFrom] = useState(today());
  const [to, setTo] = useState('');
  const range = `${from}${to ? `&to=${to}` : ''}`;
  const sales = useQuery({ queryKey: ['ws-rep-sales', range], queryFn: () => wholesaleApi.reports.sales(from, to || undefined) });
  const customerSales = useQuery({ queryKey: ['ws-rep-cust', range], queryFn: () => wholesaleApi.reports.customerSales(from, to || undefined) });
  const productSales = useQuery({ queryKey: ['ws-rep-prod', range], queryFn: () => wholesaleApi.reports.productSales(from, to || undefined) });
  const salespersons = useQuery({ queryKey: ['ws-rep-sp', range], queryFn: () => wholesaleApi.reports.salespersons(from, to || undefined) });
  const exposure = useQuery({ queryKey: ['ws-rep-exposure'], queryFn: () => wholesaleApi.reports.creditExposure() });
  const fulfillment = useQuery({ queryKey: ['ws-rep-ff'], queryFn: () => wholesaleApi.reports.fulfillment() });

  return (
    <div className="page">
      <PageHeader title="Wholesale dashboard" subtitle="Real posted documents only — invoiced sales, confirmed orders and verified collections are distinct figures" />
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap', marginBottom: 12 }}>
        <Field label="From"><Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></Field>
        <Field label="To"><Input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></Field>
      </div>

      {sales.isLoading && <Spinner />}
      {sales.isError && <ErrorState message={(sales.error as Error).message} />}
      {sales.data && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 10, marginBottom: 16 }}>
          {[['Invoices', sales.data.invoices], ['Gross', formatInr(sales.data.gross_sales)],
            ['Discounts', formatInr(sales.data.discounts)], ['Tax', formatInr(sales.data.tax)],
            ['Net invoiced', formatInr(sales.data.net_sales)],
            ['Orders confirmed', sales.data.orders_confirmed], ['Order value', formatInr(sales.data.orders_value)],
            ['Verified collections', formatInr(sales.data.verified_collections)],
            ['Pending collections', formatInr(sales.data.pending_collections)]].map(([l, v]) => (
            <div key={l as string} className="card" style={{ padding: '10px 14px' }}>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
              <div style={{ fontWeight: 700 }}>{v as string | number}</div>
            </div>
          ))}
        </div>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '14px 0 8px' }}>Salesperson performance (orders + quotation conversion + assigned customers)</h3>
      {salespersons.isLoading && <Spinner />}
      {(salespersons.data?.length ?? 0) === 0 && !salespersons.isLoading && !salespersons.isError && <EmptyState title="No salesperson activity in range" />}
      {(salespersons.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Salesperson</th><th className="num">Orders</th><th className="num">Order value</th><th className="num">Quotes converted</th><th className="num">Quotes open</th><th className="num">Customers</th></tr></thead>
            <tbody>
              {salespersons.data!.map((r) => (
                <tr key={r.salesperson}>
                  <td style={{ fontWeight: 600 }}>{r.salesperson}</td>
                  <td className="num">{r.orders}</td>
                  <td className="num">{formatInr(r.order_value)}</td>
                  <td className="num">{r.quotations_converted}</td>
                  <td className="num">{r.quotations_open}</td>
                  <td className="num">{r.customers_assigned}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '18px 0 8px' }}>Customer-wise sales (invoiced)</h3>
      {(customerSales.data?.length ?? 0) === 0 && !customerSales.isLoading && !customerSales.isError && <EmptyState title="No invoiced sales in range" />}
      {(customerSales.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Customer</th><th className="num">Invoices</th><th className="num">Sales value</th><th className="num">Outstanding</th></tr></thead>
            <tbody>
              {customerSales.data!.map((r) => (
                <tr key={r.code}>
                  <td>{r.business_name} ({r.code})</td>
                  <td className="num">{r.invoices}</td>
                  <td className="num">{formatInr(r.sales_value)}</td>
                  <td className="num">{formatInr(r.outstanding)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '18px 0 8px' }}>Product-wise wholesale sales</h3>
      {(productSales.data?.length ?? 0) === 0 && !productSales.isLoading && !productSales.isError && <EmptyState title="No invoiced sales in range" />}
      {(productSales.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>SKU</th><th>Product</th><th>Category</th><th className="num">Qty</th><th className="num">Value</th></tr></thead>
            <tbody>
              {productSales.data!.map((r) => (
                <tr key={r.sku}>
                  <td style={{ fontWeight: 600 }}>{r.sku}</td>
                  <td>{r.product_name}</td>
                  <td>{r.category_name ?? '—'}</td>
                  <td className="num">{r.qty_invoiced}</td>
                  <td className="num">{formatInr(r.sales_value)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '18px 0 8px' }}>Credit exposure</h3>
      {(exposure.data?.length ?? 0) === 0 && !exposure.isLoading && !exposure.isError && <EmptyState title="No credit exposure" />}
      {(exposure.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Customer</th><th>Limit</th><th>Credit status</th><th className="num">Invoice outstanding</th><th className="num">Committed orders</th><th className="num">Total exposure</th><th className="num">Available</th></tr></thead>
            <tbody>
              {exposure.data!.map((r) => (
                <tr key={r.code}>
                  <td>{r.business_name} ({r.code})</td>
                  <td className="num">{formatInr(r.credit_limit)}</td>
                  <td><Badge tone={r.credit_status === 'ACTIVE' ? 'success' : 'warning'}>{r.credit_status}</Badge></td>
                  <td className="num">{formatInr(r.invoice_outstanding)}</td>
                  <td className="num">{formatInr(r.committed_orders)}</td>
                  <td className="num">{formatInr(r.total_exposure)}</td>
                  <td className="num">{formatInr(r.available_credit)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '18px 0 8px' }}>Order fulfillment progress</h3>
      {(fulfillment.data?.length ?? 0) === 0 && !fulfillment.isLoading && !fulfillment.isError && <EmptyState title="No orders yet" />}
      {(fulfillment.data?.length ?? 0) > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Order</th><th>Customer</th><th>Status</th><th className="num">Ordered</th><th className="num">Fulfilled</th><th className="num">Invoiced</th><th className="num">Value</th></tr></thead>
            <tbody>
              {fulfillment.data!.map((r) => (
                <tr key={r.order_no}>
                  <td style={{ fontWeight: 600 }}>{r.order_no}</td>
                  <td>{r.business_name}</td>
                  <td><Badge tone="muted">{r.status.replaceAll('_', ' ')}</Badge></td>
                  <td className="num">{r.ordered_qty}</td>
                  <td className="num">{r.fulfilled_qty}</td>
                  <td className="num">{r.invoiced_qty}</td>
                  <td className="num">{formatInr(r.grand_total)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}
