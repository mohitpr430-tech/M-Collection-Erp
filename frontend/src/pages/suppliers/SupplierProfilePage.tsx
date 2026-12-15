import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useParams } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge, Button,
  Field, Input, Select, Textarea, Modal, Drawer, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { suppliersApi, requisitionsApi, type OutstandingView } from '../../api/procurement';
import { formatInr, formatDateOnly, formatDate } from '../../lib/format';

const TABS = ['Profile', 'Purchase history', 'Outstanding', 'Documents'] as const;

/** SUP-004 profile + SUP-005 purchase history + SUP-006 outstanding (all real APIs). */
export default function SupplierProfilePage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [tab, setTab] = useState<typeof TABS[number]>('Profile');
  const [historyPage, setHistoryPage] = useState(0);
  const [blocking, setBlocking] = useState(false);
  const [editOpen, setEditOpen] = useState(false);

  const supplier = useQuery({ queryKey: ['supplier', id], queryFn: () => suppliersApi.get(id!) });
  const history = useQuery({
    queryKey: ['supplier-history', id, historyPage],
    queryFn: () => suppliersApi.history(id!, historyPage, 15),
    enabled: tab === 'Purchase history',
  });
  const outstanding = useQuery({
    queryKey: ['supplier-outstanding', id],
    queryFn: () => suppliersApi.outstanding(id!),
    enabled: tab === 'Outstanding',
  });
  const documents = useQuery({
    queryKey: ['supplier-documents', id],
    queryFn: () => suppliersApi.documents(id!),
    enabled: tab === 'Documents',
  });

  const unblock = useMutation({
    mutationFn: () => suppliersApi.unblock(id!),
    onSuccess: () => { toast('success', 'Supplier unblocked'); void qc.invalidateQueries({ queryKey: ['supplier', id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (supplier.isLoading) return <Spinner label="Loading supplier" />;
  if (supplier.isError) return <ErrorState message={(supplier.error as Error).message} onRetry={() => void supplier.refetch()} />;
  const s = supplier.data!;
  const tone = s.status === 'ACTIVE' ? 'success' : s.status === 'BLOCKED' ? 'danger' : 'muted';

  return (
    <div className="page">
      <PageHeader
        breadcrumb={<button className="linklike" onClick={() => navigate('/suppliers')}>Suppliers</button>}
        title={`${s.name} · ${s.code}`}
        subtitle={`${s.supplierType} · ${s.origin} origin · ${s.country}`}
        actions={<>
          <Badge tone={tone as 'success' | 'danger' | 'muted'}>{s.status}</Badge>
          {hasPermission('SUPPLIER_BLOCK') && s.status !== 'BLOCKED' && (
            <Button variant="danger" small onClick={() => setBlocking(true)}>Block</Button>
          )}
          {hasPermission('SUPPLIER_BLOCK') && s.status === 'BLOCKED' && (
            <Button variant="secondary" small onClick={() => unblock.mutate()} disabled={unblock.isPending}>Unblock</Button>
          )}
          {hasPermission('SUPPLIER_EDIT') && <Button variant="secondary" small onClick={() => setEditOpen(true)}>Edit</Button>}
        </>}
      />

      <div style={{ display: 'flex', gap: 4, borderBottom: '1px solid var(--border)', marginBottom: 14 }}>
        {TABS.map((t) => (
          <button key={t} onClick={() => setTab(t)} style={{
            padding: '8px 14px', border: 'none', background: 'transparent', cursor: 'pointer',
            borderBottom: tab === t ? '2px solid var(--blue)' : '2px solid transparent',
            fontWeight: tab === t ? 600 : 400, color: tab === t ? 'var(--blue)' : 'var(--ink-secondary)',
          }}>{t}</button>
        ))}
      </div>

      {tab === 'Profile' && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 12 }}>
          <div className="card">
            <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Contact</h3>
            <div style={{ display: 'grid', gap: 6, fontSize: 'var(--text-sm)' }}>
              <div><b>Contact person:</b> {s.contactPerson ?? '—'}</div>
              <div><b>Mobile:</b> {s.mobile ?? '—'}</div>
              <div><b>WhatsApp:</b> {s.whatsapp ?? s.mobile ?? '—'}</div>
              <div><b>Email:</b> {s.email ?? '—'}</div>
            </div>
          </div>
          <div className="card">
            <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Address</h3>
            <div style={{ display: 'grid', gap: 6, fontSize: 'var(--text-sm)' }}>
              <div>{s.addressLine ?? '—'}</div>
              <div>{[s.city, s.state, s.country].filter(Boolean).join(', ')}</div>
            </div>
            {s.addresses.length > 0 && (
              <div style={{ marginTop: 10, display: 'grid', gap: 6 }}>
                {s.addresses.map((a) => (
                  <div key={a.id} style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
                    <Badge tone="muted">{a.label}</Badge> {a.addressLine}, {a.city} {a.pincode ?? ''}
                  </div>
                ))}
              </div>
            )}
          </div>
          <div className="card">
            <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Tax & terms</h3>
            <div style={{ display: 'grid', gap: 6, fontSize: 'var(--text-sm)' }}>
              <div><b>GSTIN:</b> {s.gstin ?? '— (foreign supplier)'}</div>
              <div><b>PAN:</b> {s.pan ?? '—'}</div>
              <div><b>Payment terms:</b> {s.paymentTerms ?? '—'}</div>
              <div><b>Credit limit:</b> {formatInr(s.creditLimit)}</div>
              <div><b>Opening balance:</b> {formatInr(s.openingBalance)}</div>
            </div>
          </div>
          <div className="card">
            <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Contacts on record</h3>
            {s.contacts.length === 0 && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-muted)' }}>None recorded</div>}
            {s.contacts.map((c) => (
              <div key={c.id} style={{ fontSize: 'var(--text-sm)', marginBottom: 6 }}>
                <b>{c.name}</b>{c.primary && <Badge tone="neutral">primary</Badge>}<br />
                <span style={{ color: 'var(--ink-secondary)' }}>{[c.designation, c.mobile, c.email].filter(Boolean).join(' · ')}</span>
              </div>
            ))}
          </div>
          {s.notes && <div className="card" style={{ gridColumn: '1 / -1' }}>
            <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Notes</h3>
            <div style={{ fontSize: 'var(--text-sm)', whiteSpace: 'pre-wrap' }}>{s.notes}</div>
          </div>}
        </div>
      )}

      {tab === 'Purchase history' && (
        history.isLoading ? <Spinner /> :
        history.isError ? <ErrorState message={(history.error as Error).message} /> :
        (history.data?.content.length ?? 0) === 0 ? <EmptyState title="No transactions yet"
          description="Purchase orders, GRNs, returns, credit notes and invoices appear here as they happen." /> :
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Type</th><th>Document</th><th>Date</th><th>Status</th><th className="num">Amount</th></tr></thead>
            <tbody>
              {history.data!.content.map((h) => (
                <tr key={h.docId + h.docType}>
                  <td><Badge tone={h.docType === 'PURCHASE_ORDER' ? 'neutral' : h.docType === 'CREDIT_NOTE' || h.docType === 'PURCHASE_RETURN' ? 'warning' : 'muted'}>{h.docType.replaceAll('_', ' ')}</Badge></td>
                  <td style={{ fontWeight: 600 }}>{h.docNo}</td>
                  <td>{formatDateOnly(h.docDate)}</td>
                  <td><Badge tone={h.status === 'POSTED' || h.status === 'CLOSED' || h.status === 'FULLY_RECEIVED' ? 'success' : 'muted'}>{h.status}</Badge></td>
                  <td className="num">{formatInr(h.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={historyPage} size={history.data?.size ?? 15}
            totalElements={history.data?.totalElements ?? 0} onPage={setHistoryPage} />
        </TableWrap>
      )}

      {tab === 'Outstanding' && (
        outstanding.isLoading ? <Spinner /> :
        outstanding.isError ? <ErrorState message={(outstanding.error as Error).message} /> :
        <OutstandingPanel data={outstanding.data!} />
      )}

      {tab === 'Documents' && (
        documents.isLoading ? <Spinner /> :
        (documents.data?.length ?? 0) === 0 ? <EmptyState title="No documents"
          description="Upload GST certificates, agreements or bank details." /> :
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Type</th><th>File</th><th>Size</th></tr></thead>
            <tbody>
              {documents.data!.map((d) => (
                <tr key={d.id}>
                  <td><Badge tone="muted">{d.docType}</Badge></td>
                  <td>{d.fileName}</td>
                  <td>{Math.round(d.sizeBytes / 1024)} KB</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      <Modal open={blocking} title="Block supplier" onClose={() => setBlocking(false)}>
        <BlockForm onCancel={() => setBlocking(false)} onConfirm={async (reason) => {
          try { await suppliersApi.block(id!, reason); toast('success', 'Supplier blocked'); setBlocking(false); void qc.invalidateQueries({ queryKey: ['supplier', id] }); }
          catch (e) { toast('error', e instanceof Error ? e.message : 'Failed'); }
        }} />
      </Modal>
      {editOpen && <EditSupplierDrawer supplier={s} onClose={() => setEditOpen(false)} />}
    </div>
  );
}

function OutstandingPanel({ data }: { data: OutstandingView }) {
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 12 }}>
        {[
          ['Opening balance', data.openingBalance],
          ['Ledger movement', data.balanceLedgerTotal],
          ['Outstanding', data.outstanding],
          ['Open invoice refs', data.openInvoiceTotal],
        ].map(([label, value]) => (
          <div key={label as string} className="card" style={{ padding: '12px 16px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
            <div style={{ fontSize: 'var(--text-lg)', fontWeight: 700, color: (label as string) === 'Outstanding' && (value as number) > 0 ? 'var(--warning)' : undefined }}>
              {formatInr(value as number)}
            </div>
          </div>
        ))}
      </div>
      <div className="card">
        <h3 style={{ margin: '0 0 10px', fontSize: 'var(--text-sm)' }}>Open invoice references</h3>
        {data.openInvoices.length === 0 && <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-muted)' }}>No open invoices.</div>}
        {data.openInvoices.map((inv, i) => (
          <div key={i} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 'var(--text-sm)', padding: '6px 0', borderBottom: '1px solid var(--border)' }}>
            <span>{inv.invoice_no} <Badge tone="muted">{inv.status}</Badge></span>
            <span className="num">{formatInr(inv.remaining)} remaining</span>
          </div>
        ))}
      </div>
    </div>
  );
}

function BlockForm({ onConfirm, onCancel }: { onConfirm: (reason: string) => void; onCancel: () => void }) {
  const [reason, setReason] = useState('');
  return (
    <form onSubmit={(e) => { e.preventDefault(); onConfirm(reason); }} style={{ display: 'grid', gap: 10 }}>
      <Field label="Reason" required hint="Recorded in the audit log">
        <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} required />
      </Field>
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancel</Button>
        <Button type="submit" variant="danger">Block supplier</Button>
      </div>
    </form>
  );
}

function EditSupplierDrawer({ supplier, onClose }: { supplier: SupplierEditSource; onClose: () => void }) {
  const qc = useQueryClient();
  const [f, setF] = useState({
    name: supplier.name, supplierType: supplier.supplierType, origin: supplier.origin,
    contactPerson: supplier.contactPerson ?? '', mobile: supplier.mobile ?? '',
    whatsapp: supplier.whatsapp ?? '', email: supplier.email ?? '',
    addressLine: supplier.addressLine ?? '', city: supplier.city ?? '', state: supplier.state ?? '',
    country: supplier.country, gstin: supplier.gstin ?? '', pan: supplier.pan ?? '',
    paymentTerms: supplier.paymentTerms ?? '', creditLimit: String(supplier.creditLimit),
    notes: supplier.notes ?? '',
  });
  const [error, setError] = useState('');
  const save = useMutation({
    mutationFn: () => suppliersApi.update(supplier.id, supplier.version, {
      ...f, creditLimit: Number(f.creditLimit) || 0,
      contacts: supplier.contacts.map((c) => ({ name: c.name, designation: c.designation, mobile: c.mobile, whatsapp: c.whatsapp, email: c.email, primary: c.primary })),
      addresses: supplier.addresses.map((a) => ({ label: a.label, addressLine: a.addressLine, city: a.city, state: a.state, country: a.country, pincode: a.pincode, defaultAddress: a.defaultAddress })),
    }),
    onSuccess: () => { toast('success', 'Supplier updated'); void qc.invalidateQueries({ queryKey: ['supplier'] }); void qc.invalidateQueries({ queryKey: ['suppliers'] }); onClose(); },
    onError: (e) => setError(e instanceof Error ? e.message : 'Save failed'),
  });
  const set = (k: string, v: string) => setF((p) => ({ ...p, [k]: v }));
  return (
    <Drawer open title="Edit supplier" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); save.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Name" required><Input value={f.name} onChange={(e) => set('name', e.target.value)} required /></Field>
        <Field label="Type">
          <Select value={f.supplierType} onChange={(e) => set('supplierType', e.target.value)}>
            {['MANUFACTURER', 'WHOLESALER', 'DISTRIBUTOR', 'IMPORTER'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Contact person"><Input value={f.contactPerson} onChange={(e) => set('contactPerson', e.target.value)} /></Field>
        <Field label="Mobile"><Input value={f.mobile} onChange={(e) => set('mobile', e.target.value)} /></Field>
        <Field label="WhatsApp"><Input value={f.whatsapp} onChange={(e) => set('whatsapp', e.target.value)} /></Field>
        <Field label="Email"><Input value={f.email} onChange={(e) => set('email', e.target.value)} /></Field>
        <Field label="GSTIN"><Input value={f.gstin} onChange={(e) => set('gstin', e.target.value.toUpperCase())} /></Field>
        <Field label="PAN"><Input value={f.pan} onChange={(e) => set('pan', e.target.value.toUpperCase())} /></Field>
        <Field label="Payment terms"><Input value={f.paymentTerms} onChange={(e) => set('paymentTerms', e.target.value)} /></Field>
        <Field label="Credit limit (₹)"><Input type="number" min="0" value={f.creditLimit} onChange={(e) => set('creditLimit', e.target.value)} /></Field>
        <Field label="City"><Input value={f.city} onChange={(e) => set('city', e.target.value)} /></Field>
        <Field label="State"><Input value={f.state} onChange={(e) => set('state', e.target.value)} /></Field>
        <Field label="Notes"><Textarea rows={2} value={f.notes} onChange={(e) => set('notes', e.target.value)} /></Field>
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Save changes'}</Button>
        </div>
      </form>
    </Drawer>
  );
}

type SupplierEditSource = Awaited<ReturnType<typeof suppliersApi.get>>;
// keep requisitionsApi referenced for tree-shaking clarity (convert lives on requisition pages)
void requisitionsApi; void formatDate;
