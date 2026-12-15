import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Button, Modal, Field, Input, Spinner, ErrorState, EmptyState, StatusBadge, Pagination, DebouncedInput, toast } from '../../components/ui';
import { brandsApi, type BrandView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** PROD-006 — Brand Management. */
export function BrandPage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [includeArchived, setIncludeArchived] = useState(false);
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<BrandView | null>(null);
  const [creating, setCreating] = useState(false);

  const brands = useQuery({ queryKey: ['brands', includeArchived], queryFn: () => brandsApi.list(includeArchived) });

  const setStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: 'ACTIVE' | 'ARCHIVED' }) => brandsApi.setStatus(id, status),
    onSuccess: () => { toast('success', 'Brand updated'); void queryClient.invalidateQueries({ queryKey: ['brands'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const filtered = (brands.data ?? []).filter((b) => !q || b.name.toLowerCase().includes(q.toLowerCase()) || (b.code ?? '').toLowerCase().includes(q.toLowerCase()));
  const size = 12;
  const paged = filtered.slice(page * size, page * size + size);

  return (
    <>
      <PageHeader
        breadcrumb="Products & Inventory / Brands"
        title="Brand Management"
        subtitle="Brand master data with filtering"
        actions={
          <>
            <label style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
              <input type="checkbox" checked={includeArchived} onChange={(e) => setIncludeArchived(e.target.checked)} />
              Show archived
            </label>
            {hasPermission('BRAND_CREATE') && <Button onClick={() => setCreating(true)}>+ Add brand</Button>}
          </>
        }
      />
      <div className="card" style={{ padding: 14, marginBottom: 14 }}>
        <DebouncedInput placeholder="Search brands…" aria-label="Search brands" value={q} onChange={(v) => { setQ(v); setPage(0); }} style={{ maxWidth: 320 }} />
      </div>
      {brands.isLoading && <Spinner />}
      {brands.isError && <ErrorState message={brands.error instanceof Error ? brands.error.message : 'Failed'} onRetry={() => void brands.refetch()} />}
      {filtered.length === 0 && !brands.isLoading && (
        <div className="card"><EmptyState title="No brands" description="Add the brands you carry (Nike, Adidas, Puma, …) — or leave empty if you sell unbranded goods." /></div>
      )}
      {paged.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Brand</th><th>Code</th><th>Website</th><th>Status</th><th>Actions</th></tr></thead>
            <tbody>
              {paged.map((b) => (
                <tr key={b.id}>
                  <td style={{ fontWeight: 600 }}>{b.name}</td>
                  <td>{b.code ?? '—'}</td>
                  <td>{b.website ?? '—'}</td>
                  <td><StatusBadge status={b.status} /></td>
                  <td>
                    <div style={{ display: 'flex', gap: 6 }}>
                      {hasPermission('BRAND_UPDATE') && <button onClick={() => setEditing(b)} style={act}>edit</button>}
                      {hasPermission('BRAND_ARCHIVE') && (
                        <button onClick={() => setStatus.mutate({ id: b.id, status: b.status === 'ACTIVE' ? 'ARCHIVED' : 'ACTIVE' })}
                          style={{ ...act, color: b.status === 'ACTIVE' ? 'var(--danger)' : 'var(--success)' }}>
                          {b.status === 'ACTIVE' ? 'archive' : 'restore'}
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={size} totalElements={filtered.length} onPage={setPage} />
        </TableWrap>
      )}

      {creating && <BrandModal title="Add brand" onClose={() => setCreating(false)}
        onDone={() => { setCreating(false); void queryClient.invalidateQueries({ queryKey: ['brands'] }); }} />}
      {editing && <BrandModal title={`Edit — ${editing.name}`} brand={editing} onClose={() => setEditing(null)}
        onDone={() => { setEditing(null); void queryClient.invalidateQueries({ queryKey: ['brands'] }); }} />}
    </>
  );
}

const act: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', fontWeight: 600, padding: '2px 6px' };

function BrandModal({ title, brand, onClose, onDone }: { title: string; brand?: BrandView; onClose: () => void; onDone: () => void }) {
  const [form, setForm] = useState({ name: brand?.name ?? '', code: brand?.code ?? '', website: brand?.website ?? '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const submit = async () => {
    setBusy(true); setError('');
    try {
      if (brand) await brandsApi.update(brand.id, { name: form.name, code: form.code || undefined, website: form.website || undefined });
      else await brandsApi.create({ name: form.name, code: form.code || undefined, website: form.website || undefined });
      toast('success', brand ? 'Brand updated' : 'Brand created');
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title={title} onClose={onClose}>
      <Field label="Brand name" required><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
      <Field label="Brand code" hint="Used in SKU generation, e.g. NK, AD, PUMA">
        <Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })} />
      </Field>
      <Field label="Website"><Input value={form.website} onChange={(e) => setForm({ ...form, website: e.target.value })} /></Field>
      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)' }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button onClick={submit} disabled={busy || !form.name}>{busy ? 'Saving…' : 'Save'}</Button>
      </div>
    </Modal>
  );
}
