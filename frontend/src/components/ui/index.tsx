/**
 * M COLLECTION ERP design system — reusable primitives (§19).
 * Restrained enterprise look: navy/blue palette, subtle borders, no gradients.
 */
import { useEffect, useRef, useState, type ButtonHTMLAttributes, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react';
import { createPortal } from 'react-dom';
import { X } from 'lucide-react';

/* ------------------------------------------------------------------ Button */
type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'success';
interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  small?: boolean;
}

export function Button({ variant = 'primary', small, className, ...rest }: ButtonProps) {
  return (
    <button
      className={`btn ${className ?? ''}`}
      style={{
        display: 'inline-flex', alignItems: 'center', gap: 6,
        padding: small ? '5px 10px' : '8px 14px',
        fontSize: small ? 'var(--text-xs)' : 'var(--text-md)',
        fontWeight: 600, borderRadius: 'var(--radius-md)', cursor: 'pointer',
        border: 'none', transition: 'filter 120ms ease, background 120ms ease',
        opacity: rest.disabled ? 0.55 : 1,
        ...(variant === 'primary' ? { background: 'linear-gradient(135deg, #1769FF 0%, #238BFF 100%)', color: '#fff', boxShadow: '0 2px 10px rgba(23, 105, 255, 0.28)' } :
            variant === 'secondary' ? { background: 'rgba(17, 26, 41, 0.88)', color: 'var(--ink)', border: '1px solid var(--border-strong)' } :
            variant === 'ghost' ? { background: 'transparent', color: 'var(--ink-secondary)' } :
            variant === 'danger' ? { background: 'var(--danger)', color: '#fff' } :
            { background: 'var(--success)', color: '#fff' }),
      }}
      {...rest}
    />
  );
}

/* ------------------------------------------------------------------- Field */
interface FieldProps {
  label: string;
  required?: boolean;
  error?: string;
  children: ReactNode;
  hint?: string;
}

export function Field({ label, required, error, children, hint }: FieldProps) {
  return (
    <div className="field">
      <label className="field-label">
        {label}
        {required && <span className="required">*</span>}
      </label>
      {children}
      {hint && !error && <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{hint}</span>}
      {error && <span className="field-error">{error}</span>}
    </div>
  );
}

export function Input({ invalid, ...rest }: InputHTMLAttributes<HTMLInputElement> & { invalid?: boolean }) {
  return <input className={`input ${invalid ? 'invalid' : ''}`} {...rest} />;
}

export function Textarea({ invalid, ...rest }: TextareaHTMLAttributes<HTMLTextAreaElement> & { invalid?: boolean }) {
  return <textarea className={`textarea ${invalid ? 'invalid' : ''}`} {...rest} />;
}

export function Select({ invalid, children, ...rest }: SelectHTMLAttributes<HTMLSelectElement> & { invalid?: boolean }) {
  return <select className={`select ${invalid ? 'invalid' : ''}`} {...rest}>{children}</select>;
}

/* ------------------------------------------------------------------- Badge */
export function Badge({ tone, children }: { tone: 'success' | 'warning' | 'danger' | 'neutral' | 'muted'; children: ReactNode }) {
  return <span className={`badge ${tone}`}>{children}</span>;
}

export function StatusBadge({ status }: { status: string }) {
  const tone = status === 'ACTIVE' || status === 'COMMITTED' || status === 'VALID'
    ? 'success' : status === 'DRAFT' || status === 'AWAITING_REVIEW' || status === 'PENDING'
    ? 'warning' : status === 'ARCHIVED' || status === 'INACTIVE' || status === 'FAILED'
    ? 'danger' : 'muted';
  return <Badge tone={tone}>{status.replaceAll('_', ' ')}</Badge>;
}

