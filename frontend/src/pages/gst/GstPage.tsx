import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { gstApi } from '../../api/gst';
  import type { ProfileView, ReturnPeriodView } from '../../api/gst';
import { formatInr } from '../../lib/format';

/** Phase 8 — GST & Tax Management (tabbed). No fake GSTINs, IRNs or EWB numbers. */
export default function GstPage() {
  const [tab, setTab] = useState<Tab>('dashboard');
  const tabs: Tab[] = ['dashboard', 'configuration', 'hsn & rates', 'purchases & itc', 'returns', '2b reconciliation', 'e-invoice & e-way', 'compliance'];
  return (
    <div className="page">
      <PageHeader title="GST" subtitle="India GST compliance — format validation is not registration verification; returns are preparation, not filing" />
      <div className="card" style={{ display: 'flex', gap: 6, marginBottom: 12, flexWrap: 'wrap' }}>
        {tabs.map((t) => (
          <Button key={t} small variant={tab === t ? 'primary' : 'ghost'} onClick={() => setTab(t)}>
            {t.toUpperCase()}
          </Button>
        ))}
      </div>
      {tab === 'dashboard' && <Dashboard />}
      {tab === 'configuration' && <Configuration />}
      {tab === 'hsn & rates' && <HsnRates />}
      {tab === 'purchases & itc' && <Purchases />}
      {tab === 'returns' && <Returns />}
      {tab === '2b reconciliation' && <TwoB />}
      {tab === 'e-invoice & e-way' && <Portal />}
      {tab === 'compliance' && <Compliance />}
    </div>
  );
}

type Tab = 'dashboard' | 'configuration' | 'hsn & rates' | 'purchases & itc' | 'returns'
  | '2b reconciliation' | 'e-invoice & e-way' | 'compliance';

const money = (v: unknown) => formatInr(Number(v ?? 0));
const today = () => new Date().toISOString().slice(0, 10);
const fyStart = () => {
  const d = new Date();
  const y = d.getMonth() + 1 >= 4 ? d.getFullYear() : d.getFullYear() - 1;
  return `${y}-04-01`;
};
const thisPeriod = () => today().slice(0, 7);

function Dashboard() {
  const [range, setRange] = useState({ from: fyStart(), to: today() });
  const dash = useQuery({ queryKey: ['gst-dash', range], queryFn: () => gstApi.dashboard(range.from, range.to) });
  if (dash.isLoading) return <Spinner />;
  if (dash.isError) return <ErrorState message={(dash.error as Error).message} />;
  const d = dash.data!;
  const cards: [string, unknown, string?][] = [
    ['Total taxable sales', d['totalTaxableSales']],
    ['Output CGST', d['outputCgst']], ['Output SGST', d['outputSgst']], ['Output IGST', d['outputIgst']],
    ['Total ITC', d['totalItc']], ['Eligible ITC', d['eligibleItc'], 'reviewed'],
    ['ITC pending verification', d['pendingVerificationItc'], 'not claimable yet'],
    ['Net tax liability (calculated)', d['netTaxLiabilityCalculated'], 'calculated ≠ paid'],
    ['Tax paid', d['taxPaid'], 'only explicit payment records'],
  ];
  const reg = d['registration'] as { gstin: string; verificationStatus: string } | null;
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="From"><Input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} /></Field>
        <Field label="To"><Input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} /></Field>
        {reg && <div style={{ marginLeft: 'auto', fontSize: 'var(--text-sm)' }}>
          Default registration <b>{reg.gstin}</b>{' '}
          <Badge tone={reg.verificationStatus === 'VERIFIED' ? 'success' : 'warning'}>
            {reg.verificationStatus.replaceAll('_', ' ')}</Badge>
        </div>}
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 8 }}>
        {cards.map(([label, v, note]) => (
          <div key={label} className="card" style={{ padding: '10px 12px' }}>
            <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{label}</div>
            <div style={{ fontWeight: 700 }}>{money(v)}</div>
            {note && <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{note}</div>}
          </div>
        ))}
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 10 }}>
        <div>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>Return preparation status</h3>
          {((d['returnStatuses'] ?? []) as { returnType: string; period: string; status: string }[]).length === 0
            && <EmptyState title="No return periods yet" />}
          <TableWrap>
            <table className="erp-table"><tbody>
              {((d['returnStatuses'] ?? []) as { returnType: string; period: string; status: string }[]).map((r) => (
                <tr key={r.returnType + r.period}><td>{r.returnType} {r.period}</td>
                  <td><Badge tone={r.status === 'FILED' ? 'success' : 'muted'}>{r.status}</Badge></td></tr>
              ))}
            </tbody></table>
          </TableWrap>
        </div>
        <div>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>GSTR-2B reconciliation</h3>
          <TableWrap>
            <table className="erp-table"><tbody>
              {((d['reconciliation'] ?? []) as { period: string; match_status: string; rows: number }[]).map((r, i) => (
                <tr key={i}><td>{r.period}</td><td>{r.match_status}</td><td>{r.rows}</td></tr>
              ))}
            </tbody></table>
          </TableWrap>
        </div>
      </div>
    </div>
  );
}

