import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Button, Modal, Pagination, DebouncedInput, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast } from '../../components/ui';
import { usersApi, type UserView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';
import { formatDate } from '../../lib/format';

/** USER-001 — User Listing with activation control (USER-002 opens the form page). */
export function UserListPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { me, hasPermission } = useAuth();
  const [q, setQ] = useState('');
  const [active, setActive] = useState('');
  const [page, setPage] = useState(0);
  const [statusTarget, setStatusTarget] = useState<UserView | null>(null);

  const users = useQuery({
    queryKey: ['users', q, active, page],
    queryFn: () => usersApi.list(q || undefined, active === '' ? undefined : active === 'true', page, 15),
  });

  const setStatus = useMutation({
    mutationFn: ({ id, val }: { id: string; val: boolean }) => usersApi.setStatus(id, val),
    onSuccess: () => { toast('success', 'User status updated'); void queryClient.invalidateQueries({ queryKey: ['users'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <>
      <PageHeader
        breadcrumb="Administration / Users"
        title="User Management"
        subtitle="Accounts, roles and activation state"
        actions={hasPermission('USER_CREATE') && <Button onClick={() => navigate('/users/new')}>+ Add user</Button>}
      />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', gap: 10, flexWrap: 'wrap' }}>
        <div style={{ flex: '1 1 220px' }}>
          <DebouncedInput placeholder="Search email or name…" aria-label="Search users" value={q} onChange={(v) => { setQ(v); setPage(0); }} />
        </div>
        <Select aria-label="Filter status" value={active} onChange={(e) => { setActive(e.target.value); setPage(0); }} style={{ width: 150, height: 38 }}>
          <option value="">All statuses</option>
          <option value="true">Active</option>
          <option value="false">Deactivated</option>
        </Select>
      </div>

      {users.isLoading && <Spinner />}
      {users.isError && <ErrorState message={users.error instanceof Error ? users.error.message : 'Failed'} onRetry={() => void users.refetch()} />}
      {users.data && users.data.totalElements === 0 && (
        <div className="card"><EmptyState title="No users found" description="Adjust filters or invite your first teammate." /></div>
      )}
      {users.data && users.data.totalElements > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead>
              <tr><th>User</th><th>Roles</th><th>Status</th><th>Last login</th><th>Created</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {users.data.content.map((u) => (
                <tr key={u.id}>
                  <td>
                    <div style={{ fontWeight: 600 }}>{u.fullName}{u.superAdmin && <span style={{ ...miniBadge }}>SUPER</span>}</div>
                    <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-muted)' }}>{u.email}</div>
                  </td>
                  <td>{u.roles.map((r) => <span key={r} style={miniBadge}>{r}</span>)}</td>
                  <td><StatusBadge status={u.active ? 'ACTIVE' : 'INACTIVE'} /></td>
                  <td>{formatDate(u.lastLoginAt)}</td>
                  <td>{formatDate(u.createdAt)}</td>
                  <td>
                    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                      {hasPermission('USER_UPDATE') && (
                        <button onClick={() => navigate(`/users/${u.id}/edit`)} style={act}>edit</button>
                      )}
                      {hasPermission('USER_DEACTIVATE') && u.id !== me?.id && !u.superAdmin && (
                        <button onClick={() => setStatusTarget(u)} style={{ ...act, color: u.active ? 'var(--danger)' : 'var(--success)' }}>
                          {u.active ? 'deactivate' : 'activate'}
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={users.data.size} totalElements={users.data.totalElements} onPage={setPage} />
        </TableWrap>
      )}

      {statusTarget && (
        <Modal open title={statusTarget.active ? 'Deactivate user' : 'Activate user'} onClose={() => setStatusTarget(null)}>
          <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.6 }}>
            {statusTarget.active
              ? <>Deactivating <strong>{statusTarget.email}</strong> revokes all their sessions immediately. Audit history is preserved.</>
              : <>Re-activate <strong>{statusTarget.email}</strong>? They will be able to sign in again.</>}
          </p>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 16 }}>
            <Button variant="secondary" onClick={() => setStatusTarget(null)}>Cancel</Button>
            <Button variant={statusTarget.active ? 'danger' : 'primary'} onClick={() => {
              setStatus.mutate({ id: statusTarget.id, val: !statusTarget.active });
              setStatusTarget(null);
            }}>
              {statusTarget.active ? 'Deactivate' : 'Activate'}
            </Button>
          </div>
        </Modal>
      )}
    </>
  );
}

const act: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', fontWeight: 600, padding: '2px 6px' };
const miniBadge: React.CSSProperties = { display: 'inline-block', background: 'var(--blue-soft)', color: 'var(--navy)', borderRadius: 999, fontSize: 'var(--text-xs)', fontWeight: 600, padding: '1px 8px', margin: '0 4px 2px 0' };
