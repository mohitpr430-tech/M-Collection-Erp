import { useState, type FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { PageHeader, Field, Input, Button, toast } from '../../components/ui';
import { authApi } from '../../api/auth';
import { useAuth } from '../../auth/AuthContext';
import { queryClient } from '../../main';

/** CORE-004 — User Profile: name/phone self-service + password change (also the must-change-password landing). */
export function ProfilePage() {
  const { me, refresh } = useAuth();
  const [fullName, setFullName] = useState(me?.fullName ?? '');
  const [phone, setPhone] = useState(me?.phone ?? '');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirm, setConfirm] = useState('');

  const saveProfile = useMutation({
    mutationFn: () => authApi.updateProfile(fullName, phone),
    onSuccess: async () => { toast('success', 'Profile updated'); await refresh(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const changePassword = useMutation({
    mutationFn: () => authApi.changePassword(currentPassword, newPassword),
    onSuccess: async () => {
      toast('success', 'Password changed — other sessions revoked');
      setCurrentPassword(''); setNewPassword(''); setConfirm('');
      await refresh();
      queryClient.clear();
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const submitProfile = (e: FormEvent) => { e.preventDefault(); saveProfile.mutate(); };
  const submitPassword = (e: FormEvent) => {
    e.preventDefault();
    if (newPassword !== confirm) { toast('error', 'Passwords do not match'); return; }
    changePassword.mutate();
  };

  return (
    <>
      <PageHeader
        breadcrumb="Account / Profile"
        title="My Profile"
        subtitle={me?.mustChangePassword ? 'You must change your password before continuing.' : 'Your account details and security.'}
      />

      {me?.mustChangePassword && (
        <div role="alert" style={{ background: 'var(--warning-soft)', color: 'var(--warning)', padding: '10px 14px', borderRadius: 'var(--radius-md)', marginBottom: 16, fontWeight: 600 }}>
          Your account uses a temporary password. Set a new one below.
        </div>
      )}

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: 14 }}>
        <form className="card" onSubmit={submitProfile}>
          <h3 style={{ color: 'var(--navy)', marginBottom: 14 }}>Profile</h3>
          <Field label="Email" hint="Email is your login identity and cannot be changed here">
            <Input value={me?.email ?? ''} disabled />
          </Field>
          <Field label="Full name" required><Input value={fullName} required onChange={(e) => setFullName(e.target.value)} /></Field>
          <Field label="Phone"><Input value={phone} onChange={(e) => setPhone(e.target.value)} /></Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <Button type="submit" disabled={saveProfile.isPending}>{saveProfile.isPending ? 'Saving…' : 'Save profile'}</Button>
          </div>
        </form>

        <form className="card" onSubmit={submitPassword}>
          <h3 style={{ color: 'var(--navy)', marginBottom: 14 }}>Change password</h3>
          <Field label="Current password" required>
            <Input type="password" value={currentPassword} required autoComplete="current-password" onChange={(e) => setCurrentPassword(e.target.value)} />
          </Field>
          <Field label="New password" required hint="Min 10 characters, letters and digits">
            <Input type="password" value={newPassword} required minLength={10} autoComplete="new-password" onChange={(e) => setNewPassword(e.target.value)} />
          </Field>
          <Field label="Confirm new password" required>
            <Input type="password" value={confirm} required autoComplete="new-password" onChange={(e) => setConfirm(e.target.value)} />
          </Field>
          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <Button type="submit" disabled={changePassword.isPending || !currentPassword || !newPassword}>
              {changePassword.isPending ? 'Changing…' : 'Change password'}
            </Button>
          </div>
        </form>

        <section className="card">
          <h3 style={{ color: 'var(--navy)', marginBottom: 14 }}>Access</h3>
          <div style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', lineHeight: 2 }}>
            <div><strong>Roles:</strong> {(me?.roles ?? []).join(', ') || '—'}</div>
            <div><strong>Permissions:</strong> {(me?.permissions ?? []).length} granted</div>
            <div><strong>Super admin:</strong> {me?.superAdmin ? 'yes' : 'no'}</div>
          </div>
          {me?.permissions && me.permissions.length > 0 && (
            <div style={{ marginTop: 10, display: 'flex', flexWrap: 'wrap', gap: 4 }}>
              {me.permissions.map((p) => (
                <span key={p} style={{ background: 'rgba(148, 163, 184, 0.12)', color: 'var(--ink-secondary)', border: '1px solid var(--border)', borderRadius: 999, padding: '2px 8px', fontSize: 'var(--text-xs)' }}>{p}</span>
              ))}
            </div>
          )}
        </section>
      </div>
    </>
  );
}
