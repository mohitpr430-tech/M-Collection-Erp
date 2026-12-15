import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { posApi, shiftApi, type ShiftView } from '../../api/pos';
import { formatInr } from '../../lib/format';

/** POS-011 cash register (open shift, movements) + POS-012 shift closing. */
export default function ShiftsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [opening, setOpening] = useState(false);
  const [closing, setClosing] = useState<ShiftView | null>(null);
  const [movementFor, setMovementFor] = useState<ShiftView | null>(null);
  const [page0, setPage0] = useState(0);

  const shifts = useQuery({
    queryKey: ['pos-shifts', page0],
    queryFn: () => shiftApi.list({ page: page0, size: 15 }),
  });
  const openShifts = useQuery({ queryKey: ['pos-open-shifts'], queryFn: () => shiftApi.openShifts() });
  const terminals = useQuery({ queryKey: ['pos-terminals'], queryFn: posApi.terminals });

  const open = useMutation({
    mutationFn: (body: { terminalId: string; openingCash: number; openingNotes?: string }) => shiftApi.open(body),
    onSuccess: () => { toast('success', 'Shift opened'); setOpening(false); void qc.invalidateQueries({ queryKey: ['pos-shifts'] }); void qc.invalidateQueries({ queryKey: ['pos-open-shifts'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const close = useMutation({
    mutationFn: (args: { id: string; countedCash: number; closingNotes?: string }) =>
      shiftApi.close(args.id, { countedCash: args.countedCash, closingNotes: args.closingNotes }, crypto.randomUUID()),
    onSuccess: (s) => {
      toast(s.approvalRequired ? 'info' : 'success',
        `Shift closed — variance ${formatInr(s.cashVariance ?? 0)}${s.approvalRequired ? ' (manager approved)' : ''}`);
      setClosing(null);
      void qc.invalidateQueries({ queryKey: ['pos-shifts'] });
      void qc.invalidateQueries({ queryKey: ['pos-open-shifts'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const move = useMutation({
    mutationFn: (args: { id: string; type: string; amount: number; reason: string }) =>
      shiftApi.addMovement(args.id, { type: args.type, amount: args.amount, reason: args.reason }),
    onSuccess: () => { toast('success', 'Cash movement recorded'); setMovementFor(null); void qc.invalidateQueries({ queryKey: ['pos-shifts'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const rows = shifts.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Cash register"
        subtitle="Open shifts, record cash movements, close with counted cash"
        actions={hasPermission('POS_OPEN_SHIFT') && <Button onClick={() => setOpening(true)}>+ Open shift</Button>}
      />
      {(openShifts.data?.length ?? 0) > 0 && (
        <div className="card" style={{ padding: 12, marginBottom: 12, background: 'var(--blue-soft)' }}>
          <b style={{ fontSize: 'var(--text-sm)' }}>Open shifts</b>
          {openShifts.data!.map((s) => (
            <div key={s.id} style={{ display: 'flex', gap: 10, alignItems: 'center', padding: '6px 0', flexWrap: 'wrap' }}>
              <Badge tone="success">{s.terminalCode}</Badge>
              <span style={{ fontSize: 'var(--text-sm)' }}>{s.cashierName} · opened {new Date(s.openedAt).toLocaleTimeString('en-IN')} · float {formatInr(s.openingCash)}</span>
              {hasPermission('POS_OPEN_SHIFT') && <Button small variant="secondary" onClick={() => setMovementFor(s)}>Cash movement</Button>}
              {hasPermission('POS_CLOSE_SHIFT') && <Button small onClick={() => setClosing(s)}>Close shift</Button>}
            </div>
          ))}
        </div>
      )}
      {shifts.isLoading && <Spinner />}
      {shifts.isError && <ErrorState message={(shifts.error as Error).message} />}
      {rows.length === 0 && !shifts.isLoading && !shifts.isError && (
        <EmptyState title="No shifts yet" description="Open a shift to start billing at a register." />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Register</th><th>Cashier</th><th>Opened</th><th className="num">Opening</th><th className="num">Expected</th><th className="num">Counted</th><th className="num">Variance</th><th>Status</th></tr></thead>
            <tbody>
              {rows.map((s) => (
                <tr key={s.id} onClick={() => setMovementFor(null)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{s.terminalCode}</td>
                  <td>{s.cashierName}</td>
                  <td>{new Date(s.openedAt).toLocaleString('en-IN')}</td>
                  <td className="num">{formatInr(s.openingCash)}</td>
                  <td className="num">{s.expectedCash == null ? '—' : formatInr(s.expectedCash)}</td>
                  <td className="num">{s.countedCash == null ? '—' : formatInr(s.countedCash)}</td>
                  <td className="num" style={{ color: (s.cashVariance ?? 0) === 0 ? undefined : 'var(--danger)' }}>
                    {s.cashVariance == null ? '—' : formatInr(s.cashVariance)}
                  </td>
                  <td><Badge tone={s.status === 'OPEN' ? 'success' : 'muted'}>{s.status}{s.approvalRequired ? ' (approved)' : ''}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page0} size={shifts.data?.size ?? 15} totalElements={shifts.data?.totalElements ?? 0} onPage={setPage0} />
        </TableWrap>
      )}

      <Modal open={opening} title="Open shift" onClose={() => setOpening(false)}>
        <form onSubmit={(e) => { e.preventDefault(); open.mutate({ terminalId: (document.getElementById('term-sel') as HTMLSelectElement)?.value ?? terminals.data?.[0]?.id ?? '', openingCash: Number((document.getElementById('opening-cash') as HTMLInputElement)?.value || 0), openingNotes: (document.getElementById('opening-notes') as HTMLInputElement)?.value || undefined }); }}
          style={{ display: 'grid', gap: 10 }}>
          <Field label="Register" required>
            <Select id="term-sel" defaultValue={terminals.data?.[0]?.id}>
              {(terminals.data ?? []).map((t) => <option key={t.id} value={t.id}>{t.code} — {t.name} ({t.warehouseCode})</option>)}
            </Select>
          </Field>
          <Field label="Opening cash (₹)" required><Input id="opening-cash" type="number" min="0" step="0.01" defaultValue="0" /></Field>
          <Field label="Opening notes"><Input id="opening-notes" placeholder="optional" /></Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
            <Button type="button" variant="secondary" onClick={() => setOpening(false)}>Cancel</Button>
            <Button type="submit" disabled={open.isPending}>{open.isPending ? 'Opening…' : 'Open shift'}</Button>
          </div>
        </form>
      </Modal>

      {closing && <CloseShiftModal shift={closing} onClose={() => setClosing(null)} busy={close.isPending}
        onConfirm={(countedCash, closingNotes) => close.mutate({ id: closing.id, countedCash, closingNotes })} />}
      {movementFor && <MovementModal shift={movementFor} onClose={() => setMovementFor(null)} busy={move.isPending}
        onConfirm={(type, amount, reason) => move.mutate({ id: movementFor.id, type, amount, reason })} />}
    </div>
  );
}

/** POS-012 shift closing with expected vs counted vs variance. */
export function CloseShiftModal({ shift, onClose, onConfirm, busy }: {
  shift: ShiftView; onClose: () => void; onConfirm: (countedCash: number, closingNotes?: string) => void; busy: boolean;
}) {
  const [countedCash, setCountedCash] = useState('');
  const [closingNotes, setClosingNotes] = useState('');
  const expected = shift.expectedCash ?? (shift.openingCash + shift.cashInTotal - shift.cashOutTotal - shift.expenseTotal);
  const variance = countedCash === '' ? null : Number(countedCash) - expected;
  return (
    <Modal open title="Close shift" onClose={onClose}>
      <div style={{ display: 'grid', gap: 10 }}>
        <div className="card" style={{ padding: 10, fontSize: 'var(--text-sm)' }}>
          <div>Opening float: <b>{formatInr(shift.openingCash)}</b></div>
          <div>Cash sales: <b>{formatInr(shift.cashSalesTotal ?? 0)}</b> · UPI: <b>{formatInr(shift.upiTotal ?? 0)}</b> · Card: <b>{formatInr(shift.cardTotal ?? 0)}</b></div>
          <div>Refunds: <b>{formatInr(shift.refundTotal ?? 0)}</b> · Cash in: <b>{formatInr(shift.cashInTotal)}</b> · Out: <b>{formatInr(shift.cashOutTotal)}</b> · Expenses: <b>{formatInr(shift.expenseTotal)}</b></div>
          <div style={{ marginTop: 4 }}>Expected cash in drawer: <b>{formatInr(expected)}</b></div>
        </div>
        <Field label="Counted cash (₹)" required><Input type="number" min="0" step="0.01" value={countedCash} onChange={(e) => setCountedCash(e.target.value)} /></Field>
        {variance != null && (
          <div role="status" style={{ background: variance === 0 ? 'var(--success-soft)' : 'var(--danger-soft)', padding: '8px 12px', borderRadius: 6 }}>
            Variance: <b>{formatInr(variance)}</b> {variance !== 0 && '— manager approval is required above the configured limit'}
          </div>
        )}
        <Field label="Closing notes"><Textarea rows={2} value={closingNotes} onChange={(e) => setClosingNotes(e.target.value)} /></Field>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button disabled={busy || countedCash === ''} onClick={() => onConfirm(Number(countedCash), closingNotes || undefined)}>
            {busy ? 'Closing…' : 'Close shift'}
          </Button>
        </div>
      </div>
    </Modal>
  );
}

function MovementModal({ shift, onClose, onConfirm, busy }: {
  shift: ShiftView; onClose: () => void; onConfirm: (type: string, amount: number, reason: string) => void; busy: boolean;
}) {
  const [type, setType] = useState('CASH_IN');
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  return (
    <Modal open title={`Cash movement — ${shift.terminalCode}`} onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); onConfirm(type, Number(amount), reason); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Type" required>
          <Select value={type} onChange={(e) => setType(e.target.value)}>
            <option value="CASH_IN">Cash in (add float)</option>
            <option value="CASH_OUT">Cash out (drop/safe)</option>
            <option value="EXPENSE">Expense</option>
          </Select>
        </Field>
        <Field label="Amount (₹)" required><Input type="number" min="0.01" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required /></Field>
        <Field label="Reason" required><Input value={reason} onChange={(e) => setReason(e.target.value)} required /></Field>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={busy}>Record</Button>
        </div>
      </form>
    </Modal>
  );
}
