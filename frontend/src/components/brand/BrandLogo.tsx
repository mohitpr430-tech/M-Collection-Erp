export function BrandLogo({ size = 40, compact = false }: { size?: number; compact?: boolean }) {
  return (
    <div style={{ display: 'inline-flex', alignItems: 'center', gap: compact ? 10 : 14 }}>
      <svg width={size} height={size} viewBox="0 0 48 48" fill="none" aria-hidden="true">
        <defs>
          <linearGradient id="mc-ribbon-a" x1="6" y1="8" x2="28" y2="40" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#FFFFFF" />
            <stop offset="100%" stopColor="#CBD5E1" />
          </linearGradient>
          <linearGradient id="mc-ribbon-b" x1="20" y1="8" x2="42" y2="40" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#38BDF8" />
            <stop offset="55%" stopColor="#238BFF" />
            <stop offset="100%" stopColor="#1769FF" />
          </linearGradient>
        </defs>
        <rect x="2" y="2" width="44" height="44" rx="11" fill="#0B1220" stroke="rgba(148,163,184,0.22)" strokeWidth="1.2" />
        <path d="M10 35V14.5C10 13.1 11.7 12.4 12.7 13.4L24 25.2V33.5L15.5 24.4V35H10Z" fill="url(#mc-ribbon-a)" />
        <path d="M38 35V14.5C38 13.1 36.3 12.4 35.3 13.4L24 25.2V33.5L32.5 24.4V35H38Z" fill="url(#mc-ribbon-b)" />
      </svg>
      {!compact && (
        <div style={{ lineHeight: 1.15 }}>
          <div style={{ fontWeight: 700, fontSize: 15, color: '#F8FAFC', letterSpacing: '0.08em' }}>
            M COLLECTION <span style={{ color: '#38BDF8', fontWeight: 600 }}>ERP</span>
          </div>
          <div style={{ fontSize: 10, color: '#718096', letterSpacing: '0.22em', textTransform: 'uppercase', marginTop: 2 }}>
            Enterprise Suite
          </div>
        </div>
      )}
    </div>
  );
}
