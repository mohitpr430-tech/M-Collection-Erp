import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
} from '../../components/ui';
import { costingApi } from '../../api/procurement';
import { formatInr, formatDate, formatDateOnly } from '../../lib/format';

/** COST-003 variant average cost + COST-004 cost history (one page, two sections). */
export function VariantCostPage() {
  const { variantId } = useParams();
  const navigate = useNavigate();
  const [historyPage, setHistoryPage] = useState(0);
  const cost = useQuery({ queryKey: ['variant-cost', variantId], queryFn: () => costingApi.variant(variantId!) });
  const history = useQuery({
    queryKey: ['variant-cost-history', variantId, historyPage],
    queryFn: () => costingApi.history(variantId!, historyPage, 10),
  });

  if (cost.isLoading) return <Spinner />;
  if (cost.isError) return <ErrorState message={(cost.error as Error).message} onRetry={() => void cost.refetch()} />;
  const c = cost.data!;

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/costing')}>Costing</button>}
        title="Variant weighted-average cost"
        subtitle="Perpetual moving average — updated by every posted GRN, landed cost and return"
      />
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 12, marginBottom: 16 }}>
        {[
          ['Qty on hand', String(c.qtyOnHand)],
          ['Average cost', formatInr(c.avgCost)],
          ['Inventory value', formatInr(c.totalValue)],
          ['Last updated', c.updatedAt ? formatDate(c.updatedAt) : '—'],
        ].map(([l, v]) => (
          <div key={l} className="card" style={{ padding: '12px 16px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
            <div style={{ fontWeight: 700, fontSize: 'var(--text-lg)' }}>{v}</div>
          </div>
        ))}
      </div>

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 8px' }}>Origin-wise quantities (China / India / Other)</h3>
      {c.originSplit.length === 0 ? <EmptyState title="No purchases recorded for this variant yet" /> : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Origin</th><th className="num">Received (lifetime)</th><th className="num">Returned</th><th>Updated</th></tr></thead>
            <tbody>
              {c.originSplit.map((o) => (
                <tr key={o.origin}>
                  <td><Badge tone={o.origin === 'CHINA' ? 'neutral' : o.origin === 'INDIA' ? 'success' : 'muted'}>{o.origin}</Badge></td>
                  <td className="num">{o.qty_received}</td>
                  <td className="num">{o.qty_returned}</td>
                  <td>{formatDate(o.updated_at)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '16px 0 8px' }}>Cost layers (preserved batch costs)</h3>
      {c.layers.length === 0 ? <EmptyState title="No layers" /> : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>GRN</th><th className="num">Unit cost</th><th className="num">Qty</th><th className="num">Remaining</th><th>Status</th><th>Received</th></tr></thead>
            <tbody>
              {c.layers.map((l) => (
                <tr key={l.id}>
                  <td>{l.grn_id.slice(0, 8)}…</td>
                  <td className="num">{formatInr(l.unit_cost)}</td>
                  <td className="num">{l.qty}</td>
                  <td className="num">{l.qty_remaining}</td>
                  <td><Badge tone={l.status === 'OPEN' ? 'success' : 'muted'}>{l.status}</Badge></td>
                  <td>{formatDate(l.received_at)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '16px 0 8px' }}>Cost history (immutable)</h3>
      {history.isLoading && <Spinner />}
      {history.data && history.data.content.length === 0 && <EmptyState title="No events" />}
      {history.data && history.data.content.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Event</th><th>Document</th><th className="num">Qty before→after</th><th className="num">Cost before→after</th><th className="num">Value Δ</th><th>When</th></tr></thead>
            <tbody>
              {history.data.content.map((h) => (
                <tr key={h.id}>
                  <td><Badge tone={h.eventType === 'GRN_POST' ? 'success' : h.eventType === 'LAND_COST' ? 'warning' : 'danger'}>{h.eventType}</Badge></td>
                  <td>{h.eventNo ?? '—'}</td>
                  <td className="num">{h.qtyBefore} → {h.qtyAfter}</td>
                  <td className="num">{h.costBefore} → {h.costAfter}</td>
                  <td className="num">{formatInr(h.valueDelta)}</td>
                  <td>{formatDate(h.occurredAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={historyPage} size={history.data.size} totalElements={history.data.totalElements} onPage={setHistoryPage} />
        </TableWrap>
      )}
    </div>
  );
}

/** Costing overview: portfolio valuation (real aggregate from the costing service). */
export default function CostingPage() {
  const navigate = useNavigate();
  const valuation = useQuery({ queryKey: ['costing-valuation'], queryFn: () => costingApi.valuation() });
  if (valuation.isLoading) return <Spinner />;
  if (valuation.isError) return <ErrorState message={(valuation.error as Error).message} onRetry={() => void valuation.refetch()} />;
  const v = valuation.data!;
  return (
    <div className="page">
      <PageHeader title="Inventory valuation" subtitle="Weighted-average value of stock on hand, by variant" />
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 12, marginBottom: 16 }}>
        <div className="card" style={{ padding: '12px 16px' }}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>Total valuation</div>
          <div style={{ fontWeight: 700, fontSize: 'var(--text-xl)' }}>{formatInr(v.summary.total_value)}</div>
        </div>
        <div className="card" style={{ padding: '12px 16px' }}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>Variants with stock</div>
          <div style={{ fontWeight: 700, fontSize: 'var(--text-xl)' }}>{v.summary.variants_with_stock}</div>
        </div>
        <div className="card" style={{ padding: '12px 16px' }}>
          <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>Currency</div>
          <div style={{ fontWeight: 700, fontSize: 'var(--text-xl)' }}>{v.summary.currency}</div>
        </div>
      </div>
      {v.rows.length === 0 ? <EmptyState title="No valued stock" description="Post a goods receipt to start valuating inventory." /> : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Product</th><th>SKU</th><th className="num">Qty on hand</th><th className="num">Avg cost</th><th className="num">Total value</th></tr></thead>
            <tbody>
              {v.rows.map((r) => (
                <tr key={r.variant_id} style={{ cursor: 'pointer' }}
                  onClick={() => navigate(`/costing/variants/${r.variant_id}`)}>
                  <td style={{ fontWeight: 600 }}>{r.product_name}</td>
                  <td>{r.sku}</td>
                  <td className="num">{r.qty_on_hand}</td>
                  <td className="num">{formatInr(r.avg_cost)}</td>
                  <td className="num">{formatInr(r.total_value)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}
void formatDateOnly;