function Configuration() {
  const qc = useQueryClient();
  const cfg = useQuery({ queryKey: ['gst-config'], queryFn: gstApi.configuration });
  const [adding, setAdding] = useState(false);
  const invalidate = () => void qc.invalidateQueries({ queryKey: ['gst-config'] });
  if (cfg.isLoading) return <Spinner />;
  if (cfg.isError) return <ErrorState message={(cfg.error as Error).message} />;
  const c = cfg.data!;
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <ProfileForm profile={c.profile} onSaved={invalidate} />
      <div>
        <div style={{ display: 'flex', gap: 8, marginBottom: 6, alignItems: 'center' }}>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: 0 }}>GST registrations</h3>
          <Button small onClick={() => setAdding(true)}>+ Add registration</Button>
        </div>
        {c.registrations.length === 0 && <EmptyState title="No GSTIN registered — format validation happens on entry; verification is separate" />}
        {c.registrations.length > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>GSTIN</th><th>Legal name</th><th>Type</th><th>State</th><th>Verification</th><th></th></tr></thead>
              <tbody>
                {c.registrations.map((r) => (
                  <tr key={r.id}>
                    <td style={{ fontWeight: 600 }}>{r.gstin}</td>
                    <td>{r.legalName ?? '—'}</td>
                    <td><Badge tone="muted">{r.registrationType}</Badge></td>
                    <td>{r.stateCode ?? '—'}</td>
                    <td><Badge tone={r.verificationStatus === 'VERIFIED' ? 'success' : r.verificationStatus === 'FORMAT_VALIDATED' ? 'warning' : 'muted'}>
                      {r.verificationStatus.replaceAll('_', ' ')}</Badge></td>
                    <td>{r.verificationStatus !== 'VERIFIED' && (
                      <Button small variant="ghost" onClick={() => {
                        const ref = window.prompt('Official verification confirmation reference (required — never fabricate):');
                        if (ref) gstApi.setVerification(r.id, { status: 'VERIFIED', note: ref })
                          .then(() => { toast('success', 'Verified (attested)'); invalidate(); })
                          .catch((e) => toast('error', e instanceof Error ? e.message : 'Failed'));
                      }}>Mark verified</Button>
                    )}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
        )}
      </div>
      <div>
        <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>GST account mappings (Phase 7 chart)</h3>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Key</th><th>Account code</th></tr></thead>
            <tbody>{c.accountMappings.map((m) => (
              <tr key={m.mappingKey}><td>{m.mappingKey}</td><td style={{ fontWeight: 600 }}>{m.accountCode}</td></tr>
            ))}</tbody>
          </table>
        </TableWrap>
      </div>
      {adding && <NewRegistration onClose={() => setAdding(false)} onSaved={() => { setAdding(false); invalidate(); }} />}
    </div>
  );
}

