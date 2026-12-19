import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Textarea, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type CustomerView, type CreditView, type CustomerUpsert } from '../../api/wholesale';
import { gelaxApi } from '../../api/gelax';
import { formatInr } from '../../lib/format';

/** WHO-002 customer directory + WHO-003 profile + WHO-004 credit settings. */
export default function CustomersPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<CustomerView | 'new' | null>(null);
  const [creditFor, setCreditFor] = useState<string | null>(null);
  const [profileFor, setProfileFor] = useState<string | null>(null);

  const categories = useQuery({ queryKey: ['ws-categories'], queryFn: wholesaleApi.categories });
  const customers = useQuery({
    queryKey: ['ws-customers', q, status, page],
    queryFn: () => wholesaleApi.customers({ q, status, page, size: 15 }),
  });

  const rows = customers.data?.content ?? [];
  return (
    <div className="page">
      <PageHeader
        title="Customers"
        subtitle="B2B directory — profiles, categories, salesperson and credit configuration"
        actions={hasPermission('CUSTOMER_CREATE') && <Button onClick={() => setEditing('new')}>+ New customer</Button>}
      />
      <div className="card" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
        <Field label="Search"><Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="name / code / mobile" /></Field>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>{['ACTIVE', 'INACTIVE', 'ON_HOLD', 'BLOCKED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
      </div>
      {customers.isLoading && <Spinner />}
      {customers.isError && <ErrorState message={(customers.error as Error).message} />}
      {rows.length === 0 && !customers.isLoading && !customers.isError && (
        <EmptyState title="No customers yet" description="Create your first B2B customer to start wholesaling." />
      )}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Business</th><th>Mobile</th><th>Category</th><th className="num">Credit limit</th><th>Credit</th><th>Status</th><th>Salesperson</th><th></th></tr></thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id} onClick={() => setEditing(c)} style={{ cursor: 'pointer' }}>
                  <td style={{ fontWeight: 600 }}>{c.code}</td>
                  <td>{c.businessName}</td>
                  <td>{c.mobile}</td>
                  <td><Badge tone="muted">{c.categoryName}</Badge></td>
                  <td className="num">{formatInr(c.creditLimit)}</td>
                  <td><Badge tone={c.creditStatus === 'ACTIVE' ? 'success' : c.creditStatus === 'NOT_ENABLED' ? 'muted' : 'warning'}>{c.creditStatus.replaceAll('_', ' ')}</Badge></td>
                  <td><Badge tone={c.status === 'ACTIVE' ? 'success' : c.status === 'BLOCKED' ? 'danger' : 'warning'}>{c.status.replaceAll('_', ' ')}</Badge></td>
                  <td>{c.salespersonName ?? '—'}</td>
                  <td onClick={(e) => e.stopPropagation()} style={{ display: 'flex', gap: 6 }}>
                    <Button small variant="ghost" onClick={() => setProfileFor(c.id)}>Profile</Button>
                    {hasPermission('CREDIT_VIEW') && <Button small variant="secondary" onClick={() => setCreditFor(c.id)}>Credit</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={customers.data?.size ?? 15} totalElements={customers.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}

      {editing && (
        <CustomerModal categories={categories.data ?? []} existing={editing === 'new' ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); void qc.invalidateQueries({ queryKey: ['ws-customers'] }); }} />
      )}
      {creditFor && <CreditModal customerId={creditFor} onClose={() => setCreditFor(null)} />}
      {profileFor && <CustomerProfileModal customerId={profileFor} onClose={() => setProfileFor(null)} />}
    </div>
  );
}

function emptyForm(categories: { id: string; code: string; name: string }[]): CustomerUpsert & { categoryId: string } {
  const defaultCat = categories.find((c) => c.code === 'WHOLESALE') ?? categories[0];
  return { businessName: '', mobile: '', code: '', categoryId: defaultCat?.id ?? '', creditLimit: 0, creditPeriodDays: 0, creditStatus: 'NOT_ENABLED', status: 'ACTIVE' } as CustomerUpsert & { categoryId: string };
}

