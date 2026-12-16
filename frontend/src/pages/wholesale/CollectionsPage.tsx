import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type ReceiptView } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

/** WHO-015 payment collection desk: record → verify → allocate → (reverse). */
export default function CollectionsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [allocating, setAllocating] = useState<ReceiptView | null>(null);

  const receipts = useQuery({
    queryKey: ['ws-receipts', status, page],
    queryFn: () => wholesaleApi.receipts({ status, page, size: 15 }),
  });
  const verify = useMutation({
    mutationFn: (r: { id: string; approve: boolean }) => wholesaleApi.verifyReceipt(r.id, r.approve),
    onSuccess: () => { toast('success', 'Receipt updated'); void qc.invalidateQueries({ queryKey: ['ws-receipts'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const reverse = useMutation({
    mutationFn: (r: { id: string; reason: string }) => wholesaleApi.reverseReceipt(r.id, r.reason),
    onSuccess: () => { toast('info', 'Receipt reversed — invoice balances restored'); void qc.invalidateQueries({ queryKey: ['ws-receipts'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const rows = receipts.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Payment collection"
        subtitle="Pending money is never treated as collected — verify, then allocate"
        actions={hasPermission('PAYMENT_COLLECTION_CREATE') && <Button onClick={() => setCreating(true)}>+ Record collection</Button>}
      />
      <div className="card" style={{ marginBottom: 12 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['PENDING', 'VERIFIED', 'PARTIALLY_ALLOCATED', 'FULLY_ALLOCATED', 'FAILED', 'REVERSED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {receipts.isLoading && <Spinner />}
      {receipts.isError && <ErrorState message={(receipts.error as Error).message} />}
      {rows.length === 0 && !receipts.isLoading && !receipts.isError && <EmptyState title="No collections recorded" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Receipt</th><th>Customer</th><th>Date</th><th>Method</th><th className="num">Amount</th><th className="num">Unallocated</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.receiptNo}</td>
                  <td>{r.customerName}</td>
                  <td>{r.receiptDate}</td>
                  <td><Badge tone="muted">{r.method.replaceAll('_', ' ')}</Badge></td>
                  <td className="num">{formatInr(r.amount)}</td>
                  <td className="num">{formatInr(r.unallocatedAmount)}</td>
                  <td><Badge tone={r.status === 'FULLY_ALLOCATED' ? 'success' : r.status === 'PENDING' ? 'warning' : r.status === 'REVERSED' ? 'danger' : 'muted'}>{r.status.replaceAll('_', ' ')}</Badge></td>
                  <td>
                    {r.status === 'PENDING' && hasPermission('PAYMENT_VERIFY') && <Button small variant="success" onClick={() => verify.mutate({ id: r.id, approve: true })}>Verify</Button>}
                    {['VERIFIED', 'PARTIALLY_ALLOCATED', 'FULLY_ALLOCATED'].includes(r.status) && hasPermission('PAYMENT_ALLOCATE') && Number(r.unallocatedAmount) > 0 && <Button small variant="secondary" onClick={() => setAllocating(r)}>Allocate</Button>}
                    {['VERIFIED', 'PARTIALLY_ALLOCATED', 'FULLY_ALLOCATED'].includes(r.status) && hasPermission('PAYMENT_REVERSE') && <Button small variant="ghost" onClick={() => {
                      const reason = window.prompt('Reversal reason:');
                      if (reason) reverse.mutate({ id: r.id, reason });
                    }}>Reverse</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={receipts.data?.size ?? 15} totalElements={receipts.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      {creating && <ReceiptModal onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['ws-receipts'] }); }} />}
      {allocating && <AllocateModal receipt={allocating} onClose={() => setAllocating(null)} />}
    </div>
  );
}

function ReceiptModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [customerId, setCustomerId] = useState('');
  const [amount, setAmount] = useState('');
  const [method, setMethod] = useState('CASH');
  const [txnId, setTxnId] = useState('');
  const [notes, setNotes] = useState('');
  const customers = useQuery({ queryKey: ['ws-customers-all'], queryFn: () => wholesaleApi.customers({ size: 50 }) });
  const save = useMutation({
    mutationFn: () => wholesaleApi.createReceipt({
      customerId, amount: Number(amount), method,
      txnId: txnId || undefined, referenceNo: txnId || undefined, notes: notes || undefined,
    }, crypto.randomUUID()),
    onSuccess: (r) => { toast('success', `Receipt ${r.receiptNo} recorded — pending verification`); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Record customer collection" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Customer" required>
          <Select value={customerId} onChange={(e) => setCustomerId(e.target.value)} required>
            <option value="">Select…</option>
            {(customers.data?.content ?? []).map((c) => <option key={c.id} value={c.id}>{c.code} — {c.businessName}</option>)}
          </Select>
        </Field>
        <Field label="Amount received (₹)" required><Input type="number" min="0.01" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required /></Field>
        <Field label="Method">
          <Select value={method} onChange={(e) => setMethod(e.target.value)}>
            {['CASH', 'UPI', 'BANK_TRANSFER', 'CARD', 'CHEQUE', 'OTHER'].map((m) => <option key={m}>{m.replaceAll('_', ' ')}</option>)}
          </Select>
        </Field>
        {method !== 'CASH' && (
          <Field label="Transaction / reference number" required hint="pending transfers are never treated as verified">
            <Input value={txnId} onChange={(e) => setTxnId(e.target.value)} required />
          </Field>
        )}
        <Field label="Notes"><Textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Recording…' : 'Record collection'}</Button>
        </div>
      </form>
    </Modal>
  );
}

/** Allocation across one-or-many invoices; caps enforced server-side. */
function AllocateModal({ receipt, onClose }: { receipt: ReceiptView; onClose: () => void }) {
  const qc = useQueryClient();
  const out = useQuery({ queryKey: ['ws-outstanding', receipt.customerId], queryFn: () => wholesaleApi.outstanding(receipt.customerId) });
  const [lines, setLines] = useState<Record<string, string>>({});
  const allocate = useMutation({
    mutationFn: () => wholesaleApi.allocateReceipt(receipt.id,
      Object.entries(lines).filter(([, v]) => Number(v) > 0).map(([invoiceId, v]) => ({ invoiceId, amount: Number(v) })),
      crypto.randomUUID()),
    onSuccess: () => { toast('success', 'Allocation posted'); void qc.invalidateQueries({ queryKey: ['ws-receipts'] }); void qc.invalidateQueries({ queryKey: ['ws-outstanding'] }); onClose(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const unallocated = Number(receipt.unallocatedAmount);
  const entered = Object.values(lines).reduce((s, v) => s + (Number(v) || 0), 0);
  return (
    <Modal open title={`Allocate ${receipt.receiptNo} — unallocated ${formatInr(unallocated)}`} onClose={onClose} width={700}>
      <div style={{ display: 'grid', gap: 10 }}>
        {out.isLoading && <Spinner />}
        {out.data?.invoices.length === 0 && <EmptyState title="No outstanding invoices" description="Record as an unallocated advance." />}
        {(out.data?.invoices ?? []).map((i) => (
          <div key={i.invoiceId} style={{ display: 'grid', gridTemplateColumns: '1fr auto 110px', gap: 8, alignItems: 'center' }}>
            <div style={{ fontSize: 'var(--text-sm)' }}>
              <b>{i.invoiceNo}</b> due {i.dueDate ?? '—'} · outstanding <b>{formatInr(i.outstanding)}</b>
              <Badge tone="muted">{i.bucket.replaceAll('_', ' ')}</Badge>
            </div>
            <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>allocate ₹</span>
            <Input type="number" min="0.01" max={i.outstanding} step="0.01" value={lines[i.invoiceId] ?? ''}
              onChange={(e) => setLines((p) => ({ ...p, [i.invoiceId]: e.target.value }))} />
          </div>
        ))}
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <span>Entered: <b>{formatInr(entered)}</b> / {formatInr(unallocated)}</span>
          {entered > unallocated && <span role="alert" style={{ color: 'var(--danger)' }}>Exceeds unallocated amount</span>}
        </div>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button disabled={entered <= 0 || entered > unallocated || allocate.isPending} onClick={() => allocate.mutate()}>Allocate</Button>
        </div>
      </div>
    </Modal>
  );
}