function ProfileForm({ profile, onSaved }: { profile: ProfileView; onSaved: () => void }) {
  const [form, setForm] = useState({
    legalName: profile.legalName ?? '', tradeName: profile.tradeName ?? '',
    pan: profile.pan ?? '', state: profile.state ?? '',
    stateCode: profile.stateCode ?? '', registeredAddress: '',
    principalPlace: '',
    returnFrequency: profile.returnFrequency,
    einvoiceApplicable: profile.einvoiceApplicable,
    ewaybillApplicable: profile.ewaybillApplicable,
  });
  const save = useMutation({
    mutationFn: () => gstApi.updateProfile(form),
    onSuccess: () => { toast('success', 'GST profile saved'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <div className="card" style={{ padding: 12 }}>
      <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 8px' }}>Company GST profile</h3>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Field label="Legal name"><Input value={form.legalName} onChange={(e) => setForm({ ...form, legalName: e.target.value })} /></Field>
        <Field label="Trade name"><Input value={form.tradeName} onChange={(e) => setForm({ ...form, tradeName: e.target.value })} /></Field>
        <Field label="PAN"><Input value={form.pan} onChange={(e) => setForm({ ...form, pan: e.target.value })} /></Field>
        <Field label="State"><Input value={form.state} onChange={(e) => setForm({ ...form, state: e.target.value })} /></Field>
        <Field label="State code"><Input value={form.stateCode} onChange={(e) => setForm({ ...form, stateCode: e.target.value })} /></Field>
        <Field label="Return frequency">
          <Select value={form.returnFrequency} onChange={(e) => setForm({ ...form, returnFrequency: e.target.value })}>
            {['MONTHLY', 'QUARTERLY', 'QRMP'].map((f) => <option key={f}>{f}</option>)}
          </Select>
        </Field>
        <Field label="E-invoice applicable">
          <Select value={String(form.einvoiceApplicable)} onChange={(e) => setForm({ ...form, einvoiceApplicable: e.target.value === 'true' })}>
            <option value="false">No</option><option value="true">Yes</option>
          </Select>
        </Field>
        <Field label="E-way bill applicable">
          <Select value={String(form.ewaybillApplicable)} onChange={(e) => setForm({ ...form, ewaybillApplicable: e.target.value === 'true' })}>
            <option value="false">No</option><option value="true">Yes</option>
          </Select>
        </Field>
      </div>
      <div style={{ marginTop: 8 }}><Button onClick={() => save.mutate()} disabled={save.isPending}>Save profile</Button></div>
    </div>
  );
}

function NewRegistration({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({ gstin: '', legalName: '', tradeName: '', registrationType: 'REGULAR', state: '', address: '', registrationDate: today() });
  const save = useMutation({
    mutationFn: () => gstApi.addRegistration(form),
    onSuccess: () => { toast('success', 'Registration added (format validated — not verified)'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Add GST registration" onClose={onClose}>
      <Field label="GSTIN (validated with checksum on entry)">
        <Input value={form.gstin} onChange={(e) => setForm({ ...form, gstin: e.target.value.toUpperCase() })} placeholder="29ABCDE1234F1Z5" /></Field>
      <Field label="Legal name"><Input value={form.legalName} onChange={(e) => setForm({ ...form, legalName: e.target.value })} /></Field>
      <Field label="Trade name"><Input value={form.tradeName} onChange={(e) => setForm({ ...form, tradeName: e.target.value })} /></Field>
      <Field label="Registration type">
        <Select value={form.registrationType} onChange={(e) => setForm({ ...form, registrationType: e.target.value })}>
          {['REGULAR', 'COMPOSITION', 'UNREGISTERED', 'CONSUMER', 'OTHER'].map((t) => <option key={t}>{t}</option>)}
        </Select>
      </Field>
      <Field label="State"><Input value={form.state} onChange={(e) => setForm({ ...form, state: e.target.value })} /></Field>
      <Field label="Registered address"><Input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending}>Add</Button>
      </div>
    </Modal>
  );
}

function HsnRates() {
  const qc = useQueryClient();
  const [q, setQ] = useState('');
  const [addingHsn, setAddingHsn] = useState(false);
  const [addingRate, setAddingRate] = useState(false);
  const hsn = useQuery({ queryKey: ['gst-hsn', q], queryFn: () => gstApi.hsn(q) });
  const rates = useQuery({ queryKey: ['gst-rates'], queryFn: gstApi.rates });
  const missing = useQuery({ queryKey: ['gst-missing-hsn'], queryFn: gstApi.missingHsn });
  const act = useMutation({
    mutationFn: ({ id, action }: { id: string; action: string }) => action === 'approve'
      ? gstApi.approveRate(id) : action === 'submit' ? gstApi.submitRate(id) : gstApi.disableRate(id, 'disabled by operator'),
    onSuccess: (_r, v) => { toast('success', `Rate ${v.action}`); void qc.invalidateQueries({ queryKey: ['gst-rates'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const invalidate = () => { void qc.invalidateQueries({ queryKey: ['gst-hsn'] }); void qc.invalidateQueries({ queryKey: ['gst-missing-hsn'] }); };
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div>
        <div style={{ display: 'flex', gap: 8, marginBottom: 6, alignItems: 'center' }}>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: 0 }}>HSN master</h3>
          <Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="search…" style={{ maxWidth: 200 }} />
          <Button small onClick={() => setAddingHsn(true)}>+ HSN</Button>
        </div>
        {(hsn.data ?? []).length === 0 && <EmptyState title="HSN master is empty — codes are entered from official tariff classification" />}
        {(hsn.data ?? []).length > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Code</th><th>Description</th><th>Category</th><th>Status</th></tr></thead>
              <tbody>{(hsn.data ?? []).map((h) => (
                <tr key={h.id}><td style={{ fontWeight: 600 }}>{h.code}</td><td>{h.description}</td>
                  <td>{h.category ?? '—'}</td><td><Badge tone="muted">{h.verificationStatus}</Badge></td></tr>
              ))}</tbody>
            </table>
          </TableWrap>
        )}
      </div>
      <div>
        <div style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: 0 }}>GST rate rules (effective-dated, approval required)</h3>
          <Button small onClick={() => setAddingRate(true)}>+ Rate rule</Button>
        </div>
        {(rates.data ?? []).length === 0 && <EmptyState title="No rate rules configured — the tax engine refuses to post unconfigured rates" />}
        {(rates.data ?? []).length > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Name</th><th>CGST</th><th>SGST</th><th>IGST</th><th>Cess</th><th>Effective</th><th>Status</th><th></th></tr></thead>
              <tbody>{(rates.data ?? []).map((r) => (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.name}</td>
                  <td>{r.cgstPct}%</td><td>{r.sgstPct}%</td><td>{r.igstPct}%</td><td>{r.cessPct}%</td>
                  <td>{r.effectiveFrom} → {r.effectiveUntil ?? '—'}</td>
                  <td><Badge tone={r.status === 'APPROVED' || r.status === 'ACTIVE' ? 'success' : r.status === 'PENDING_APPROVAL' ? 'warning' : 'muted'}>{r.status}</Badge></td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    {r.status === 'DRAFT' && <Button small onClick={() => act.mutate({ id: r.id, action: 'submit' })}>Submit</Button>}{' '}
                    {r.status === 'PENDING_APPROVAL' && <Button small onClick={() => act.mutate({ id: r.id, action: 'approve' })}>Approve</Button>}{' '}
                    {(r.status === 'APPROVED' || r.status === 'ACTIVE') && <Button small variant="ghost" onClick={() => act.mutate({ id: r.id, action: 'disable' })}>Disable</Button>}
                  </td>
                </tr>
              ))}</tbody>
            </table>
          </TableWrap>
        )}
      </div>
      <div>
        <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>Missing HSN report (active products without classification)</h3>
        {(missing.data ?? []).length === 0 ? <EmptyState title="All active products classified" /> : (
          <TableWrap>
            <table className="erp-table"><tbody>
              {(missing.data ?? []).map((p) => <tr key={p.id}><td style={{ fontWeight: 600 }}>{p.code}</td><td>{p.name}</td></tr>)}
            </tbody></table>
          </TableWrap>
        )}
      </div>
      {addingHsn && <NewHsn onClose={() => setAddingHsn(false)} onSaved={() => { setAddingHsn(false); invalidate(); }} />}
      {addingRate && <NewRate onClose={() => setAddingRate(false)} onSaved={() => { setAddingRate(false); void qc.invalidateQueries({ queryKey: ['gst-rates'] }); }} />}
    </div>
  );
}

function NewHsn({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({ code: '', description: '', category: '', sourceReference: '' });
  const save = useMutation({
    mutationFn: () => gstApi.createHsn(form),
    onSuccess: () => { toast('success', 'HSN added (format validated)'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Add HSN code" onClose={onClose}>
      <Field label="HSN code (4/6/8 digits)"><Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} /></Field>
      <Field label="Description"><Input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
      <Field label="Category"><Input value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} /></Field>
      <Field label="Source reference (official notification reference)"><Input value={form.sourceReference} onChange={(e) => setForm({ ...form, sourceReference: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending}>Add</Button>
      </div>
    </Modal>
  );
}

function NewRate({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({
    name: '', taxCategory: 'GST_12', cgstPct: '6', sgstPct: '6', igstPct: '12', cessPct: '0',
    supplyType: 'ANY', taxTreatment: 'STANDARD', effectiveFrom: today(), effectiveUntil: '', sourceReference: '',
  });
  const save = useMutation({
    mutationFn: () => gstApi.createRate(form),
    onSuccess: () => { toast('success', 'Rate rule created (draft — submit for approval)'); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New GST rate rule" onClose={onClose} >
      <Field label="Name"><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Footwear ≤ ₹1000" /></Field>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="CGST %"><Input value={form.cgstPct} onChange={(e) => setForm({ ...form, cgstPct: e.target.value })} /></Field>
        <Field label="SGST %"><Input value={form.sgstPct} onChange={(e) => setForm({ ...form, sgstPct: e.target.value })} /></Field>
        <Field label="IGST %"><Input value={form.igstPct} onChange={(e) => setForm({ ...form, igstPct: e.target.value })} /></Field>
        <Field label="Cess %"><Input value={form.cessPct} onChange={(e) => setForm({ ...form, cessPct: e.target.value })} /></Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Supply type">
          <Select value={form.supplyType} onChange={(e) => setForm({ ...form, supplyType: e.target.value })}>
            {['ANY', 'INTRA', 'INTER'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Treatment">
          <Select value={form.taxTreatment} onChange={(e) => setForm({ ...form, taxTreatment: e.target.value })}>
            {['STANDARD', 'EXEMPT', 'NIL', 'ZERO_RATED', 'RCM'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Effective from"><Input type="date" value={form.effectiveFrom} onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })} /></Field>
        <Field label="Effective until (optional)"><Input type="date" value={form.effectiveUntil} onChange={(e) => setForm({ ...form, effectiveUntil: e.target.value })} /></Field>
      </div>
      <Field label="Source reference (official notification — required by policy)"><Input value={form.sourceReference} onChange={(e) => setForm({ ...form, sourceReference: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending || !form.name}>Create draft</Button>
      </div>
    </Modal>
  );
}

function Purchases() {
  const [period, setPeriod] = useState(thisPeriod());
  const purchases = useQuery({ queryKey: ['gst-purchases', period], queryFn: () => gstApi.purchaseRegister(period) });
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
        <Field label="Return period"><Input value={period} onChange={(e) => setPeriod(e.target.value)} placeholder="2026-12" /></Field>
      </div>
      {purchases.isLoading && <Spinner />}
      {(purchases.data ?? []).length === 0 && !purchases.isLoading
        && <EmptyState title="No purchase records — supplier invoices with a preserved tax breakdown create ITC records (never auto-eligible)" />}
      {(purchases.data ?? []).length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Supplier GSTIN</th><th>Invoice</th><th>Date</th><th>Taxable</th><th>CGST</th><th>SGST</th><th>IGST</th><th>ITC</th><th>2B recon</th></tr></thead>
            <tbody>{(purchases.data ?? []).map((p) => (
              <tr key={p.id}>
                <td>{p.supplierGstin ?? '—'}</td>
                <td style={{ fontWeight: 600 }}>{p.supplierInvoiceNo}</td>
                <td>{p.supplierInvoiceDate}</td>
                <td>{money(p.taxableValue)}</td>
                <td>{money(p.cgst)}</td><td>{money(p.sgst)}</td><td>{money(p.igst)}</td>
                <td><Badge tone={p.itcEligibility === 'ELIGIBLE' ? 'success' : p.itcEligibility === 'PENDING_VERIFICATION' ? 'warning' : 'muted'}>{p.itcEligibility}</Badge></td>
                <td><Badge tone={p.reconStatus === 'MATCHED' ? 'success' : 'muted'}>{p.reconStatus}</Badge></td>
              </tr>
            ))}</tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}

function Returns() {
  const qc = useQueryClient();
  const [period, setPeriod] = useState(thisPeriod());
  const returns = useQuery({ queryKey: ['gst-returns'], queryFn: gstApi.returns });
  const prepare = useMutation({
    mutationFn: () => gstApi.prepare('GSTR1', period),
    onSuccess: (r) => {
      const findings = (r as { findings?: unknown[] }).findings ?? [];
      toast(findings.length === 0 ? 'success' : 'error',
        `GSTR-1 prepared — ${findings.length} validation finding(s)`);
      void qc.invalidateQueries({ queryKey: ['gst-returns'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const act = useMutation({
    mutationFn: async ({ id, action, ref }: { id: string; action: string; ref?: string }): Promise<ReturnPeriodView> => action === 'approve'
      ? await gstApi.approveReturn(id) : action === 'export' ? await gstApi.exportReturn(id) as unknown as ReturnPeriodView
        : await gstApi.fileConfirmation(id, { confirmationRef: ref ?? '', withError: false }),
    onSuccess: (_r, v) => { toast('success', `Return ${v.action}`); void qc.invalidateQueries({ queryKey: ['gst-returns'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = returns.data ?? [];
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <Field label="Period"><Input value={period} onChange={(e) => setPeriod(e.target.value)} placeholder="2026-12" /></Field>
        <Button onClick={() => prepare.mutate()} disabled={prepare.isPending}>Prepare GSTR-1</Button>
        <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
          Preparation builds data from posted snapshots — it is not filing.
        </span>
      </div>
      {rows.length === 0 && !returns.isLoading && <EmptyState title="No return periods" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Type</th><th>Period</th><th>Status</th><th>Filing ref</th><th></th></tr></thead>
            <tbody>{rows.map((r) => (
              <tr key={r.id}>
                <td style={{ fontWeight: 600 }}>{r.returnType} {r.period}</td>
                <td><Badge tone={r.status === 'FILED' ? 'success' : r.status.includes('FAILED') || r.status.includes('ERROR') ? 'danger' : 'muted'}>{r.status}</Badge></td>
                <td>{r.filingConfirmationRef ?? '—'}</td>
                <td style={{ whiteSpace: 'nowrap' }}>
                  {(r.status === 'READY_FOR_REVIEW' || r.status === 'VALIDATION_FAILED') && <Button small onClick={() => act.mutate({ id: r.id, action: 'approve' })}>Approve</Button>}{' '}
                  {r.status === 'APPROVED' && <Button small onClick={() => act.mutate({ id: r.id, action: 'export' })}>Export</Button>}{' '}
                  {r.status === 'EXPORTED' && <Button small variant="ghost" onClick={() => {
                    const ref = window.prompt('Official filing confirmation reference (never fabricate):');
                    if (ref) act.mutate({ id: r.id, action: 'file', ref });
                  }}>Record filing</Button>}
                </td>
              </tr>
            ))}</tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}

function TwoB() {
  const qc = useQueryClient();
  const [period, setPeriod] = useState(thisPeriod());
  const recon = useQuery({ queryKey: ['gst-2b', period], queryFn: () => gstApi.reconciliation(period) });
  const [importing, setImporting] = useState(false);
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
        <Field label="Period"><Input value={period} onChange={(e) => setPeriod(e.target.value)} /></Field>
        <Button onClick={() => setImporting(true)}>Import GSTR-2B (JSON)</Button>
        <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
          ITC is never claimed from unmatched records.
        </span>
      </div>
      {(recon.data ?? []).length === 0 && !recon.isLoading && <EmptyState title="No reconciliation data — import a 2B statement first" />}
      {(recon.data ?? []).length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Status</th><th>Rows</th><th>Σ value diff</th><th>Σ tax diff</th></tr></thead>
            <tbody>{(recon.data ?? []).map((r, i) => (
              <tr key={i}><td><Badge tone={r.match_status === 'MATCHED' ? 'success' : r.match_status.includes('MISSING') ? 'danger' : 'warning'}>{r.match_status}</Badge></td>
                <td>{r.rows}</td><td>{money(r.tax_diff)}</td><td>{money(r.rows)}</td></tr>
            ))}</tbody>
          </table>
        </TableWrap>
      )}
      {importing && <Import2b period={period} onClose={() => setImporting(false)}
        onSaved={() => { setImporting(false); void qc.invalidateQueries({ queryKey: ['gst-2b'] }); }} />}
    </div>
  );
}

function Import2b({ period, onClose, onSaved }: { period: string; onClose: () => void; onSaved: () => void }) {
  const [fileName, setFileName] = useState('gstr-2b.json');
  const [json, setJson] = useState('');
  const run = useMutation({
    mutationFn: () => gstApi.import2b({ period, fileName, rows: JSON.parse(json) }),
    onSuccess: (r) => { toast('success', `Imported ${r.rowsSaved} rows`); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Import GSTR-2B B2B rows (JSON array)" onClose={onClose} >
      <Field label="File name"><Input value={fileName} onChange={(e) => setFileName(e.target.value)} /></Field>
      <Field label="Rows JSON">
        <textarea className="input" style={{ minHeight: 160, fontFamily: 'monospace' }} value={json} onChange={(e) => setJson(e.target.value)}
          placeholder={'[{"gstin":"…","invoiceNo":"…","invoiceDate":"2026-12-05","taxableValue":10000,"igst":180}]'} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => run.mutate()} disabled={!json || run.isPending}>Import</Button>
      </div>
    </Modal>
  );
}

function Portal() {
  const qc = useQueryClient();
  const einv = useQuery({ queryKey: ['gst-einv'], queryFn: gstApi.einvoiceRegister });
  const ewb = useQuery({ queryKey: ['gst-ewb'], queryFn: gstApi.ewayRegister });
  const [genEway, setGenEway] = useState(false);
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      <div>
        <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>E-invoice register (IRP connector: NOT_CONFIGURED — IRNs only from stored official responses)</h3>
        {(einv.data ?? []).length === 0 && <EmptyState title="No e-invoice activity" />}
        {(einv.data ?? []).length > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Document</th><th>Status</th><th>IRN</th><th>Ack no.</th></tr></thead>
              <tbody>{(einv.data ?? []).map((r, i) => (
                <tr key={i}><td>{String(r['document_no'])}</td><td><Badge tone="muted">{String(r['status'])}</Badge></td>
                  <td>{String(r['irn'] ?? '—')}</td><td>{String(r['ack_no'] ?? '—')}</td></tr>
              ))}</tbody>
            </table>
          </TableWrap>
        )}
      </div>
      <div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 6 }}>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: 0 }}>E-way bill register (portal connector: NOT_CONFIGURED)</h3>
          <Button small onClick={() => setGenEway(true)}>+ Request e-way bill</Button>
        </div>
        {(ewb.data ?? []).length === 0 && <EmptyState title="No e-way bill requests" />}
        {(ewb.data ?? []).length > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead><tr><th>Doc</th><th>Value</th><th>Status</th><th>EWB no.</th></tr></thead>
              <tbody>{(ewb.data ?? []).map((r, i) => (
                <tr key={i}><td>{String(r['doc_no'] ?? '—')}</td><td>{money(r['value'])}</td>
                  <td><Badge tone={String(r['status']) === 'GENERATED' ? 'success' : 'muted'}>{String(r['status'])}</Badge></td>
                  <td>{String(r['ewb_no'] ?? '—')}</td></tr>
              ))}</tbody>
            </table>
          </TableWrap>
        )}
      </div>
      {genEway && <NewEway onClose={() => setGenEway(false)} onSaved={() => { setGenEway(false); void qc.invalidateQueries({ queryKey: ['gst-ewb'] }); }} />}
    </div>
  );
}

function NewEway({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({ docType: 'TAX_INVOICE', docNo: '', docDate: today(), fromGstin: '', toGstin: '', fromLocation: '', toLocation: '', goodsDescription: '', value: '', qty: '', distanceKm: '10' });
  const save = useMutation({
    mutationFn: () => gstApi.ewayGenerate(form),
    onSuccess: (r) => { toast(r.status === 'ELIGIBLE' ? 'info' : 'error', r.message ?? r.status); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Request e-way bill" onClose={onClose}>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="Doc no"><Input value={form.docNo} onChange={(e) => setForm({ ...form, docNo: e.target.value })} /></Field>
        <Field label="Value (₹)"><Input value={form.value} onChange={(e) => setForm({ ...form, value: e.target.value })} /></Field>
        <Field label="Qty"><Input value={form.qty} onChange={(e) => setForm({ ...form, qty: e.target.value })} /></Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="From GSTIN"><Input value={form.fromGstin} onChange={(e) => setForm({ ...form, fromGstin: e.target.value })} /></Field>
        <Field label="To GSTIN"><Input value={form.toGstin} onChange={(e) => setForm({ ...form, toGstin: e.target.value })} /></Field>
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <Field label="From location"><Input value={form.fromLocation} onChange={(e) => setForm({ ...form, fromLocation: e.target.value })} /></Field>
        <Field label="To location"><Input value={form.toLocation} onChange={(e) => setForm({ ...form, toLocation: e.target.value })} /></Field>
      </div>
      <Field label="Goods description"><Input value={form.goodsDescription} onChange={(e) => setForm({ ...form, goodsDescription: e.target.value })} /></Field>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', marginTop: 10 }}>
        <Button variant="ghost" onClick={onClose}>Cancel</Button>
        <Button onClick={() => save.mutate()} disabled={save.isPending || !form.docNo}>Request</Button>
      </div>
    </Modal>
  );
}

function Compliance() {
  const qc = useQueryClient();
  const [period, setPeriod] = useState(thisPeriod());
  const issues = useQuery({ queryKey: ['gst-issues'], queryFn: () => gstApi.issues() });
  const scan = useMutation({
    mutationFn: () => gstApi.scan(period),
    onSuccess: (r) => { toast(r.issuesCreated === 0 ? 'success' : 'error', `${r.issuesCreated} issue(s) found`); void qc.invalidateQueries({ queryKey: ['gst-issues'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const resolve = useMutation({
    mutationFn: ({ id, note }: { id: string; note: string }) => gstApi.resolveIssue(id, { status: 'RESOLVED', note }),
    onSuccess: () => { toast('success', 'Issue resolved'); void qc.invalidateQueries({ queryKey: ['gst-issues'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = issues.data ?? [];
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      <div className="card" style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
        <Field label="Period"><Input value={period} onChange={(e) => setPeriod(e.target.value)} /></Field>
        <Button onClick={() => scan.mutate()} disabled={scan.isPending}>Scan period</Button>
        <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
          The scanner records issues — it never rewrites tax values to hide errors.
        </span>
      </div>
      {rows.length === 0 && !issues.isLoading && <EmptyState title="No open compliance issues" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Severity</th><th>Type</th><th>Source</th><th>Description</th><th>Suggested resolution</th><th></th></tr></thead>
            <tbody>{rows.map((i) => (
              <tr key={i.id}>
                <td><Badge tone={i.severity === 'CRITICAL' || i.severity === 'HIGH' ? 'danger' : 'warning'}>{i.severity}</Badge></td>
                <td>{i.issueType}</td>
                <td>{i.sourceRef ?? '—'}</td>
                <td style={{ maxWidth: 260 }}>{i.description}</td>
                <td style={{ maxWidth: 220 }}>{i.suggestedResolution ?? '—'}</td>
                <td><Button small variant="ghost" onClick={() => {
                  const note = window.prompt('Resolution note (required, audited):');
                  if (note) resolve.mutate({ id: i.id, note });
                }}>Resolve</Button></td>
              </tr>
            ))}</tbody>
          </table>
        </TableWrap>
      )}
    </div>
  );
}
