import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Button, Modal, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, Pagination, toast } from '../../components/ui';
import { rolesApi, type RoleView, type PermissionView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** USER-003 — Role Management + USER-004 Permission Matrix (single screen, tabbed). */
export function RolePage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [view, setView] = useState<'roles' | 'matrix'>('roles');
  const [editing, setEditing] = useState<RoleView | null>(null);
  const [creating, setCreating] = useState(false);

  const roles = useQuery({ queryKey: ['roles'], queryFn: () => rolesApi.list() });
  const permissions = useQuery({ queryKey: ['permissions'], queryFn: () => rolesApi.permissions() });

  const savePermissions = useMutation({
    mutationFn: ({ id, body }: { id: string; body: unknown }) => rolesApi.update(id, body),
    onSuccess: () => { toast('success', 'Role permissions updated'); void queryClient.invalidateQueries({ queryKey: ['roles'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <>
      <PageHeader
        breadcrumb="Administration / Roles"
        title="Role Management"
        subtitle="Roles are data-driven. Server-side enforcement uses the permission matrix."
        actions={
          <>
            <div role="tablist" style={{ display: 'flex', gap: 4, marginRight: 8 }}>
              <Button small variant={view === 'roles' ? 'primary' : 'ghost'} onClick={() => setView('roles')}>Roles</Button>
              <Button small variant={view === 'matrix' ? 'primary' : 'ghost'} onClick={() => setView('matrix')}>Permission Matrix</Button>
            </div>
            {hasPermission('ROLE_CREATE') && <Button onClick={() => setCreating(true)}>+ Add role</Button>}
          </>
        }
      />

      {roles.isLoading && <Spinner />}
      {roles.isError && <ErrorState message={roles.error instanceof Error ? roles.error.message : 'Failed'} onRetry={() => void roles.refetch()} />}

      {view === 'roles' && roles.data && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Role</th><th>Code</th><th>Description</th><th>Permissions</th><th>Type</th><th>Actions</th></tr></thead>
            <tbody>
              {roles.data.map((r) => (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.name}</td>
                  <td>{r.code}</td>
                  <td style={{ color: 'var(--ink-secondary)' }}>{r.description ?? '—'}</td>
                  <td>{r.permissions.length}</td>
                  <td>{r.system ? <span style={{ ...chip }}>system</span> : <span style={{ ...chip, background: 'var(--blue-soft)' }}>custom</span>}</td>
                  <td>
                    {hasPermission('ROLE_UPDATE') && (
                      <button onClick={() => setEditing(r)} style={act}>
                        {hasPermission('ROLE_PERMISSION_ASSIGN') ? 'edit + permissions' : 'edit'}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      {view === 'matrix' && roles.data && permissions.data && (
        <div className="table-wrap" style={{ maxHeight: '70vh' }}>
          <table className="erp-table" style={{ minWidth: 900 }}>
            <thead>
              <tr>
                <th style={{ position: 'sticky', left: 0, background: 'rgba(17, 26, 41, 0.96)', zIndex: 1 }}>Permission</th>
                {roles.data.map((r) => <th key={r.id} style={{ textAlign: 'center' }}>{r.code}</th>)}
              </tr>
            </thead>
            <tbody>
              {permissions.data.map((p) => (
                <tr key={p.code}>
                  <td style={{ position: 'sticky', left: 0, background: 'var(--surface)', zIndex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: 'var(--text-sm)' }}>{p.code}</div>
                    <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{p.module}</div>
                  </td>
                  {roles.data.map((r) => (
                    <td key={r.id} style={{ textAlign: 'center' }}>
                      {r.permissions.includes(p.code) ? '✓' : ''}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {creating && <RoleModal title="Add role" onClose={() => setCreating(false)}
        onDone={() => { setCreating(false); void queryClient.invalidateQueries({ queryKey: ['roles'] }); }} />}
      {editing && (
        <RoleModal title={`Edit — ${editing.name}`} role={editing} onClose={() => setEditing(null)}
          onDone={(body) => {
            setEditing(null);
            if (body) savePermissions.mutate({ id: editing.id, body });
            void queryClient.invalidateQueries({ queryKey: ['roles'] });
          }} />
      )}
    </>
  );
}

const act: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', fontWeight: 600, padding: '2px 6px' };
const chip: React.CSSProperties = { display: 'inline-block', background: 'rgba(148, 163, 184, 0.12)', color: 'var(--ink-secondary)', border: '1px solid var(--border)', borderRadius: 999, padding: '2px 8px', fontSize: 'var(--text-xs)' };

function RoleModal({ title, role, onClose, onDone }: {
  title: string; role?: RoleView; onClose: () => void;
  onDone: (updateBody?: unknown) => void;
}) {
  const allPermissions = useQuery({ queryKey: ['permissions'], queryFn: () => rolesApi.permissions() });
  const [name, setName] = useState(role?.name ?? '');
  const [description, setDescription] = useState(role?.description ?? '');
  const [grants, setGrants] = useState<Record<string, boolean>>(() => {
    const g: Record<string, boolean> = {};
    for (const p of role?.permissions ?? []) g[p] = true;
    return g;
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const byModule: Record<string, PermissionView[]> = {};
  for (const p of allPermissions.data ?? []) {
    (byModule[p.module] ??= []).push(p);
  }

  const submit = async () => {
    setBusy(true); setError('');
    const body = { name, description, permissions: Object.entries(grants).filter(([, v]) => v).map(([k]) => k) };
    try {
      if (role) onDone(body); // parent performs the mutation to reuse cache invalidation
      else {
        await rolesApi.create({ code: name.toUpperCase().replace(/[^A-Z0-9_]/g, '_'), name, description, permissions: body.permissions });
        toast('success', 'Role created');
        onDone();
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title={title} onClose={onClose} width={640}>
      <Field label="Role name" required><Input value={name} onChange={(e) => setName(e.target.value)} disabled={Boolean(role)} /></Field>
      <Field label="Description"><Input value={description} onChange={(e) => setDescription(e.target.value)} /></Field>
      <p style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-muted)', margin: '8px 0' }}>
        Grant permissions precisely; server-side checks use this set.
      </p>
      <div style={{ maxHeight: 300, overflowY: 'auto', border: '1px solid var(--border)', borderRadius: 'var(--radius-md)', padding: 12 }}>
        {Object.entries(byModule).map(([module, perms]) => (
          <div key={module} style={{ marginBottom: 10 }}>
            <div style={{ fontSize: 'var(--text-xs)', fontWeight: 700, color: 'var(--navy)', textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 6 }}>{module}</div>
            {perms.map((p) => (
              <label key={p.code} style={{ display: 'flex', gap: 8, alignItems: 'center', padding: '3px 0', fontSize: 'var(--text-sm)' }}>
                <input type="checkbox" checked={Boolean(grants[p.code])}
                  onChange={(e) => setGrants({ ...grants, [p.code]: e.target.checked })} />
                <span style={{ fontWeight: 600 }}>{p.code}</span>
                <span style={{ color: 'var(--ink-muted)', fontSize: 'var(--text-xs)' }}>{p.description}</span>
              </label>
            ))}
          </div>
        ))}
      </div>
      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)', marginTop: 10 }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 12 }}>
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button onClick={submit} disabled={busy || !name}>{busy ? 'Saving…' : 'Save role'}</Button>
      </div>
    </Modal>
  );
}
