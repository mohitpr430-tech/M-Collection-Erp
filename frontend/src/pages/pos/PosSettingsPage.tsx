import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { posApi, type SettingsView } from '../../api/pos';
import { procurementLookups } from '../../api/procurement';
import { formatInr } from '../../lib/format';

/** POS-016 POS settings (GST foundation, discount limits, variance limit) + terminals. */
export default function PosSettingsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const canManage = hasPermission('POS_MANAGE_SETTINGS');
  const settings = useQuery({ queryKey: ['pos-settings'], queryFn: posApi.settings });
  const terminals = useQuery({ queryKey: ['pos-terminals'], queryFn: posApi.terminals });
  const [f, setF] = useState<Partial<SettingsView> | null>(null);
  const [creatingTerminal, setCreatingTerminal] = useState(false);

  useEffect(() => { if (settings.data && !f) setF(settings.data); }, [settings.data, f]);

  const save = useMutation({
    mutationFn: () => posApi.updateSettings({
      gstEnabled: f!.gstEnabled, pricesTaxInclusive: f!.pricesTaxInclusive,
      defaultGstRatePercent: f!.defaultGstRatePercent, sellerState: f!.sellerState,
      cashierDiscountPercentLimit: f!.cashierDiscountPercentLimit,
      shiftVarianceApprovalLimit: f!.shiftVarianceApprovalLimit,
      returnPolicyText: f!.returnPolicyText, invoiceFooter: f!.invoiceFooter,
    }),
    onSuccess: () => { toast('success', 'POS settings saved'); void qc.invalidateQueries({ queryKey: ['pos-settings'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Save failed'),
  });

  if (settings.isLoading) return <Spinner />;
  if (settings.isError) return <ErrorState message={(settings.error as Error).message} />;
  const s = f ?? settings.data!;

  return (
    <div className="page">
      <PageHeader
        title="POS settings"
        subtitle="Tax foundation (Phase 8 will extend), discount and variance limits, invoice text"
        actions={canManage && <Button onClick={() => save.mutate()} disabled={save.isPending}>Save settings</Button>}
      />
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 12 }}>
        <section className="card" style={{ padding: 14, display: 'grid', gap: 10 }}>
          <b style={{ fontSize: 'var(--text-sm)' }}>Tax calculation (GST foundation)</b>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)' }}>
            <input type="checkbox" checked={s.gstEnabled ?? false} disabled={!canManage}
              onChange={(e) => setF({ ...s, gstEnabled: e.target.checked })} />
            GST enabled (off by design for M Collection until registration is active)
          </label>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)' }}>
            <input type="checkbox" checked={s.pricesTaxInclusive ?? false} disabled={!canManage}
              onChange={(e) => setF({ ...s, pricesTaxInclusive: e.target.checked })} />
            Shelf prices are tax-inclusive
          </label>
          <Field label="Default GST rate %" hint="settings-driven; per-line override possible at billing">
            <Input type="number" min="0" max="28" step="0.01" disabled={!canManage}
              value={s.defaultGstRatePercent ?? 0}
              onChange={(e) => setF({ ...s, defaultGstRatePercent: Number(e.target.value) })} />
          </Field>
          <Field label="Seller state" hint="blank = intra-state (CGST+SGST); customer state differing → IGST">
            <Input disabled={!canManage} value={s.sellerState ?? ''} placeholder="e.g. KARNATAKA"
              onChange={(e) => setF({ ...s, sellerState: e.target.value })} />
          </Field>
        </section>
        <section className="card" style={{ padding: 14, display: 'grid', gap: 10 }}>
          <b style={{ fontSize: 'var(--text-sm)' }}>Controls</b>
          <Field label="Cashier discount limit (%)" hint="discounts above this need manager approval">
            <Input type="number" min="0" max="100" step="0.01" disabled={!canManage}
              value={s.cashierDiscountPercentLimit ?? 0}
              onChange={(e) => setF({ ...s, cashierDiscountPercentLimit: Number(e.target.value) })} />
          </Field>
          <Field label="Shift variance approval limit (₹)" hint="close variance beyond this needs a manager">
            <Input type="number" min="0" step="0.01" disabled={!canManage}
              value={s.shiftVarianceApprovalLimit ?? 0}
              onChange={(e) => setF({ ...s, shiftVarianceApprovalLimit: Number(e.target.value) })} />
          </Field>
          <Field label="Return policy text (printed on invoices)">
            <Textarea rows={2} disabled={!canManage} value={s.returnPolicyText ?? ''}
              onChange={(e) => setF({ ...s, returnPolicyText: e.target.value })} />
          </Field>
          <Field label="Invoice footer">
            <Input disabled={!canManage} value={s.invoiceFooter ?? ''}
              onChange={(e) => setF({ ...s, invoiceFooter: e.target.value })} />
          </Field>
        </section>
      </div>

      <h3 style={{ fontSize: 'var(--text-sm)', margin: '16px 0 8px' }}>Registers (terminals)</h3>
      {canManage && <Button small variant="secondary" style={{ marginBottom: 8 }} onClick={() => setCreatingTerminal(true)}>+ Add register</Button>}
      {(terminals.data?.length ?? 0) === 0 ? <EmptyState title="No registers" /> : (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Name</th><th>Warehouse</th><th>Status</th></tr></thead>
            <tbody>
              {terminals.data!.map((t) => (
                <tr key={t.id}>
                  <td style={{ fontWeight: 600 }}>{t.code}</td>
                  <td>{t.name}</td>
                  <td>{t.warehouseCode}</td>
                  <td><Badge tone={t.status === 'ACTIVE' ? 'success' : 'muted'}>{t.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      <NewTerminalModal open={creatingTerminal} onClose={() => setCreatingTerminal(false)} />
    </div>
  );
}

function NewTerminalModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const qc = useQueryClient();
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [warehouseId, setWarehouseId] = useState('');
  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: procurementLookups.warehouses, enabled: open });
  const create = useMutation({
    mutationFn: () => posApi.createTerminal({ code, name, warehouseId }),
    onSuccess: () => { toast('success', 'Register created'); void qc.invalidateQueries({ queryKey: ['pos-terminals'] }); setCode(''); setName(''); setWarehouseId(''); onClose(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  if (!open) return null;
  return (
    <Modal open={open} title="Add register" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); create.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Code" required><Input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} required placeholder="TILL-02" /></Field>
        <Field label="Name" required><Input value={name} onChange={(e) => setName(e.target.value)} required /></Field>
        <Field label="Warehouse" required>
          <Select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} required>
            <option value="">Select…</option>
            {(warehouses.data ?? []).map((w) => <option key={w.id} value={w.id}>{w.code} — {w.name}</option>)}
          </Select>
        </Field>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>Create</Button>
        </div>
      </form>
    </Modal>
  );
}
void formatInr;
