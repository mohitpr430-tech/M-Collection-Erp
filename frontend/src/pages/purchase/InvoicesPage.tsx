import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { payableApi, suppliersApi } from '../../api/procurement';
import { formatInr, formatDateOnly } from '../../lib/format';

/** Payable foundation: supplier invoice reference records (settlement is Phase 7). */
export default function InvoicesPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);

  const invoices = useQuery({
    queryKey: ['supplier-invoices', status, page],
    queryFn: () => payableApi.list({ status, page, size: 15 }),
  });
  const rows = invoices.data?.content ?? [];

  const voidInv = useMutation({
    mutationFn: (id: string) => {
      const reason = window.prompt('Void reason:');
      if (!reason) throw new Error('Cancelled');
      return payableApi.void(id, reason);
    },
    onSuccess: () => { toast('success', 'Invoice voided (balance reversed)'); void qc.invalidateQueries({ queryKey: ['supplier-invoices'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <div className="page">
      <PageHeader
        title="Supplier invoices"
        subtitle="Reconciliation-ready invoice references — remaining = invoice − advance − credit notes − paid"
        actions={hasPermission('SUPPLIER_EDIT') && <Button onClick={() => setCreating(true)}>+ Record invoice</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['OPEN', 'PART_PAID', 'CLOSED', 'VOID'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {invoices.isLoading && <Spinner />}
      {invoices.isError && <ErrorState message={(invoices.error as Error).message} onRetry={() => void invoices.refetch()} />}
      {rows.length === 0 && !invoices.isLoading && !invoices.isError && (
        <EmptyState title="No invoice references" description="Record supplier invoices to track outstanding payables." />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Invoice</th><th>Supplier</th><th>PO</th><th>Date</th><th>Due</th><th className="num">Invoice</th><th className="num">Advance</th><th className="num">Credit notes</th><th className="num">Remaining</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((i) => (
                <tr key={i.id}>
                  <td style={{ fontWeight: 600 }}>{i.invoiceNo}</td>
                  <td>{i.supplierName}</td>
                  <td>{i.poNumber || '—'}</td>
                  <td>{formatDateOnly(i.invoiceDate)}</td>
                  <td>{i.dueDate ? formatDateOnly(i.dueDate) : '—'}</td>
                  <td className="num">{formatInr(i.invoiceAmount)}</td>
                  <td className="num">{formatInr(i.advanceAmount)}</td>
                  <td className="num">{formatInr(i.creditNoteAmount)}</td>
                  <td className="num" style={{ fontWeight: 700 }}>{formatInr(i.remaining)}</td>
                  <td><Badge tone={i.status === 'OPEN' ? 'warning' : i.status === 'VOID' ? 'danger' : 'muted'}>{i.status}</Badge></td>
                  <td>
                    {['OPEN', 'PART_PAID'].includes(i.status) && hasPermission('SUPPLIER_EDIT') && (
                      <Button small variant="ghost" onClick={() => voidInv.mutate(i.id)}>Void</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={invoices.data?.size ?? 15} totalElements={invoices.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
      <CreateInvoiceModal open={creating} onClose={() => setCreating(false)} />
    </div>
  );
}

function CreateInvoiceModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const qc = useQueryClient();
  const [f, setF] = useState({ supplierId: '', invoiceNo: '', invoiceDate: '', dueDate: '', poId: '', invoiceAmount: '', advanceAmount: '0', creditNoteAmount: '0', paymentTerms: '', notes: '' });
  const [error, setError] = useState('');
  const suppliers = useQuery({ queryKey: ['supplier-options-inv'], queryFn: () => suppliersApi.list({ size: 100 }), enabled: open });

  const create = useMutation({
    mutationFn: () => payableApi.create({
      supplierId: f.supplierId, invoiceNo: f.invoiceNo,
      invoiceDate: f.invoiceDate || undefined, dueDate: f.dueDate || undefined,
      invoiceAmount: Number(f.invoiceAmount),
      advanceAmount: Number(f.advanceAmount) || 0,
      creditNoteAmount: Number(f.creditNoteAmount) || 0,
      paymentTerms: f.paymentTerms || undefined, notes: f.notes || undefined,
    }),
    onSuccess: () => { toast('success', 'Invoice reference recorded'); void qc.invalidateQueries({ queryKey: ['supplier-invoices'] }); onClose(); },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });
  const set = (k: string, v: string) => setF((p) => ({ ...p, [k]: v }));
  return (
    <Modal open={open} title="Record supplier invoice reference" onClose={onClose} width={640}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }} style={{ display: 'grid', gap: 10, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))' }}>
        <Field label="Supplier" required>
          <Select value={f.supplierId} onChange={(e) => set('supplierId', e.target.value)} required>
            <option value="">Select…</option>
            {(suppliers.data?.content ?? []).map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </Select>
        </Field>
        <Field label="Invoice number" required><Input value={f.invoiceNo} onChange={(e) => set('invoiceNo', e.target.value)} required /></Field>
        <Field label="Invoice date" required><Input type="date" value={f.invoiceDate} onChange={(e) => set('invoiceDate', e.target.value)} required /></Field>
        <Field label="Due date"><Input type="date" value={f.dueDate} onChange={(e) => set('dueDate', e.target.value)} /></Field>
        <Field label="Invoice amount (₹)" required><Input type="number" min="0.01" step="0.01" value={f.invoiceAmount} onChange={(e) => set('invoiceAmount', e.target.value)} required /></Field>
        <Field label="Advance paid (₹)"><Input type="number" min="0" step="0.01" value={f.advanceAmount} onChange={(e) => set('advanceAmount', e.target.value)} /></Field>
        <Field label="Credit notes (₹)"><Input type="number" min="0" step="0.01" value={f.creditNoteAmount} onChange={(e) => set('creditNoteAmount', e.target.value)} /></Field>
        <Field label="Payment terms"><Input value={f.paymentTerms} onChange={(e) => set('paymentTerms', e.target.value)} /></Field>
        <Field label="Notes"><Input value={f.notes} onChange={(e) => set('notes', e.target.value)} /></Field>
        {error && <div role="alert" style={{ gridColumn: '1 / -1', background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ gridColumn: '1 / -1', display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Record invoice'}</Button>
        </div>
      </form>
    </Modal>
  );
}
