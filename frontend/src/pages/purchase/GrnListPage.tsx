import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { grnApi, type GrnView } from '../../api/procurement';
import { formatDateOnly } from '../../lib/format';

/** GRN-001 receiving dashboard + GRN-006 history. */
export default function GrnListPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const [status, setStatus] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);

  const grns = useQuery({
    queryKey: ['grns', status, q, page],
    queryFn: () => grnApi.list({ status, q, page, size: 15 }),
  });
  const rows = grns.data?.content ?? [];

  return (
    <div className="page">
      <PageHeader
        title="Goods receiving"
        subtitle="GRNs are the only documents that add purchased stock — posting updates ledger + cost"
        actions={hasPermission('GRN_CREATE') && <Button onClick={() => navigate('/purchase/receiving/new')}>+ Receive goods</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Search"><Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="GRN number / challan…" /></Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            <option value="DRAFT">Draft</option>
            <option value="POSTED">Posted</option>
            <option value="CANCELLED">Cancelled</option>
          </Select>
        </Field>
      </div>
      {grns.isLoading && <Spinner />}
      {grns.isError && <ErrorState message={(grns.error as Error).message} onRetry={() => void grns.refetch()} />}
      {rows.length === 0 && !grns.isLoading && !grns.isError && (
        <EmptyState title="No goods receipts" description="Receive goods against an approved purchase order."
          action={hasPermission('GRN_CREATE') && <Button onClick={() => navigate('/purchase/receiving/new')}>+ Receive goods</Button>} />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>GRN</th><th>PO</th><th>Supplier</th><th>Receipt date</th><th className="num">Received qty</th><th>Transport ref</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((g) => (
                <tr key={g.id} onClick={() => navigate(`/purchase/receiving/${g.id}`)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{g.grnNumber}</td>
                  <td>{g.poNumber}</td>
                  <td>{g.supplierName}</td>
                  <td>{formatDateOnly(g.receiptDate)}</td>
                  <td className="num">{g.totalReceivedQty}</td>
                  <td>{g.transportRef ?? '—'}</td>
                  <td><Badge tone={g.status === 'POSTED' ? 'success' : g.status === 'DRAFT' ? 'warning' : 'muted'}>{g.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={grns.data?.size ?? 15} totalElements={grns.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </div>
  );
}

export type { GrnView };
