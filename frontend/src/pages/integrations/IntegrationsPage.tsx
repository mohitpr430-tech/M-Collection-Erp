import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, Pagination, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { integrationsApi } from '../../api/integrations';
import { formatInr } from '../../lib/format';

/** INT-001 dashboard + INT-002..021 channels/orders/jobs/errors (tabbed). */
export default function IntegrationsPage() {
  const [tab, setTab] = useState<'dashboard' | 'channels' | 'orders' | 'jobs' | 'errors'>('dashboard');
  const tabs = ['dashboard', 'channels', 'orders', 'jobs', 'errors'] as const;
  return (
    <div className="page">
      <PageHeader title="Integrations" subtitle="Omnichannel control — the ERP stays the source of truth for products, stock and prices" />
      <div className="card" style={{ display: 'flex', gap: 6, marginBottom: 12, flexWrap: 'wrap' }}>
        {tabs.map((t) => (
          <Button key={t} small variant={tab === t ? 'primary' : 'ghost'} onClick={() => setTab(t)}>
            {t[0].toUpperCase() + t.slice(1)}
          </Button>
        ))}
      </div>
      {tab === 'dashboard' && <Dashboard />}
      {tab === 'channels' && <Channels />}
      {tab === 'orders' && <Orders />}
      {tab === 'jobs' && <Jobs />}
      {tab === 'errors' && <Errors />}
    </div>
  );
}

