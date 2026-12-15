/** Formatting helpers (INR currency per company config, dates in IST-style display). */
export function formatInr(value?: number | string | null, currency = 'INR'): string {
  if (value === null || value === undefined || value === '') return '—';
  const n = typeof value === 'string' ? Number(value) : value;
  if (Number.isNaN(n)) return String(value);
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency, maximumFractionDigits: 2 }).format(n);
}

export function formatDate(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  return new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeStyle: 'short' }).format(d);
}

export function formatDateOnly(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  return new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium' }).format(d);
}

/** Uppercase display for snake-case statuses: AWAITING_REVIEW → AWAITING REVIEW */
export function statusLabel(s: string): string {
  return s.replaceAll('_', ' ');
}
