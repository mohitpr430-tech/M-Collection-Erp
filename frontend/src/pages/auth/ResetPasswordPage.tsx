import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { authApi } from '../../api/auth';
import { toast } from '../../components/ui';

/** AUTH-002 — Reset password (part 2): consumes a one-time token. */
export function ResetPasswordPage() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [token, setToken] = useState(params.get('token') ?? '');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (password !== confirm) {
      setError('Passwords do not match');
      return;
    }
    setBusy(true);
    try {
      await authApi.resetPassword(token.trim(), password);
      toast('success', 'Password reset. You can now sign in.');
      navigate('/login');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Reset failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', background: 'var(--workspace)', padding: 24 }}>
      <div className="card" style={{ width: 'min(440px, 100%)', padding: 28 }}>
        <h1 style={{ fontSize: 'var(--text-xl)', color: 'var(--navy)', marginBottom: 6 }}>Set a new password</h1>
        <form onSubmit={submit}>
          <div className="field">
            <label className="field-label" htmlFor="rp-token">Reset token</label>
            <input id="rp-token" className="input" required value={token} onChange={(e) => setToken(e.target.value)} />
          </div>
          <div className="field">
            <label className="field-label" htmlFor="rp-pass">New password</label>
            <input id="rp-pass" className="input" type="password" required minLength={10} value={password}
              onChange={(e) => setPassword(e.target.value)} />
            <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>At least 10 characters, letters and digits.</span>
          </div>
          <div className="field">
            <label className="field-label" htmlFor="rp-confirm">Confirm password</label>
            <input id="rp-confirm" className="input" type="password" required value={confirm}
              onChange={(e) => setConfirm(e.target.value)} />
          </div>
          {error && (
            <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)', marginBottom: 14 }}>
              {error}
            </div>
          )}
          <button className="btn" disabled={busy} type="submit"
            style={{ width: '100%', padding: 10, background: 'var(--blue)', color: '#fff', border: 'none', borderRadius: 'var(--radius-md)', fontWeight: 600, cursor: 'pointer', opacity: busy ? 0.6 : 1 }}>
            {busy ? 'Resetting…' : 'Reset password'}
          </button>
          <div style={{ marginTop: 14, textAlign: 'center', fontSize: 'var(--text-sm)' }}>
            <Link to="/login">Back to sign in</Link>
          </div>
        </form>
      </div>
    </div>
  );
}
