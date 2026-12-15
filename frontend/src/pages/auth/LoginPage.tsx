import { useState, type FormEvent } from 'react';
import { useLocation, useNavigate, Link } from 'react-router-dom';
import { authApi } from '../../api/auth';
import { queryClient } from '../../main';
import { toast } from '../../components/ui';

/** AUTH-001 — Login. */
export function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [rememberMe, setRememberMe] = useState(false);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const from = (location.state as { from?: string } | null)?.from ?? '/';

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const res = await authApi.login(email.trim(), password, rememberMe);
      await queryClient.invalidateQueries();
      toast('success', `Welcome back, ${res.user.fullName.split(' ')[0]}`);
      navigate(res.user.mustChangePassword ? '/profile' : from, { replace: true });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ minHeight: '100vh', display: 'grid', gridTemplateColumns: '1fr', background: 'var(--workspace)' }}>
      <div style={{ display: 'grid', placeItems: 'center', padding: 24 }}>
        <div style={{ width: 'min(420px, 100%)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 28 }}>
            <div aria-hidden style={{ width: 44, height: 44, borderRadius: 'var(--radius-md)', background: 'var(--blue)', color: '#fff', display: 'grid', placeItems: 'center', fontWeight: 800, fontSize: 22 }}>M</div>
            <div>
              <div style={{ fontWeight: 700, fontSize: 'var(--text-xl)', color: 'var(--navy)', letterSpacing: '0.02em' }}>M COLLECTION</div>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', letterSpacing: '0.3em' }}>ERP</div>
            </div>
          </div>
          <div className="card" style={{ padding: 28 }}>
            <h1 style={{ fontSize: 'var(--text-xl)', color: 'var(--navy)', marginBottom: 4 }}>Sign in</h1>
            <p style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-md)', marginBottom: 20 }}>
              Use your M Collection ERP account.
            </p>
            <form onSubmit={submit}>
              <div className="field">
                <label className="field-label" htmlFor="email">Email</label>
                <input id="email" className="input" type="email" autoComplete="username" required
                  value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@mcollection.in" />
              </div>
              <div className="field">
                <label className="field-label" htmlFor="password">Password</label>
                <input id="password" className="input" type="password" autoComplete="current-password" required
                  value={password} onChange={(e) => setPassword(e.target.value)} placeholder="••••••••••" />
              </div>
              <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', marginBottom: 16 }}>
                <input type="checkbox" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
                Keep me signed in on this device
              </label>
              {error && (
                <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)', marginBottom: 14 }}>
                  {error}
                </div>
              )}
              <button className="btn" disabled={busy} type="submit"
                style={{ width: '100%', padding: '10px', background: 'var(--blue)', color: '#fff', border: 'none', borderRadius: 'var(--radius-md)', fontWeight: 600, fontSize: 'var(--text-md)', cursor: 'pointer', opacity: busy ? 0.6 : 1 }}>
                {busy ? 'Signing in…' : 'Sign in'}
              </button>
            </form>
            <div style={{ marginTop: 16, textAlign: 'center', fontSize: 'var(--text-sm)' }}>
              <Link to="/forgot-password">Forgot password?</Link>
            </div>
          </div>
          <p style={{ marginTop: 18, color: 'var(--ink-muted)', fontSize: 'var(--text-xs)', textAlign: 'center' }}>
            M COLLECTION ERP · Footwear &amp; Clothing business platform · Phase 1
          </p>
        </div>
      </div>
    </div>
  );
}
