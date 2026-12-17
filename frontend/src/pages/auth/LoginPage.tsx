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

/** AUTH-001 — GELAX ERP Black & Neon Lime Login Experience (Screenshot C Reference). */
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
      background: 'radial-gradient(ellipse 80% 60% at 30% 45%, #0F1410 0%, #050706 72%)',
      overflow: 'hidden',
      display: 'flex',
      flexDirection: 'column',
      justifyContent: 'space-between',
    }}>
      <AnimatedWaveCanvas />

      {/* Decorative Watermarks: Shoe (upper-left), Warehouse Racks (upper-right), Boxes, Barcode (lower-left) */}
      <svg
        aria-hidden="true"
        viewBox="0 0 1440 900"
        preserveAspectRatio="xMidYMid slice"
        style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', pointerEvents: 'none' }}
      >
        {/* Sneaker / shoe silhouette — upper-left */}
        <g transform="translate(70, 55) rotate(-8)" opacity="0.09" stroke="#D9FF00" strokeWidth="1.6" fill="rgba(255,255,255,0.03)">
          <path d="M18 112 C42 108 70 86 92 48 L122 58 C134 80 158 88 188 84 L220 96 C236 102 246 116 244 132 L14 132 C8 124 10 116 18 112 Z" />
          <path d="M12 136 H244" strokeWidth="2.5" />
          <path d="M112 68 L132 74 M122 76 L142 82" />
        </g>

        {/* Isometric inventory box — upper-center */}
        <g transform="translate(575, 50)" opacity="0.08" stroke="#A8AEA7" strokeWidth="1.4" fill="none">
          <polygon points="40,5 75,24 75,62 40,81 5,62 5,24" />
          <polyline points="5,24 40,43 75,24" />
          <line x1="40" y1="43" x2="40" y2="81" />
        </g>

        {/* Warehouse shelving / rack — upper-right */}
        <g transform="translate(1070, 35)" opacity="0.08" stroke="#A8AEA7" strokeWidth="1.5" fill="none">
          <rect x="0" y="0" width="320" height="220" />
          <line x1="0" y1="72" x2="320" y2="72" />
          <line x1="0" y1="146" x2="320" y2="146" />
          <line x1="106" y1="0" x2="106" y2="220" />
          <line x1="214" y1="0" x2="214" y2="220" />
          <rect x="16" y="24" width="66" height="44" rx="3" />
          <rect x="122" y="96" width="70" height="46" rx="3" />
          <rect x="230" y="168" width="68" height="48" rx="3" />
        </g>

        {/* Barcode lines — lower-left */}
        <g transform="translate(48, 725)" opacity="0.10" stroke="#A8AEA7" strokeLinecap="butt">
          {[0, 8, 13, 21, 29, 34, 44, 52, 59, 68, 74, 83, 91, 98, 108, 115, 124].map((x, idx) => (
            <line key={x} x1={x} y1="0" x2={x} y2="74" strokeWidth={idx % 3 === 0 ? 4 : 2} />
          ))}
        </g>

        {/* Isometric inventory box — lower-center */}
        <g transform="translate(555, 705)" opacity="0.08" stroke="#D9FF00" strokeWidth="1.3" fill="none">
          <polygon points="36,4 68,21 68,55 36,72 4,55 4,21" />
          <polyline points="4,21 36,38 68,21" />
          <line x1="36" y1="38" x2="36" y2="72" />
        </g>
      </svg>

      {/* Main 2-Column Content */}
      <div style={{
        position: 'relative',
        zIndex: 1,
        flex: 1,
        display: 'grid',
        gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))',
        alignItems: 'center',
        maxWidth: 1280,
        width: '100%',
        margin: '0 auto',
        padding: 'clamp(24px, 4vw, 56px) clamp(20px, 4vw, 48px)',
        gap: 'clamp(28px, 5vw, 64px)',
      }}>
        {/* Left Branding Section */}
        <div style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          textAlign: 'center',
          gap: 20,
        }}>
          <BrandLogo dark scale={2.05} />

          {/* E R P with thin neon-lime horizontal lines */}
          <div style={{ display: 'flex', alignItems: 'center', gap: 18, width: 'min(340px, 85%)', marginTop: 4 }}>
            <span style={{ flex: 1, height: 1.5, background: 'linear-gradient(90deg, transparent, #D9FF00)' }} />
            <span style={{ fontSize: 16, fontWeight: 500, letterSpacing: '0.52em', color: '#FFFFFF', paddingLeft: '0.52em' }}>
              ERP
            </span>
            <span style={{ flex: 1, height: 1.5, background: 'linear-gradient(270deg, transparent, #D9FF00)' }} />
          </div>

          <p style={{ fontSize: 'clamp(1.15rem, 1.9vw, 1.4rem)', fontWeight: 500, color: '#FFFFFF', margin: '4px 0' }}>
            Smarter Inventory. <span style={{ color: '#D9FF00', fontWeight: 600 }}>Stronger Business.</span>
          </p>

          <div style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(4, minmax(82px, 1fr))',
            gap: 8,
            marginTop: 8,
            width: '100%',
            maxWidth: 520,
          }}>
            {pillars.map((p, idx) => (
              <div
                key={p.label}
                style={{
                  borderRight: idx < pillars.length - 1 ? '1px solid rgba(255,255,255,0.14)' : 'none',
                  padding: '6px 8px',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 8,
                }}
              >
                <div style={{ color: '#FFFFFF', display: 'flex' }}>{p.icon}</div>
                <div style={{ fontSize: 11.5, fontWeight: 400, color: '#C4C9C2', lineHeight: 1.35 }}>{p.label}</div>
              </div>
            ))}
          </div>
        </div>

        {/* Right Glossy Smoked-Glass Login Card */}
        <div style={{ display: 'grid', placeItems: 'center' }}>
          <div style={{
            width: 'min(440px, 100%)',
            background: 'linear-gradient(155deg, rgba(30, 34, 31, 0.72) 0%, rgba(12, 15, 13, 0.86) 100%)',
            backdropFilter: 'blur(28px)',
            WebkitBackdropFilter: 'blur(28px)',
            border: '1px solid rgba(217, 255, 0, 0.24)',
            borderRadius: 26,
            padding: '38px 34px 30px',
            boxShadow: '0 28px 72px rgba(0, 0, 0, 0.78), 0 0 40px rgba(217, 255, 0, 0.06), inset 0 1px 0 rgba(255, 255, 255, 0.16)',
          }}>
            <h1 style={{ fontSize: 26, fontWeight: 600, color: '#FFFFFF', marginBottom: 6 }}>
              Welcome Back
            </h1>
            <p style={{ color: '#A8AEA7', fontSize: 14, marginBottom: 26 }}>
              Sign in to your GELAX ERP account.
            </p>

            <form onSubmit={submit}>
              <div className="field">
                <label className="field-label" htmlFor="email" style={{ color: '#E6EAE5' }}>Email / User ID</label>
                <div style={{ position: 'relative' }}>
                  <Mail size={16} style={{ position: 'absolute', left: 13, top: '50%', transform: 'translateY(-50%)', color: '#8A9189' }} />
                  <input
                    id="email"
                    className="login-input"
                    type="email"
                    autoComplete="username"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="Enter your email or user ID"
                    style={{ paddingLeft: 40, height: 42 }}
                  />
                </div>
              </div>

              <div className="field">
                <label className="field-label" htmlFor="password" style={{ color: '#E6EAE5' }}>Password</label>
                <div style={{ position: 'relative' }}>
                  <Lock size={16} style={{ position: 'absolute', left: 13, top: '50%', transform: 'translateY(-50%)', color: '#8A9189' }} />
                  <input
                    id="password"
                    className="login-input"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="Enter your password"
                    style={{ paddingLeft: 40, paddingRight: 42, height: 42 }}
                  />
                  <button
                    type="button"
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                    onClick={() => setShowPassword((s) => !s)}
                    style={{
                      position: 'absolute', right: 10, top: '50%', transform: 'translateY(-50%)',
                      background: 'none', border: 'none', color: '#8A9189', cursor: 'pointer', display: 'flex', padding: 4,
                    }}
                  >
                    {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                  </button>
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 22, fontSize: 13 }}>
                <label style={{ display: 'flex', gap: 8, alignItems: 'center', color: '#E2E6E1', cursor: 'pointer' }}>
                  <input
                    type="checkbox"
                    checked={rememberMe}
                    onChange={(e) => setRememberMe(e.target.checked)}
                    style={{ accentColor: '#D9FF00', width: 15, height: 15 }}
                  />
                  Remember me
                </label>
                <Link to="/forgot-password" style={{ color: '#D9FF00', fontWeight: 500 }}>
                  Forgot Password?
                </Link>
              </div>

              {error && (
                <div role="alert" style={{
                  background: 'rgba(228, 84, 84, 0.16)', border: '1px solid rgba(228, 84, 84, 0.35)',
                  color: '#FCA5A5', padding: '10px 12px', borderRadius: 10, fontSize: 13, marginBottom: 16,
                }}>
                  {error}
                </div>
              )}

              <button
                className="btn btn-lime"
                disabled={busy}
                type="submit"
                style={{ width: '100%', padding: '12px 16px', fontSize: 15, fontWeight: 700, borderRadius: 12 }}
              >
                {busy ? 'Signing in…' : (
                  <>
                    Sign In <ArrowRight size={17} />
                  </>
                )}
              </button>
            </form>

            <p style={{ marginTop: 22, color: '#A8AEA7', fontSize: 11.5, textAlign: 'center' }}>
              © {new Date().getFullYear()} GELAX ERP · Powered by <span style={{ color: '#D9FF00', fontWeight: 500 }}>Geeta Laxmi Enterprise</span>
            </p>
          </div>
        </div>
      </div>

      {/* Bottom Horizontal-Line Enterprise Attribution Footer (Screenshot C) */}
      <footer style={{
        position: 'relative',
        zIndex: 1,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 18,
        padding: '0 clamp(20px, 6vw, 80px) 24px',
        width: '100%',
      }}>
        <span style={{ flex: 1, height: 1, background: 'linear-gradient(90deg, transparent, rgba(255,255,255,0.22))' }} />
        <span style={{ fontSize: 11.5, letterSpacing: '0.32em', color: '#A8AEA7', textTransform: 'uppercase', whiteSpace: 'nowrap' }}>
          GEETA LAXMI ENTERPRISE
        </span>
        <span style={{ flex: 1, height: 1, background: 'linear-gradient(270deg, transparent, rgba(255,255,255,0.22))' }} />
      </footer>
    </div>
  );
}