function Dashboard() {
  const dash = useQuery({ queryKey: ['int-dash'], queryFn: integrationsApi.dashboard, refetchInterval: 30000 });
  if (dash.isLoading) return <Spinner />;
  if (dash.isError) return <ErrorState message={(dash.error as Error).message} />;
  const d = dash.data!;
  const sections: [string, Record<string, number>][] = [
    ['Channels', d.channels ?? {}], ['Sync jobs', d.jobs ?? {}], ['Orders', d.orders ?? {}],
    ['Webhooks', d.webhooks ?? {}], ['Errors', d.errors ?? {}], ['Inventory sync', d.inventory ?? {}],
  ];
  return (
    <div style={{ display: 'grid', gap: 12 }}>
      {sections.map(([title, map]) => (
        <div key={title}>
          <h3 style={{ fontSize: 'var(--text-sm)', margin: '0 0 6px' }}>{title}</h3>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 8 }}>
            {Object.entries(map).filter(([k]) => k !== 'total').map(([k, v]) => (
              <div key={k} className="card" style={{ padding: '8px 12px' }}>
                <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>{k.replaceAll('_', ' ')}</div>
                <div style={{ fontWeight: 700 }}>{v}</div>
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}

function Channels() {
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const channels = useQuery({ queryKey: ['int-channels'], queryFn: () => integrationsApi.channels({}) });
  const test = useMutation({
    mutationFn: (id: string) => integrationsApi.testChannel(id),
    onSuccess: (r) => { toast(r.status === 'CONNECTED' ? 'success' : 'error', r.message); void qc.invalidateQueries({ queryKey: ['int-channels'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const disconnect = useMutation({
    mutationFn: (id: string) => integrationsApi.disconnect(id),
    onSuccess: () => { toast('info', 'Channel disconnected'); void qc.invalidateQueries({ queryKey: ['int-channels'] }); },
  });
  const rows = channels.data?.content ?? [];
  return (
    <>
      <div style={{ marginBottom: 10 }}>
        <Button onClick={() => setCreating(true)}>+ Add channel</Button>
      </div>
      {channels.isLoading && <Spinner />}
      {rows.length === 0 && !channels.isLoading && <EmptyState title="No channels yet" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Code</th><th>Name</th><th>Type</th><th>Auth</th><th>Connection</th><th>Last OK sync</th><th></th></tr></thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id}>
                  <td style={{ fontWeight: 600 }}>{c.code}</td>
                  <td>{c.name}</td>
                  <td><Badge tone="muted">{c.channelType}</Badge></td>
                  <td><Badge tone="muted">{c.authMethod.replaceAll('_', ' ')}</Badge></td>
                  <td><Badge tone={c.connectionStatus === 'CONNECTED' ? 'success' : c.connectionStatus === 'NOT_CONNECTED' ? 'muted' : 'danger'}>
                    {c.connectionStatus.replaceAll('_', ' ')}</Badge></td>
                  <td>{c.lastSyncOkAt ? new Date(c.lastSyncOkAt).toLocaleString('en-IN') : '—'}</td>
                  <td>
                    <Button small variant="secondary" onClick={() => test.mutate(c.id)}>Test</Button>{' '}
                    <Button small variant="ghost" onClick={() => disconnect.mutate(c.id)}>Disconnect</Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
      {creating && <NewChannel onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['int-channels'] }); }} />}
    </>
  );
}

function NewChannel({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ code: '', name: '', channelType: 'WEBSITE', authMethod: 'HMAC_WEBHOOK', baseUrl: '' });
  const [secret, setSecret] = useState('');
  const save = useMutation({
    mutationFn: async () => {
      const c = await integrationsApi.createChannel(f);
      if (secret) await integrationsApi.setCredential(c.id, { kind: 'HMAC_SECRET', secret });
      return c;
    },
    onSuccess: (c) => { toast('success', `Channel ${c.code} created — run a connection test to activate`); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="Add sales channel" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Code" required><Input value={f.code} onChange={(e) => setF({ ...f, code: e.target.value.toUpperCase() })} /></Field>
        <Field label="Name" required><Input value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} /></Field>
        <Field label="Type">
          <Select value={f.channelType} onChange={(e) => setF({ ...f, channelType: e.target.value })}>
            {['WEBSITE', 'SHOPIFY', 'WOOCOMMERCE', 'AMAZON', 'FLIPKART', 'MEESHO', 'OTHER'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Auth method">
          <Select value={f.authMethod} onChange={(e) => setF({ ...f, authMethod: e.target.value })}>
            {['HMAC_WEBHOOK', 'API_KEY', 'OAUTH2', 'NONE'].map((t) => <option key={t}>{t.replaceAll('_', ' ')}</option>)}
          </Select>
        </Field>
        <Field label="Base URL" hint="optional — webhook-only channels need none"><Input value={f.baseUrl} onChange={(e) => setF({ ...f, baseUrl: e.target.value })} /></Field>
        {f.authMethod === 'HMAC_WEBHOOK' && (
          <Field label="HMAC secret" hint="encrypted at rest; never shown again">
            <Input value={secret} onChange={(e) => setSecret(e.target.value)} type="password" />
          </Field>
        )}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={save.isPending}>Create</Button>
        </div>
      </form>
    </Modal>
  );
}

function Orders() {
  const qc = useQueryClient();
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const orders = useQuery({ queryKey: ['int-orders', status, page], queryFn: () => integrationsApi.orders({ status, page }) });
  const cancel = useMutation({
    mutationFn: (o: { id: string }) => {
      const reason = window.prompt('Cancellation reason:');
      if (!reason) throw new Error('Reason required');
      return integrationsApi.cancelOrder(o.id, reason);
    },
    onSuccess: () => { toast('info', 'Order cancelled — reservations released'); void qc.invalidateQueries({ queryKey: ['int-orders'] }); },
    onError: (e) => { if (!(e instanceof Error && e.message === 'Reason required')) toast('error', e instanceof Error ? e.message : 'Failed'); },
  });
  const rows = orders.data?.content ?? [];
  return (
    <>
      <div className="card" style={{ marginBottom: 10 }}>
        <Field label="Status">
          <Select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {['IMPORTED', 'PENDING_CONFIRMATION', 'CONFIRMED', 'PROCESSING', 'FULFILLED', 'CANCELLED', 'SYNC_ERROR', 'REFUNDED'].map((s) => <option key={s}>{s.replaceAll('_', ' ')}</option>)}
          </Select>
        </Field>
      </div>
      {orders.isLoading && <Spinner />}
      {rows.length === 0 && !orders.isLoading && <EmptyState title="No imported orders" description="Signed webhooks and scheduled imports will land here." />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>External #</th><th>Customer</th><th className="num">Total</th><th>Payment</th><th>Fulfillment</th><th>Status</th><th></th></tr></thead>
            <tbody>
              {rows.map((o) => (
                <tr key={o.id}>
                  <td style={{ fontWeight: 600 }}>{o.externalOrderNo ?? o.externalOrderId}</td>
                  <td>{o.customerName ?? '—'}</td>
                  <td className="num">{formatInr(o.totalAmount)}</td>
                  <td><Badge tone="muted">{(o.externalPaymentStatus ?? '—').replaceAll('_', ' ')}</Badge></td>
                  <td><Badge tone="muted">{o.fulfillmentStatus}</Badge></td>
                  <td><Badge tone={o.status === 'SYNC_ERROR' ? 'danger' : o.status === 'CANCELLED' ? 'warning' : 'success'}>{o.status.replaceAll('_', ' ')}</Badge></td>
                  <td>
                    {o.reviewStatus === 'PENDING_REVIEW' && <Badge tone="warning">review</Badge>}
                    {['IMPORTED', 'PENDING_CONFIRMATION'].includes(o.status) &&
                      <Button small variant="ghost" onClick={() => cancel.mutate({ id: o.id })}>Cancel</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={orders.data?.size ?? 20} totalElements={orders.data?.totalElements ?? 0} onPage={setPage} />
        </TableWrap>
      )}
    </>
  );
}

function Jobs() {
  const qc = useQueryClient();
  const jobs = useQuery({ queryKey: ['int-jobs'], queryFn: () => integrationsApi.jobs({}), refetchInterval: 20000 });
  const act = useMutation({
    mutationFn: (a: { kind: 'run' | 'retry'; id: string }) => a.kind === 'run' ? integrationsApi.runJob(a.id) : integrationsApi.retryJob(a.id),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['int-jobs'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = jobs.data?.content ?? [];
  return (
    <>
      {jobs.isLoading && <Spinner />}
      {rows.length === 0 && !jobs.isLoading && <EmptyState title="No sync jobs" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Type</th><th>Channel</th><th>Status</th><th>Attempts</th><th>Next run</th><th>Last error</th><th></th></tr></thead>
            <tbody>
              {rows.map((j) => (
                <tr key={j.id}>
                  <td style={{ fontWeight: 600 }}>{j.jobType.replaceAll('_', ' ')}</td>
                  <td>{j.channelCode ?? '—'}</td>
                  <td><Badge tone={j.status === 'SUCCESS' ? 'success' : j.status === 'DEAD_LETTER' ? 'danger' : j.status === 'RUNNING' ? 'neutral' : 'muted'}>{j.status.replaceAll('_', ' ')}</Badge></td>
                  <td>{j.attempts}/{j.maxAttempts}</td>
                  <td>{new Date(j.nextRunAt).toLocaleString('en-IN')}</td>
                  <td style={{ maxWidth: 240, overflow: 'hidden', textOverflow: 'ellipsis' }}>{j.lastError ?? '—'}</td>
                  <td>
                    {['FAILED', 'DEAD_LETTER', 'PENDING'].includes(j.status) &&
                      <Button small variant="secondary" onClick={() => act.mutate({ kind: 'run', id: j.id })}>Run now</Button>}
                    {j.status === 'DEAD_LETTER' &&
                      <Button small variant="ghost" onClick={() => act.mutate({ kind: 'retry', id: j.id })}>Requeue</Button>}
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

function Errors() {
  const qc = useQueryClient();
  const errors = useQuery({ queryKey: ['int-errors'], queryFn: () => integrationsApi.errors({}) });
  const resolve = useMutation({
    mutationFn: (e: { id: string }) => {
      const notes = window.prompt('Resolution notes (required):');
      if (!notes) throw new Error('Notes required');
      return integrationsApi.resolveError(e.id, { resolutionStatus: 'RESOLVED', operatorNotes: notes });
    },
    onSuccess: () => { toast('success', 'Error resolved'); void qc.invalidateQueries({ queryKey: ['int-errors'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const rows = errors.data?.content ?? [];
  return (
    <>
      {errors.isLoading && <Spinner />}
      {rows.length === 0 && !errors.isLoading && <EmptyState title="No integration errors" />}
      {rows.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Category</th><th>Message</th><th>Retries</th><th>Status</th><th>Notes</th><th></th></tr></thead>
            <tbody>
              {rows.map((e) => (
                <tr key={e.id}>
                  <td><Badge tone="muted">{e.category.replaceAll('_', ' ')}</Badge></td>
                  <td style={{ maxWidth: 320 }}>{e.message}</td>
                  <td>{e.retryCount}</td>
                  <td><Badge tone={e.resolutionStatus === 'RESOLVED' ? 'success' : e.resolutionStatus === 'DEAD_LETTER' ? 'danger' : 'warning'}>{e.resolutionStatus}</Badge></td>
                  <td>{e.operatorNotes ?? '—'}</td>
                  <td>{e.resolutionStatus !== 'RESOLVED' &&
                    <Button small variant="secondary" onClick={() => resolve.mutate({ id: e.id })}>Resolve</Button>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </>
  );
}
