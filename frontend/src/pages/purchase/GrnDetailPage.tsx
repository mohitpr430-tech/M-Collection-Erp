import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, ErrorState, Spinner, Badge, Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { grnApi, procurementLookups, type GrnView } from '../../api/procurement';
import { formatDateOnly } from '../../lib/format';

/** GRN-005 GRN details: quality inspection (GRN-004) and posting. */
export default function GrnDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [inspectLine, setInspectLine] = useState<GrnView['lines'][number] | null>(null);
  const [posting, setPosting] = useState(false);

  const grn = useQuery({ queryKey: ['grn', id], queryFn: () => grnApi.get(id!) });
  const locations = useQuery({
    queryKey: ['locations', grn.data?.warehouseId],
    queryFn: () => procurementLookups.locations(grn.data!.warehouseId),
    enabled: !!grn.data,
  });
  const shelves = (locations.data ?? []).filter((l) => ['SHELF', 'BIN'].includes(l.locationType) && l.status === 'ACTIVE');

  const post = useMutation({
    mutationFn: () => grnApi.post(id!, crypto.randomUUID()),
    onSuccess: () => {
      toast('success', 'GRN posted — stock, ledger and weighted-average cost updated');
      void qc.invalidateQueries({ queryKey: ['grn', id] });
      void qc.invalidateQueries({ queryKey: ['grns'] });
      setPosting(false);
    },
    onError: (e) => { toast('error', e instanceof Error ? e.message : 'Post failed'); setPosting(false); },
  });

  if (grn.isLoading) return <Spinner />;
  if (grn.isError) return <ErrorState message={(grn.error as Error).message} />;
  const g = grn.data!;
  const isDraft = g.status === 'DRAFT';

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/purchase/receiving')}>Receiving</button>}
        title={`${g.grnNumber} · ${g.supplierName}`}
        subtitle={`PO ${g.poNumber} · warehouse ${g.warehouseCode} · ${formatDateOnly(g.receiptDate)}${g.receivedByName ? ` · received by ${g.receivedByName}` : ''}`}
        actions={<>
          <Badge tone={g.status === 'POSTED' ? 'success' : g.status === 'DRAFT' ? 'warning' : 'muted'}>{g.status}</Badge>
          {isDraft && hasPermission('GRN_POST') && (
            <Button small variant="success" onClick={() => setPosting(true)}>Post GRN</Button>
          )}
        </>}
      />

      <div className="card" style={{ padding: 14, marginBottom: 12, display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: 10 }}>
        {[
          ['Received', String(g.totalReceivedQty)],
          ['Accepted', String(g.totalAcceptedQty)],
          ['Challan', g.supplierChallanNo ?? '—'],
          ['Transport', g.transportRef ?? '—'],
        ].map(([l, v]) => (
          <div key={l}><div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div><div style={{ fontWeight: 700 }}>{v}</div></div>
        ))}
      </div>
      {g.notes && <p style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>Notes: {g.notes}</p>}

      <TableWrap>
        <table className="erp-table">
          <thead><tr><th>SKU</th><th>Product</th><th>Shelf</th><th className="num">Ordered</th><th className="num">Received</th><th className="num">Accepted</th><th className="num">Damaged</th><th className="num">Rejected</th><th>Quarantine</th><th></th></tr></thead>
          <tbody>
            {g.lines.map((l) => (
              <tr key={l.id}>
                <td style={{ fontWeight: 600 }}>{l.sku}</td>
                <td>{l.productName}</td>
                <td>{l.shelfCode ?? '—'}</td>
                <td className="num">{l.orderedQty}</td>
                <td className="num">{l.receivedQty}</td>
                <td className="num">{l.acceptedQty}</td>
                <td className="num">{l.damagedQty}</td>
                <td className="num">{l.rejectedQty}</td>
                <td>{l.quarantineCode ?? '—'}</td>
                <td>
                  {isDraft && hasPermission('GRN_INSPECT') && (
                    <Button small variant="secondary" onClick={() => setInspectLine(l)}>Inspect</Button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </TableWrap>

      {g.inspections.length > 0 && (
        <>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: '14px 0 8px' }}>Inspection records</h3>
          <div style={{ display: 'grid', gap: 6 }}>
            {g.inspections.map((ins) => (
              <div key={ins.id} style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
                {new Date(ins.inspectedAt).toLocaleString()} by {ins.inspectedByName} — accepted {ins.acceptedQty}, damaged {ins.damagedQty}, rejected {ins.rejectedQty}{ins.notes ? ` · ${ins.notes}` : ''}
              </div>
            ))}
          </div>
        </>
      )}

      {isDraft && !hasPermission('GRN_POST') && (
        <p style={{ fontSize: 'var(--text-sm)', color: 'var(--warning)', marginTop: 10 }}>
          You can inspect lines, but posting requires the GRN_POST permission.
        </p>
      )}

      <Modal open={!!inspectLine} title={`Inspect ${inspectLine?.sku ?? ''}`} onClose={() => setInspectLine(null)}>
        {inspectLine && <InspectForm grnId={id!} line={inspectLine} shelves={shelves.map((s) => ({ id: s.id, code: s.code }))}
          onDone={() => { setInspectLine(null); void qc.invalidateQueries({ queryKey: ['grn', id] }); }} />}
      </Modal>

      <Modal open={posting} title="Post goods receipt" onClose={() => setPosting(false)}>
        <p style={{ fontSize: 'var(--text-sm)', marginBottom: 12 }}>
          Posting will, in one transaction: add accepted goods as SELLABLE stock on the chosen shelves,
          move damaged goods to DAMAGED and rejected goods to QUARANTINE, create cost layers and update the
          variant weighted-average cost, and advance the purchase order status.
        </p>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={() => setPosting(false)}>Cancel</Button>
          <Button variant="success" onClick={() => post.mutate()} disabled={post.isPending}>
            {post.isPending ? 'Posting…' : 'Post now'}
          </Button>
        </div>
      </Modal>
    </div>
  );
}

function InspectForm({ grnId, line, shelves, onDone }: {
  grnId: string;
  line: GrnView['lines'][number];
  shelves: { id: string; code: string }[];
  onDone: () => void;
}) {
  const qc = useQueryClient();
  const [accepted, setAccepted] = useState(String(line.acceptedQty || line.receivedQty));
  const [damaged, setDamaged] = useState(String(line.damagedQty || 0));
  const [rejected, setRejected] = useState(String(line.rejectedQty || 0));
  const [quarantine, setQuarantine] = useState(line.quarantineLocationId ?? '');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');
  const inspect = useMutation({
    mutationFn: () => grnApi.inspect(grnId, {
      lineId: line.id, acceptedQty: Number(accepted), damagedQty: Number(damaged), rejectedQty: Number(rejected),
      quarantineLocationId: Number(rejected) > 0 && quarantine ? quarantine : undefined,
      notes: notes || undefined,
    }),
    onSuccess: () => { toast('success', 'Inspection recorded'); onDone(); },
    onError: (e) => setError(e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <form onSubmit={(e) => { e.preventDefault(); setError(''); inspect.mutate(); }} style={{ display: 'grid', gap: 10 }}>
      <p style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', margin: 0 }}>
        Received {line.receivedQty} — accepted + damaged + rejected must equal the received quantity.
      </p>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 8 }}>
        <Field label="Accepted" required><Input type="number" min="0" step="1" value={accepted} onChange={(e) => setAccepted(e.target.value)} required /></Field>
        <Field label="Damaged"><Input type="number" min="0" step="1" value={damaged} onChange={(e) => setDamaged(e.target.value)} /></Field>
        <Field label="Rejected"><Input type="number" min="0" step="1" value={rejected} onChange={(e) => setRejected(e.target.value)} /></Field>
      </div>
      {Number(rejected) > 0 && (
        <Field label="Quarantine shelf" required>
          <Select value={quarantine} onChange={(e) => setQuarantine(e.target.value)} required>
            <option value="">Select shelf…</option>
            {shelves.map((s) => <option key={s.id} value={s.id}>{s.code}</option>)}
          </Select>
        </Field>
      )}
      <Field label="Inspection notes"><Textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
        <Button type="submit" disabled={inspect.isPending}>{inspect.isPending ? 'Saving…' : 'Record inspection'}</Button>
      </div>
    </form>
  );
}