export function CustomerModal({ categories, existing, onClose, onSaved }: {
  categories: { id: string; code: string; name: string }[];
  existing: CustomerView | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { hasPermission } = useAuth();
  const [f, setF] = useState<CustomerUpsert & { categoryId: string }>(() => existing
    ? { ...existing } as CustomerUpsert & { categoryId: string }
    : emptyForm(categories));
  const set = (patch: Partial<CustomerUpsert>) => setF((p) => ({ ...p, ...patch }));
  const save = useMutation({
    mutationFn: () => existing
      ? wholesaleApi.updateCustomer(existing.id, f)
      : wholesaleApi.createCustomer(f),
    onSuccess: () => { toast('success', existing ? 'Customer updated' : 'Customer created'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const ro = !!existing && !hasPermission('CUSTOMER_EDIT');
  return (
    <Modal open title={existing ? `Edit ${existing.businessName}` : 'New customer'} onClose={onClose} width={720}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate(); }} style={{ display: 'grid', gap: 10, gridTemplateColumns: '1fr 1fr' }}>
        <Field label="Customer code" required><Input value={f.code ?? ''} disabled={!!existing || ro} onChange={(e) => set({ code: e.target.value.toUpperCase() })} /></Field>
        <Field label="Business name" required><Input value={f.businessName} disabled={ro} onChange={(e) => set({ businessName: e.target.value })} /></Field>
        <Field label="Contact person"><Input value={f.contactPerson ?? ''} disabled={ro} onChange={(e) => set({ contactPerson: e.target.value })} /></Field>
        <Field label="Mobile" required><Input value={f.mobile} disabled={ro} onChange={(e) => set({ mobile: e.target.value })} /></Field>
        <Field label="Email"><Input type="email" value={f.email ?? ''} disabled={ro} onChange={(e) => set({ email: e.target.value })} /></Field>
        <Field label="GSTIN" hint="duplicates rejected"><Input value={f.gstin ?? ''} disabled={ro} onChange={(e) => set({ gstin: e.target.value.toUpperCase() })} /></Field>
        <Field label="Category" required>
          <Select value={f.categoryId} disabled={ro} onChange={(e) => set({ categoryId: e.target.value })}>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </Select>
        </Field>
        <Field label="State" hint="drives IGST"><Input value={f.state ?? ''} disabled={ro} onChange={(e) => set({ state: e.target.value.toUpperCase() })} /></Field>
        <Field label="Billing address"><Input value={f.billingAddress ?? ''} disabled={ro} onChange={(e) => set({ billingAddress: e.target.value })} /></Field>
        <Field label="Shipping address"><Input value={f.shippingAddress ?? ''} disabled={ro} onChange={(e) => set({ shippingAddress: e.target.value })} /></Field>
        <Field label="Payment terms"><Input value={f.paymentTerms ?? ''} disabled={ro} onChange={(e) => set({ paymentTerms: e.target.value })} /></Field>
        <Field label="Status">
          <Select value={f.status ?? 'ACTIVE'} disabled={ro || !hasPermission('CUSTOMER_BLOCK')}
            onChange={(e) => set({ status: e.target.value })}>
            {['ACTIVE', 'INACTIVE', 'ON_HOLD', 'BLOCKED'].map((s) => <option key={s}>{s}</option>)}
          </Select>
        </Field>
        <div style={{ gridColumn: '1 / -1', display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={save.isPending || ro}>{save.isPending ? 'Saving…' : 'Save customer'}</Button>
        </div>
      </form>
    </Modal>
  );
}

/** WHO-004 credit settings + exposure dashboard. */
export function CreditModal({ customerId, onClose }: { customerId: string; onClose: () => void }) {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const credit = useQuery({ queryKey: ['ws-credit', customerId], queryFn: () => wholesaleApi.credit(customerId) });
  const [limit, setLimit] = useState('');
  const [period, setPeriod] = useState('');
  const [creditStatus, setCreditStatus] = useState('');

  const save = useMutation({
    mutationFn: () => wholesaleApi.updateCredit(customerId, {
      creditLimit: limit === '' ? undefined : Number(limit),
      creditPeriodDays: period === '' ? undefined : Number(period),
      creditStatus: creditStatus === '' ? undefined : creditStatus,
    }),
    onSuccess: () => { toast('success', 'Credit configuration saved'); void qc.invalidateQueries({ queryKey: ['ws-credit', customerId] }); void qc.invalidateQueries({ queryKey: ['ws-customers'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (credit.isLoading) return <Spinner />;
  if (credit.isError) return <ErrorState message={(credit.error as Error).message} />;
  const c = credit.data!;
  return (
    <Modal open title={`Credit — ${c.businessName}`} onClose={onClose} width={640}>
      <div style={{ display: 'grid', gap: 10 }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 8 }}>
          {[['Limit', formatInr(c.creditLimit)], ['Outstanding', formatInr(c.invoiceOutstanding)],
            ['Committed orders', formatInr(c.committedOrderExposure)], ['Available', formatInr(c.availableCredit)],
            ['Overdue', formatInr(c.overdueAmount)], ['Advances', formatInr(c.unallocatedAdvances)],
            ['Last payment', c.lastPaymentDate ?? '—'], ['Oldest invoice', c.oldestOutstandingInvoice ?? '—']].map(([l, v]) => (
            <div key={l as string} className="card" style={{ padding: '8px 12px' }}>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{l}</div>
              <div style={{ fontWeight: 700 }}>{v as string}</div>
            </div>
          ))}
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 8 }}>
          <Field label="Credit limit (₹)"><Input type="number" min="0" value={limit} disabled={!hasPermission('CREDIT_LIMIT_EDIT')} onChange={(e) => setLimit(e.target.value)} placeholder={String(c.creditLimit)} /></Field>
          <Field label="Credit period (days)"><Input type="number" min="0" max="365" value={period} disabled={!hasPermission('CREDIT_LIMIT_EDIT')} onChange={(e) => setPeriod(e.target.value)} placeholder={String(c.creditPeriodDays)} /></Field>
          <Field label="Credit status">
            <Select value={creditStatus} disabled={!hasPermission('CREDIT_LIMIT_EDIT')} onChange={(e) => setCreditStatus(e.target.value)}>
              <option value="">{c.creditStatus}</option>
              {['NOT_ENABLED', 'ACTIVE', 'ON_HOLD', 'SUSPENDED', 'BLOCKED'].map((s) => <option key={s}>{s}</option>)}
            </Select>
          </Field>
        </div>
        {hasPermission('CREDIT_LIMIT_EDIT') && <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
          <Button disabled={save.isPending} onClick={() => save.mutate()}>Save credit settings</Button>
        </div>}
        <div>
          <b style={{ fontSize: 'var(--text-sm)' }}>Approval trail</b>
          {c.approvals.length === 0 && <div style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>No credit approvals recorded.</div>}
          {c.approvals.map((a) => (
            <div key={a.id} style={{ fontSize: 'var(--text-sm)', borderBottom: '1px solid var(--border)', padding: '4px 0' }}>
              <Badge tone="muted">{a.type}</Badge> {a.reason} — {a.approvedByName} ({new Date(a.approvedAt).toLocaleString('en-IN')})
            </div>
          ))}
        </div>
      </div>
    </Modal>
  );
}

/** 360° Wholesale Customer Profile: purchase summary, wholesale & POS history. */
function CustomerProfileModal({ customerId, onClose }: { customerId: string; onClose: () => void }) {
  const profile = useQuery({
    queryKey: ['ws-profile', customerId],
    queryFn: () => gelaxApi.wholesaleCustomerProfile(customerId),
  });
  if (profile.isLoading) return <Spinner />;
  if (profile.isError) return <ErrorState message={(profile.error as Error).message} />;
  const p = profile.data!;
  const c = p.customer || {};
  const s = p.summary || {};
  const wsInvoices: any[] = p.wholesaleInvoices || [];
  const posInvoices: any[] = p.posInvoices || [];

  return (
    <Modal open title={`Wholesale Profile — ${c.business_name || 'Customer'}`} onClose={onClose} width={780}>
      <div style={{ display: 'grid', gap: 12 }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 8 }}>
          {[
            ['Total Orders', String(s.totalOrders ?? 0)],
            ['Total Purchase', formatInr(Number(s.totalPurchaseValue || 0))],
            ['Total Paid', formatInr(Number(s.totalPaidAmount || 0))],
            ['Outstanding', formatInr(Number(s.outstandingBalance || 0))],
            ['Last Purchase', s.lastPurchaseDate ? String(s.lastPurchaseDate).slice(0, 10) : '—'],
          ].map(([label, val]) => (
            <div key={label} className="card" style={{ padding: '8px 12px' }}>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
              <div style={{ fontWeight: 700 }}>{val}</div>
            </div>
          ))}
        </div>

        <div className="card" style={{ padding: 12, fontSize: 'var(--text-sm)', display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 6 }}>
          <div><strong>Contact:</strong> {c.contact_person || '—'}</div>
          <div><strong>Mobile:</strong> {c.mobile || '—'}</div>
          <div><strong>WhatsApp:</strong> {c.whatsapp_number || c.mobile || '—'} ({c.whatsapp_opt_in === false ? 'Opted Out' : 'Opted In'})</div>
          <div><strong>City / Village:</strong> {c.village || '—'} {c.state ? `, ${c.state}` : ''}</div>
          <div><strong>GSTIN:</strong> {c.gstin || '—'}</div>
          <div><strong>Status:</strong> <Badge tone={c.status === 'ACTIVE' ? 'success' : 'warning'}>{c.status || 'ACTIVE'}</Badge></div>
        </div>

        <div>
          <strong style={{ fontSize: 'var(--text-sm)' }}>Wholesale Invoices ({wsInvoices.length})</strong>
          {wsInvoices.length === 0 ? (
            <div style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)', marginTop: 4 }}>No wholesale invoices yet.</div>
          ) : (
            <table className="table" style={{ marginTop: 6 }}>
              <thead><tr><th>Invoice #</th><th>Date</th><th>Total</th><th>Paid</th><th>Status</th></tr></thead>
              <tbody>
                {wsInvoices.slice(0, 10).map((inv) => (
                  <tr key={inv.id}>
                    <td><code>{inv.invoice_no}</code></td>
                    <td>{inv.invoice_date ? String(inv.invoice_date).slice(0, 10) : '—'}</td>
                    <td>{formatInr(Number(inv.grand_total || 0))}</td>
                    <td>{formatInr(Number(inv.paid_amount || 0))}</td>
                    <td><Badge tone={inv.status === 'PAID' ? 'success' : 'warning'}>{inv.status}</Badge></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {posInvoices.length > 0 && (
          <div>
            <strong style={{ fontSize: 'var(--text-sm)' }}>POS / Channel Purchases ({posInvoices.length})</strong>
            <table className="table" style={{ marginTop: 6 }}>
              <thead><tr><th>Bill #</th><th>Channel</th><th>Date</th><th>Total</th><th>Paid</th><th>Status</th></tr></thead>
              <tbody>
                {posInvoices.slice(0, 10).map((sale) => (
                  <tr key={sale.id}>
                    <td><code>{sale.bill_no}</code></td>
                    <td>{sale.sales_channel || 'POS'}</td>
                    <td>{sale.created_at ? String(sale.created_at).slice(0, 10) : '—'}</td>
                    <td>{formatInr(Number(sale.net_amount || 0))}</td>
                    <td>{formatInr(Number(sale.paid_amount || 0))}</td>
                    <td><Badge tone={sale.payment_status === 'PAID' ? 'success' : 'warning'}>{sale.payment_status || sale.status}</Badge></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </Modal>
  );
}
