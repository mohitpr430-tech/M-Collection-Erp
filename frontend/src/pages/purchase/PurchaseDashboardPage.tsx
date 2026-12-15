import { useQuery } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { PageHeader, Spinner, ErrorState, Badge, Button, TableWrap } from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { purchaseOrdersApi, requisitionsApi, grnApi, costingApi } from '../../api/procurement';
import { formatInr, formatDateOnly } from '../../lib/format';

/** PUR-001 procurement dashboard — every tile comes from a real API. */
export default function PurchaseDashboardPage() {
  const navigate = useNavigate();
  const { hasPermission } = useAuth();

  const pendingApproval = useQuery({
    queryKey: ['dash-po-approval'],
    queryFn: () => purchaseOrdersApi.list({ status: 'PENDING_APPROVAL', size: 5 }),
  });
  const awaitingReceive = useQuery({
    queryKey: ['dash-po-receive'],
    queryFn: () => purchaseOrdersApi.list({ status: 'SENT_TO_SUPPLIER', size: 5 }),
  });
  const openRequisitions = useQuery({
    queryKey: ['dash-requisitions'],
    queryFn: () => requisitionsApi.list({ status: 'SUBMITTED', size: 5 }),
  });
  const draftGrns = useQuery({
    queryKey: ['dash-grns'],
    queryFn: () => grnApi.list({ status: 'DRAFT', size: 5 }),
  });
  const valuation = useQuery({
    queryKey: ['dash-valuation'],
    queryFn: () => costingApi.valuation(),
  });

  const loading = pendingApproval.isLoading || awaitingReceive.isLoading || openRequisitions.isLoading || draftGrns.isLoading || valuation.isLoading;
  const error = [pendingApproval, awaitingReceive, openRequisitions, draftGrns, valuation].find((q) => q.isError);

  return (
    <div className="page">
      <PageHeader
        title="Procurement"
        subtitle="Suppliers, requisitions, orders, receiving and costs"
        actions={hasPermission('PURCHASE_CREATE') && <Button onClick={() => navigate('/purchase/orders/new')}>+ New purchase order</Button>}
      />
      {loading && <Spinner />}
      {error && <ErrorState message={(error.error as Error).message} />}
      {!loading && !error && (
        <>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 12, marginBottom: 16 }}>
            {[
              ['POs awaiting approval', pendingApproval.data?.totalElements ?? 0, '/purchase/orders?status=PENDING_APPROVAL'],
              ['Orders to receive', awaitingReceive.data?.totalElements ?? 0, '/purchase/orders?status=SENT_TO_SUPPLIER'],
              ['Requisitions to approve', openRequisitions.data?.totalElements ?? 0, '/purchase/requisitions?status=SUBMITTED'],
              ['Draft GRNs', draftGrns.data?.totalElements ?? 0, '/purchase/receiving'],
              ['Stock valuation', formatInr(valuation.data?.summary.total_value ?? 0), '/costing'],
            ].map(([label, value, to]) => (
              <div key={label as string} className="card" style={{ padding: '12px 16px', cursor: 'pointer' }} onClick={() => navigate(to as string)}>
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
                <div style={{ fontWeight: 700, fontSize: 'var(--text-lg)' }}>{value as string | number}</div>
              </div>
            ))}
          </div>

          {[
            { title: 'Awaiting your approval', data: pendingApproval.data?.content, view: hasPermission('PURCHASE_APPROVE') },
            { title: 'To receive from supplier', data: awaitingReceive.data?.content, view: hasPermission('GRN_CREATE') },
          ].map((block) => (
            (block.data?.length ?? 0) > 0 && (
              <section key={block.title} className="card" style={{ padding: 14, marginBottom: 12 }}>
                <div style={{ fontWeight: 600, marginBottom: 8 }}>{block.title}</div>
                <TableWrap>
                  <table className="erp-table">
                    <thead><tr><th>PO</th><th>Supplier</th><th>Expected</th><th className="num">Value</th><th>Status</th></tr></thead>
                    <tbody>
                      {block.data!.map((po) => (
                        <tr key={po.id} onClick={() => navigate(`/purchase/orders/${po.id}`)} style={{ cursor: 'pointer' }}>
                          <td style={{ fontWeight: 600 }}>{po.poNumber}</td>
                          <td>{po.supplierName}</td>
                          <td>{po.expectedDelivery ? formatDateOnly(po.expectedDelivery) : '—'}</td>
                          <td className="num">{formatInr(po.grandTotal)}</td>
                          <td><Badge tone="warning">{po.status.replaceAll('_', ' ')}</Badge></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </TableWrap>
              </section>
            )
          ))}
        </>
      )}
    </div>
  );
}
