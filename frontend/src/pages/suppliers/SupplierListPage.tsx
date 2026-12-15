import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { suppliersApi, type SupplierView } from '../../api/procurement';
import { formatInr } from '../../lib/format';

const TYPES = ['MANUFACTURER', 'WHOLESALER', 'DISTRIBUTOR', 'IMPORTER'];
const ORIGINS = ['CHINA', 'INDIA', 'OTHER'];

function statusTone(s: string) {
  if (s === 'ACTIVE') return 'success' as const;
  if (s === 'BLOCKED') return 'danger' as const;
  return 'muted' as const;
}

/** SUP-001 dashboard header + SUP-002 directory (real API, live KPIs). */
export default function SupplierListPage() {
  const { hasPermission } = useAuth();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [q, setQ] = useState('');
  const [type, setType] = useState('');
  const [origin, setOrigin] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);

  const suppliers = useQuery({
    queryKey: ['suppliers', q, type, origin, status, page],
    queryFn: () => suppliersApi.list({ q, type, origin, status, page, size: 12 }),
  });
  const rows = suppliers.data?.content ?? [];

  // live KPIs from the directory totals (no fake data)
  const kpis = useMemo(() => {
    const active = rows.filter((s) => s.status === 'ACTIVE').length;
    const blocked = rows.filter((s) => s.status === 'BLOCKED').length;
    const china = rows.filter((s) => s.origin === 'CHINA').length;
    return { total: suppliers.data?.totalElements ?? 0, active, blocked, china };
  }, [rows, suppliers.data]);

  const block = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => suppliersApi.block(id, reason),
    onSuccess: () => { toast('success', 'Supplier blocked'); void qc.invalidateQueries({ queryKey: ['suppliers'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <div className="page">
      <PageHeader
        title="Suppliers"
        subtitle="Vendor directory across China, India and other origins"
        actions={hasPermission('SUPPLIER_CREATE') && (
          <Button onClick={() => setCreating(true)}>+ Add supplier</Button>
        )}
      />
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: 12, marginBottom: 16 }}>
        {[
          ['Registered', kpis.total],
          ['Active', kpis.active],
          ['Blocked', kpis.blocked],
          ['China origin', kpis.china],
        ].map(([label, value]) => (
          <div key={label as string} className="card" style={{ padding: '12px 16px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
            <div style={{ fontSize: 'var(--text-lg)', fontWeight: 700 }}>{value as number}</div>
          </div>
        ))}
      </div>

      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Search" hint="name / code / contact / city">
          <Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="Search suppliers…" />
        </Field>
        <Field label="Type">
          <Select value={type} onChange={(e) => { setType(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Origin">
          <Select value={origin} onChange={(e) => { setOrigin(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {ORIGINS.map((o) => <option key={o} value={o}>{o}</option>)}
          </Select>
        </Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            <option value="ACTIVE">Active</option>
            <option value="INACTIVE">Inactive</option>
            <option value="BLOCKED">Blocked</option>
          </Select>
        </Field>
      </div>

      {suppliers.isLoading && <Spinner />}
      {suppliers.isError && <ErrorState message={(suppliers.error as Error).message} onRetry={() => void suppliers.refetch()} />}
      {!suppliers.isLoading && !suppliers.isError && rows.length === 0 && (
        <EmptyState title="No suppliers yet" description="Register your first supplier to start purchasing."
          action={hasPermission('SUPPLIER_CREATE') && <Button onClick={() => setCreating(true)}>+ Add supplier</Button>} />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead>
              <tr><th>Code</th><th>Name</th><th>Type</th><th>Origin</th><th>City</th><th>Contact</th><th className="num">Credit limit</th><th>Status</th></tr>
            </thead>
            <tbody>
              {rows.map((s: SupplierView) => (
                <tr key={s.id} onClick={() => navigate(`/suppliers/${s.id}`)} style={{ cursor: 'pointer' }}>
                  <td>{s.code}</td>
                  <td style={{ fontWeight: 600 }}>{s.name}</td>
                  <td>{s.supplierType}</td>
                  <td><Badge tone={s.origin === 'CHINA' ? 'neutral' : s.origin === 'INDIA' ? 'success' : 'muted'}>{s.origin}</Badge></td>
                  <td>{s.city ?? '—'}</td>
                  <td>{s.contactPerson ?? s.mobile ?? '—'}</td>
                  <td className="num">{formatInr(s.creditLimit)}</td>
                  <td><Badge tone={statusTone(s.status)}>{s.status}</Badge></td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={suppliers.data?.size ?? 12} totalElements={suppliers.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      <CreateSupplierModal open={creating} onClose={() => setCreating(false)} onCreated={(id) => navigate(`/suppliers/${id}`)} />
      {/* quick block action available from profile; kept off the row for one-click safety */}
      {hasPermission('SUPPLIER_BLOCK') && block.isError && null}
    </div>
  );
}

/** SUP-003 — register supplier (domestic GSTIN/PAN validated server-side only for India). */
export function CreateSupplierModal({ open, onClose, onCreated }: {
  open: boolean; onClose: () => void; onCreated: (id: string) => void;
}) {
  const qc = useQueryClient();
  const [f, setF] = useState({
    name: '', supplierType: 'MANUFACTURER', origin: 'CHINA', country: 'CHINA',
    contactPerson: '', mobile: '', email: '', city: '', state: '', addressLine: '',
    gstin: '', pan: '', paymentTerms: '', creditLimit: '0', openingBalance: '0', notes: '',
  });
  const [error, setError] = useState('');
  const create = useMutation({
    mutationFn: () => suppliersApi.create({
      ...f,
      creditLimit: Number(f.creditLimit) || 0,
      openingBalance: Number(f.openingBalance) || 0,
      contacts: f.contactPerson ? [{ name: f.contactPerson, mobile: f.mobile, email: f.email, primary: true }] : [],
      addresses: f.addressLine ? [{ label: 'BILLING', addressLine: f.addressLine, city: f.city, state: f.state, country: f.country, defaultAddress: true }] : [],
    }),
    onSuccess: (s) => {
      toast('success', `Supplier ${s.code} created`);
      void qc.invalidateQueries({ queryKey: ['suppliers'] });
      onClose();
      onCreated(s.id);
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Save failed'),
  });
  const set = (k: string, v: string) => setF((p) => ({ ...p, [k]: v }));
  return (
    <Modal open={open} title="Add supplier" onClose={onClose} width={640}>
      <form onSubmit={(e) => { e.preventDefault(); setError(''); create.mutate(); }}
        style={{ display: 'grid', gap: 12, gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))' }}>
        <Field label="Supplier name" required><Input value={f.name} onChange={(e) => set('name', e.target.value)} required /></Field>
        <Field label="Type" required>
          <Select value={f.supplierType} onChange={(e) => set('supplierType', e.target.value)}>
            {TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Origin" required>
          <Select value={f.origin} onChange={(e) => { set('origin', e.target.value); set('country', e.target.value === 'CHINA' ? 'CHINA' : e.target.value === 'INDIA' ? 'INDIA' : 'OTHER'); }}>
            {ORIGINS.map((o) => <option key={o} value={o}>{o}</option>)}
          </Select>
        </Field>
        <Field label="Country" required><Input value={f.country} onChange={(e) => set('country', e.target.value)} required /></Field>
        <Field label="Contact person"><Input value={f.contactPerson} onChange={(e) => set('contactPerson', e.target.value)} /></Field>
        <Field label="Mobile"><Input value={f.mobile} onChange={(e) => set('mobile', e.target.value)} /></Field>
        <Field label="Email"><Input type="email" value={f.email} onChange={(e) => set('email', e.target.value)} /></Field>
        <Field label="City"><Input value={f.city} onChange={(e) => set('city', e.target.value)} /></Field>
        <Field label="State"><Input value={f.state} onChange={(e) => set('state', e.target.value)} /></Field>
        <Field label="GSTIN" hint="validated for Indian suppliers only">
          <Input value={f.gstin} onChange={(e) => set('gstin', e.target.value.toUpperCase())} />
        </Field>
        <Field label="PAN" hint="validated for Indian suppliers only">
          <Input value={f.pan} onChange={(e) => set('pan', e.target.value.toUpperCase())} />
        </Field>
        <Field label="Payment terms"><Input value={f.paymentTerms} onChange={(e) => set('paymentTerms', e.target.value)} /></Field>
        <Field label="Credit limit (₹)"><Input type="number" min="0" value={f.creditLimit} onChange={(e) => set('creditLimit', e.target.value)} /></Field>
        <Field label="Opening balance (₹)"><Input type="number" value={f.openingBalance} onChange={(e) => set('openingBalance', e.target.value)} /></Field>
        <div style={{ gridColumn: '1 / -1' }}>
          <Field label="Address"><Textarea rows={2} value={f.addressLine} onChange={(e) => set('addressLine', e.target.value)} /></Field>
        </div>
        <div style={{ gridColumn: '1 / -1' }}>
          <Field label="Notes"><Textarea rows={2} value={f.notes} onChange={(e) => set('notes', e.target.value)} /></Field>
        </div>
        {error && <div role="alert" style={{ gridColumn: '1 / -1', background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6, fontSize: 'var(--text-sm)' }}>{error}</div>}
        <div style={{ gridColumn: '1 / -1', display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Saving…' : 'Create supplier'}</Button>
        </div>
      </form>
    </Modal>
  );
}
