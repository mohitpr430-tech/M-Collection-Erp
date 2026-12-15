import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Field, Input, Select, Button, Spinner, ErrorState, toast } from '../../components/ui';
import { usersApi, rolesApi, type UserView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** USER-002 — Create/Edit User. */
export function UserFormPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const isEdit = Boolean(id);

  const roles = useQuery({ queryKey: ['roles'], queryFn: () => rolesApi.list() });
  const user = useQuery({ queryKey: ['user', id], queryFn: () => usersApi.get(id!), enabled: isEdit });

  const [form, setForm] = useState({ email: '', password: '', fullName: '', phone: '', roleCode: 'READ_ONLY_USER', mustChangePassword: true });
  const [newPassword, setNewPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (user.data) {
      const u: UserView = user.data;
      setForm((f) => ({
        ...f,
        email: u.email, fullName: u.fullName, phone: u.phone ?? '',
        roleCode: u.roles[0] ?? 'READ_ONLY_USER',
        mustChangePassword: u.mustChangePassword,
      }));
    }
  }, [user.data]);

  const save = useMutation({
    mutationFn: async () => {
      if (isEdit) {
        await usersApi.update(id!, { fullName: form.fullName, phone: form.phone || undefined, roles: form.roleCode ? [form.roleCode] : [] });
        if (newPassword) await usersApi.resetPassword(id!, newPassword);
      } else {
        await usersApi.create({
          email: form.email, password: form.password, fullName: form.fullName,
          phone: form.phone || undefined, roles: form.roleCode ? [form.roleCode] : [],
          mustChangePassword: form.mustChangePassword,
        });
      }
    },
    onSuccess: () => {
      toast('success', isEdit ? 'User updated' : 'User created');
      void queryClient.invalidateQueries({ queryKey: ['users'] });
      navigate('/users');
    },
    onError: (e) => setError(e instanceof Error ? e.message : 'Save failed'),
  });

  const submit = (e: FormEvent) => { e.preventDefault(); setError(''); save.mutate(); };

  if (isEdit && user.isLoading) return <Spinner label="Loading user" />;
  if (isEdit && user.isError) return <ErrorState message={user.error instanceof Error ? user.error.message : 'Not found'} />;

  return (
    <>
      <PageHeader
        breadcrumb={<><Link to="/users">Users</Link> / {isEdit ? 'Edit' : 'Add'}</>}
        title={isEdit ? `Edit user — ${user.data?.email ?? ''}` : 'Add user'}
        subtitle="Roles determine server-enforced permissions; see Role Management for the matrix."
      />
      <form onSubmit={submit} className="card" style={{ maxWidth: 560 }}>
        <Field label="Email" required>
          <Input type="email" value={form.email} required disabled={isEdit}
            onChange={(e) => setForm({ ...form, email: e.target.value })} />
        </Field>
        <Field label="Full name" required>
          <Input value={form.fullName} required onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
        </Field>
        <Field label="Phone"><Input value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} /></Field>
        <Field label="Role" required hint="Defines the permission set; configurable under Roles">
          <Select value={form.roleCode} onChange={(e) => setForm({ ...form, roleCode: e.target.value })}>
            {(roles.data ?? []).map((r) => <option key={r.id} value={r.code}>{r.name}</option>)}
          </Select>
        </Field>
        {!isEdit && (
          <>
            <Field label="Initial password" required hint="Min 10 characters, letters + digits. User is prompted to change it if 'must change' is set.">
              <Input type="password" value={form.password} required minLength={10} autoComplete="new-password"
                onChange={(e) => setForm({ ...form, password: e.target.value })} />
            </Field>
            <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)', marginBottom: 14 }}>
              <input type="checkbox" checked={form.mustChangePassword}
                onChange={(e) => setForm({ ...form, mustChangePassword: e.target.checked })} />
              Require password change at first login
            </label>
          </>
        )}
        {isEdit && hasPermission('USER_PASSWORD_RESET') && (
          <Field label="Set new password" hint="Optional — revokes the user's sessions immediately">
            <Input type="password" value={newPassword} minLength={10} autoComplete="new-password"
              onChange={(e) => setNewPassword(e.target.value)} placeholder="Leave empty to keep current password" />
          </Field>
        )}
        {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)', marginBottom: 12 }}>{error}</div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={() => navigate('/users')}>Cancel</Button>
          <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Save user'}</Button>
        </div>
      </form>
    </>
  );
}