/* ------------------------------------------------------------------- Modal */
export function Modal({ open, title, onClose, children, width = 520 }: {
  open: boolean; title: string; onClose: () => void; children: ReactNode; width?: number;
}) {
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);
  if (!open) return null;
  return createPortal(
    <div role="dialog" aria-modal="true" aria-label={title}
      onClick={onClose}
      style={{ position: 'fixed', inset: 0, background: 'rgba(5, 7, 11, 0.72)', backdropFilter: 'blur(6px)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 100, padding: 16 }}>
      <div onClick={(e) => e.stopPropagation()}
        style={{ background: 'rgba(13, 20, 32, 0.96)', border: '1px solid var(--border-strong)', borderRadius: 'var(--radius-lg)', width: 'min(100%, ' + width + 'px)', maxHeight: '90vh', overflow: 'auto', boxShadow: 'var(--shadow-md)' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '14px 20px', borderBottom: '1px solid var(--border)', position: 'sticky', top: 0, background: 'rgba(13, 20, 32, 0.98)', zIndex: 1 }}>
          <h3 style={{ fontSize: 'var(--text-lg)' }}>{title}</h3>
          <button aria-label="Close" onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--ink-muted)', display: 'flex' }}>
            <X size={18} />
          </button>
        </div>
        <div style={{ padding: 20 }}>{children}</div>
      </div>
    </div>,
    document.body,
  );
}

/* ------------------------------------------------------------------ Drawer */
export function Drawer({ open, title, onClose, children, footer }: {
  open: boolean; title: ReactNode; onClose: () => void; children: ReactNode; footer?: ReactNode;
}) {
  if (!open) return null;
  return createPortal(
    <div role="dialog" aria-modal="true" onClick={onClose}
      style={{ position: 'fixed', inset: 0, background: 'rgba(5, 7, 11, 0.65)', backdropFilter: 'blur(4px)', zIndex: 90 }}>
      <aside onClick={(e) => e.stopPropagation()}
        style={{
          position: 'absolute', top: 0, right: 0, bottom: 0, width: 'min(560px, 100vw)',
          background: 'rgba(13, 20, 32, 0.97)', borderLeft: '1px solid var(--border-strong)', boxShadow: 'var(--shadow-drawer)', display: 'flex', flexDirection: 'column',
        }}>
        <header style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '14px 20px', borderBottom: '1px solid var(--border)' }}>
          <h3 style={{ fontSize: 'var(--text-lg)' }}>{title}</h3>
          <button aria-label="Close" onClick={onClose} style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--ink-muted)', display: 'flex' }}>
            <X size={18} />
          </button>
        </header>
        <div style={{ flex: 1, overflow: 'auto', padding: 20 }}>{children}</div>
        {footer && <footer style={{ borderTop: '1px solid var(--border)', padding: 14, display: 'flex', gap: 8, justifyContent: 'flex-end' }}>{footer}</footer>}
      </aside>
    </div>,
    document.body,
  );
}

/* ------------------------------------------------------------------ Table */
export function TableWrap({ children }: { children: ReactNode }) {
  return <div className="table-wrap">{children}</div>;
}

/* -------------------------------------------------------------- Pagination */
export function Pagination({ page, size, totalElements, onPage }: {
  page: number; size: number; totalElements: number; onPage: (page: number) => void;
}) {
  const totalPages = Math.max(1, Math.ceil(totalElements / size));
  if (totalElements === 0) return null;
  return (
    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 14px', fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', flexWrap: 'wrap', gap: 8 }}>
      <span>
        {totalElements === 0 ? 0 : page * size + 1}–{Math.min((page + 1) * size, totalElements)} of {totalElements}
      </span>
      <div style={{ display: 'flex', gap: 6 }}>
        <Button variant="secondary" small disabled={page === 0} onClick={() => onPage(page - 1)}>Previous</Button>
        <span style={{ alignSelf: 'center', padding: '0 6px' }}>Page {page + 1} / {totalPages}</span>
        <Button variant="secondary" small disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>Next</Button>
      </div>
    </div>
  );
}

