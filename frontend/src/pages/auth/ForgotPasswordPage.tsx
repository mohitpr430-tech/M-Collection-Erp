import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { authApi } from '../../api/auth';
import { toast } from '../../components/ui';

/** AUTH-002 — Forgot password (part 1). Response is identical whether or not the account exists. */
export function ForgotPasswordPage() {
  const navigate = useNavigate();
  const [email, setEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    try {
      await authApi.forgotPassword(email.trim());
      setDone(true);
    } catch (err) {
      toast('error', err instanceof Error ? err.message : 'Request failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', background: 'var(--workspace)', padding: 24 }}>
      <div className="card" style={{ width: 'min(440px, 100%)', padding: 28 }}>
        <h1 style={{ fontSize: 'var(--text-xl)', color: 'var(--navy)', marginBottom: 6 }}>Forgot password</h1>
        {done ? (
          <>
            <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.6, margin: '12px 0 20px' }}>
              If the email belongs to an active account, a reset instruction has been issued.
              Follow the instruction to set a new password.
            </p>
            <button className="btn" onClick={() => navigate('/login')}
              style={{ width: '100%', padding: 10, background: 'var(--blue)', color: '#fff', border: 'none', borderRadius: 'var(--radius-md)', fontWeight: 600, cursor: 'pointer' }}>
              Back to sign in
            </button>
          </>
        ) : (
          <form onSubmit={submit}>
            <p style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-md)', marginBottom: 16 }}>
              Enter your account email. We will issue a single-use reset instruction (valid 2 hours).
            </p>
            <div className="field">
              <label className="field-label" htmlFor="fp-email">Email</label>
              <input id="fp-email" className="input" type="email" required value={email}
                onChange={(e) => setEmail(e.target.value)} placeholder="you@mcollection.in" />
            </div>
            <button className="btn" disabled={busy} type="submit"
              style={{ width: '100%', padding: 10, background: 'var(--blue)', color: '#fff', border: 'none', borderRadius: 'var(--radius-md)', fontWeight: 600, cursor: 'pointer', opacity: busy ? 0.6 : 1 }}>
              {busy ? 'Sending…' : 'Send reset instruction'}
            </button>
            <div style={{ marginTop: 14, textAlign: 'center', fontSize: 'var(--text-sm)' }}>
              <Link to="/login">Back to sign in</Link>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
