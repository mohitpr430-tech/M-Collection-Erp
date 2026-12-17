import { useState, type FormEvent } from 'react';
import { useLocation, useNavigate, Link } from 'react-router-dom';
import {
  Mail, Lock, Eye, EyeOff, ArrowRight, Boxes, BarChart3, Warehouse, ShieldCheck,
} from 'lucide-react';
import { authApi } from '../../api/auth';
import { useAuth } from '../../auth/AuthContext';
import { queryClient } from '../../main';
import { toast } from '../../components/ui';
import { AnimatedWaveCanvas } from '../../components/brand/AnimatedWaveCanvas';
import { BrandLogo } from '../../components/brand/BrandLogo';

/** AUTH-001 — Premium Black Glassmorphism Login Experience. */
export function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { refresh } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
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
      await refresh();
      await queryClient.invalidateQueries();
      toast('success', `Welcome back, ${res.user.fullName.split(' ')[0]}`);
      navigate(res.user.mustChangePassword ? '/profile' : from, { replace: true });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed');
    } finally {
      setBusy(false);
    }
  };

  const pillars = [
    { icon: <Boxes size={18} />, label: 'Inventory Management' },
    { icon: <BarChart3 size={18} />, label: 'Sales & Reports' },
    { icon: <Warehouse size={18} />, label: 'Warehouse Control' },
    { icon: <ShieldCheck size={18} />, label: 'Secure & Reliable' },
  ];

  return (
    <div style={{
      position: 'relative',
      minHeight: '100vh',
      background: '#05070B',
      overflow: 'hidden',
      display: 'grid',
      gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))',
      alignItems: 'center',
    }}>
      <AnimatedWaveCanvas />

      {/* Subtle floating geometric inventory/rack/barcode accents on left */}
      <svg
        aria-hidden="true"
        viewBox="0 0 600 600"
        style={{
          position: 'absolute', left: '-4%', top: '8%', width: 460, height: 460,
          opacity: 0.08, pointerEvents: 'none',
        }}
      >
        <rect x="40" y="60" width="120" height="84" rx="10" stroke="#38BDF8" strokeWidth="1.5" fill="none" />
        <rect x="190" y="120" width="90" height="64" rx="8" stroke="#238BFF" strokeWidth="1.2" fill="none" />
        <path d="M55 260 H155 M55 280 H130 M55 300 H145" stroke="#38BDF8" strokeWidth="2" strokeLinecap="round" />
        <rect x="260" y="290" width="140" height="90" rx="12" stroke="#1769FF" strokeWidth="1.5" fill="none" />
      </svg>

      {/* Left Brand Showcase */}
      <div style={{
        position: 'relative',
        zIndex: 1,
        padding: 'clamp(28px, 6vw, 72px)',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'center',
        gap: 28,
        maxWidth: 640,
        margin: '0 auto',
      }}>
        <BrandLogo size={54} />

        <div>
          <h1 style={{
            fontSize: 'clamp(2rem, 3.8vw, 2.75rem)',
            fontWeight: 700,
            letterSpacing: '-0.025em',
            lineHeight: 1.15,
            color: '#F8FAFC',
          }}>
            M COLLECTION <span style={{ color: '#238BFF' }}>ERP</span>
          </h1>
          <div style={{
            marginTop: 14,
            display: 'flex',
            alignItems: 'center',
            gap: 12,
          }}>
            <span style={{ height: 1, width: 32, background: 'linear-gradient(90deg, #1769FF, transparent)' }} />
            <p style={{ fontSize: '1.05rem', color: '#A8B7C8', fontWeight: 400 }}>
              Smarter Inventory. Stronger Business.
            </p>
          </div>
        </div>

        <div style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))',
          gap: 12,
          marginTop: 8,
        }}>
          {pillars.map((p) => (
            <div
              key={p.label}
              style={{
                background: 'rgba(13, 20, 32, 0.58)',
                backdropFilter: 'blur(12px)',
                border: '1px solid rgba(148, 163, 184, 0.14)',
                borderRadius: 10,
                padding: '12px 14px',
                display: 'flex',
                flexDirection: 'column',
                gap: 8,
              }}
            >
              <div style={{ color: '#38BDF8', display: 'flex' }}>{p.icon}</div>
              <div style={{ fontSize: 12, fontWeight: 500, color: '#CBD5E1', lineHeight: 1.35 }}>{p.label}</div>
            </div>
          ))}
        </div>
      </div>

      {/* Right Glassmorphism Login Card */}
      <div style={{
        position: 'relative',
        zIndex: 1,
        padding: 'clamp(20px, 4vw, 48px)',
        display: 'grid',
        placeItems: 'center',
      }}>
        <div style={{
          width: 'min(430px, 100%)',
          background: 'rgba(13, 20, 32, 0.82)',
          backdropFilter: 'blur(24px)',
          WebkitBackdropFilter: 'blur(24px)',
          border: '1px solid rgba(148, 163, 184, 0.18)',
          borderRadius: 16,
          padding: '34px 30px',
          boxShadow: '0 24px 64px rgba(0, 0, 0, 0.65), inset 0 1px 0 rgba(255, 255, 255, 0.06)',
        }}>
          <h2 style={{ fontSize: 24, fontWeight: 600, color: '#F8FAFC', marginBottom: 6 }}>
            Welcome Back
          </h2>
          <p style={{ color: '#A8B7C8', fontSize: 14, marginBottom: 24 }}>
            Sign in to your M COLLECTION ERP account.
          </p>

          <form onSubmit={submit}>
            <div className="field">
              <label className="field-label" htmlFor="email">Email / User ID</label>
              <div style={{ position: 'relative' }}>
                <Mail size={16} style={{ position: 'absolute', left: 12, top: '50%', transform: 'translateY(-50%)', color: '#718096' }} />
                <input
                  id="email"
                  className="input"
                  type="email"
                  autoComplete="username"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="admin@mcollection.in"
                  style={{ paddingLeft: 38 }}
                />
              </div>
            </div>

            <div className="field">
              <label className="field-label" htmlFor="password">Password</label>
              <div style={{ position: 'relative' }}>
                <Lock size={16} style={{ position: 'absolute', left: 12, top: '50%', transform: 'translateY(-50%)', color: '#718096' }} />
                <input
                  id="password"
                  className="input"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••••"
                  style={{ paddingLeft: 38, paddingRight: 40 }}
                />
                <button
                  type="button"
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  onClick={() => setShowPassword((s) => !s)}
                  style={{
                    position: 'absolute', right: 10, top: '50%', transform: 'translateY(-50%)',
                    background: 'none', border: 'none', color: '#718096', cursor: 'pointer', display: 'flex', padding: 4,
                  }}
                >
                  {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                </button>
              </div>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 20, fontSize: 13 }}>
              <label style={{ display: 'flex', gap: 8, alignItems: 'center', color: '#A8B7C8', cursor: 'pointer' }}>
                <input type="checkbox" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
                Remember me
              </label>
              <Link to="/forgot-password" style={{ color: '#38BDF8', fontWeight: 500 }}>
                Forgot Password?
              </Link>
            </div>

            {error && (
              <div role="alert" style={{
                background: 'var(--danger-soft)', border: '1px solid rgba(244, 63, 94, 0.3)',
                color: '#FDA4AF', padding: '10px 12px', borderRadius: 8, fontSize: 13, marginBottom: 16,
              }}>
                {error}
              </div>
            )}

            <button
              className="btn btn-primary"
              disabled={busy}
              type="submit"
              style={{ width: '100%', padding: '11px 16px', fontSize: 15, fontWeight: 600, borderRadius: 10 }}
            >
              {busy ? 'Signing in…' : (
                <>
                  Sign In <ArrowRight size={17} />
                </>
              )}
            </button>
          </form>

          <p style={{ marginTop: 22, color: '#718096', fontSize: 12, textAlign: 'center' }}>
            © {new Date().getFullYear()} M COLLECTION ERP · Enterprise Platform
          </p>
        </div>
      </div>
    </div>
  );
}