/* ------------------------------------------------------------- Empty/Error */
export function EmptyState({ title, description, action }: { title: string; description?: string; action?: ReactNode }) {
  return (
    <div style={{ textAlign: 'center', padding: '48px 24px', color: 'var(--ink-secondary)' }}>
      <div style={{ width: 44, height: 44, margin: '0 auto 12px', borderRadius: 'var(--radius-lg)', background: 'var(--blue-soft)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--blue)', fontWeight: 700, fontSize: 18 }}>M</div>
      <h3 style={{ color: 'var(--ink)', fontSize: 'var(--text-lg)', marginBottom: 6 }}>{title}</h3>
      {description && <p style={{ fontSize: 'var(--text-md)', maxWidth: 460, margin: '0 auto 16px' }}>{description}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div role="alert" style={{ textAlign: 'center', padding: '40px 24px' }}>
      <p style={{ color: 'var(--danger)', fontWeight: 600, marginBottom: 8 }}>Something went wrong</p>
      <p style={{ color: 'var(--ink-secondary)', marginBottom: 16, fontSize: 'var(--text-md)' }}>{message}</p>
      {onRetry && <Button variant="secondary" onClick={onRetry}>Try again</Button>}
    </div>
  );
}

export function Spinner({ label = 'Loading' }: { label?: string }) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: 24, color: 'var(--ink-secondary)' }} role="status" aria-live="polite">
      <span aria-hidden style={{
        width: 18, height: 18, borderRadius: '50%', border: '2px solid var(--border-strong)',
        borderTopColor: 'var(--blue)', display: 'inline-block', animation: 'mc-spin 0.8s linear infinite',
      }} />
      {label}
      <style>{'@keyframes mc-spin { to { transform: rotate(360deg); } }'}</style>
    </div>
  );
}

/* ------------------------------------------------------------- PageHeader */
export function PageHeader({ title, subtitle, actions, breadcrumb }: {
  title: string; subtitle?: string; actions?: ReactNode; breadcrumb?: ReactNode;
}) {
  return (
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: 20 }}>
      <div>
        {breadcrumb && <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', marginBottom: 4 }}>{breadcrumb}</div>}
        <h2 style={{ fontSize: 'var(--text-2xl)', color: 'var(--navy)' }}>{title}</h2>
        {subtitle && <p style={{ color: 'var(--ink-secondary)', marginTop: 4, fontSize: 'var(--text-md)' }}>{subtitle}</p>}
      </div>
      {actions && <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>{actions}</div>}
    </div>
  );
}

/* ------------------------------------------------------------------ Toast */
interface ToastItem { id: number; kind: 'success' | 'error' | 'info'; message: string; }

let toastId = 0;
const toastListeners = new Set<(items: ToastItem[]) => void>();
let toastItems: ToastItem[] = [];

export function toast(kind: ToastItem['kind'], message: string): void {
  const item: ToastItem = { id: ++toastId, kind, message };
  toastItems = [...toastItems, item];
  toastListeners.forEach((l) => l(toastItems));
  setTimeout(() => {
    toastItems = toastItems.filter((t) => t.id !== item.id);
    toastListeners.forEach((l) => l(toastItems));
  }, 4200);
}

export function ToastHost() {
  const [, force] = useState(0);
  useEffect(() => {
    const listener = () => force((n) => n + 1);
    toastListeners.add(listener);
    return () => { toastListeners.delete(listener); };
  }, []);
  return createPortal(
    <div aria-live="polite" style={{ position: 'fixed', bottom: 16, left: '50%', transform: 'translateX(-50%)', display: 'flex', flexDirection: 'column', gap: 8, zIndex: 200, width: 'min(92vw, 420px)' }}>
      {toastItems.map((t) => (
        <div key={t.id}
          style={{
            background: t.kind === 'success' ? 'var(--success)' : t.kind === 'error' ? 'var(--danger)' : '#111A29',
            border: '1px solid rgba(148, 163, 184, 0.22)',
            color: '#fff', padding: '10px 14px', borderRadius: 'var(--radius-md)',
            boxShadow: 'var(--shadow-md)', fontSize: 'var(--text-md)',
          }}>
          {t.message}
        </div>
      ))}
    </div>,
    document.body,
  );
}

/* ---------------------------------------------------------------- Search */
export function DebouncedInput({ value, onChange, delay = 350, ...rest }: Omit<InputHTMLAttributes<HTMLInputElement>, 'onChange'> & { onChange: (v: string) => void; delay?: number }) {
  const [inner, setInner] = useState(value);
  const timer = useRef<number | undefined>(undefined);
  useEffect(() => setInner(value), [value]);
  return (
    <input
      {...rest}
      className="input"
      value={inner}
      onChange={(e) => {
        const v = e.target.value;
        setInner(v);
        window.clearTimeout(timer.current);
        timer.current = window.setTimeout(() => onChange(v), delay);
      }}
    />
  );
}
