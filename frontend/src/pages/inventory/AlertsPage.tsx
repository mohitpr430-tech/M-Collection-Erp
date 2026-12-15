import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Spinner, ErrorState, EmptyState, Input, Button, toast } from '../../components/ui';
import { inventoryApi } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** INV-013 — Low Stock Alerts + threshold editing (reorder foundation; POs are Phase 3). */
export function AlertsPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const alerts = useQuery({ queryKey: ['inv-alerts'], queryFn: inventoryApi.alerts });

  const setThreshold = useMutation({
    mutationFn: (args: { variantId: string; minQty: string; reorderQty: string }) =>
      inventoryApi.setThresholds(args.variantId, { minQty: args.minQty, reorderQty: args.reorderQty }),
    onSuccess: () => {
      toast('success', 'Thresholds updated');
      void queryClient.invalidateQueries({ queryKey: ['inv-alerts'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (alerts.isLoading) return <Spinner />;
  if (alerts.isError) return <ErrorState message={String(alerts.error)} onRetry={() => void alerts.refetch()} />;

  return (
    <>
      <PageHeader
        breadcrumb="Warehouse & Inventory / Alerts"
        title="Low Stock Alerts"
        subtitle="Configurable per-variant thresholds — LOW_STOCK, REORDER_REQUIRED and OUT_OF_STOCK classification"
      />
      {(alerts.data ?? []).length === 0 ? (
        <div className="card"><EmptyState
          title="No alerts"
          description="Set minimum / reorder thresholds on your key variants — rows appear here as soon as available stock falls below them."
        /></div>
      ) : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Product</th><th>SKU</th><th>Size</th><th>Available</th><th>Min</th><th>Reorder</th><th>Alert</th><th>Edit</th></tr></thead>
            <tbody>
              {alerts.data!.map((a) => (
                <tr key={a.variant_id}>
                  <td style={{ fontWeight: 600 }}>{a.product_name}</td>
                  <td>{a.sku}</td>
                  <td>{a.size_value ?? '—'}</td>
                  <td style={{ fontWeight: 600, color: Number(a.available_qty) <= 0 ? 'var(--danger)' : 'var(--warning)' }}>{a.available_qty}</td>
                  <td>{a.min_qty}</td>
                  <td>{a.reorder_qty}</td>
                  <td style={{ color: 'var(--warning)', fontWeight: 600 }}>{a.alert}</td>
                  <td>
                    {hasPermission('INVENTORY_THRESHOLD_EDIT') && (
                      <ThresholdEditor variantId={a.variant_id} min={a.min_qty} reorder={a.reorder_qty} onSave={setThreshold.mutate} />
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </>
  );
}

function ThresholdEditor({ variantId, min, reorder, onSave }: {
  variantId: string; min: string; reorder: string;
  onSave: (args: { variantId: string; minQty: string; reorderQty: string }) => void;
}) {
  const [minQty, setMinQty] = useState(min);
  const [reorderQty, setReorderQty] = useState(reorder);
  return (
    <div style={{ display: 'flex', gap: 4, alignItems: 'center' }}>
      <Input aria-label="Minimum quantity" value={minQty} onChange={(e) => setMinQty(e.target.value)} style={{ width: 64 }} />
      <Input aria-label="Reorder quantity" value={reorderQty} onChange={(e) => setReorderQty(e.target.value)} style={{ width: 64 }} />
      <Button small onClick={() => onSave({ variantId, minQty, reorderQty })}>save</Button>
    </div>
  );
}
