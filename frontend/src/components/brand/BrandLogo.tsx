/**
 * Custom sharp vector GELAX wordmark (never cropped, never stretched, no black box).
 * All five letters (G-E-L-A-X) are typeset with the signature neon-lime chevron
 * integrated into the X.
 */
export function BrandLogo({
  compact = false,
  dark = true,
  scale = 1,
}: {
  compact?: boolean;
  dark?: boolean;
  scale?: number;
}) {
  if (compact) {
    return (
      <div
        aria-label="GELAX ERP"
        style={{
          width: 34,
          height: 34,
          borderRadius: 10,
          background: '#D9FF00',
          color: '#080A09',
          display: 'grid',
          placeItems: 'center',
          fontWeight: 800,
          fontSize: 17,
          letterSpacing: '-0.02em',
        }}
      >
        G
      </div>
    );
  }

  const w = Math.round(148 * scale);
  const h = Math.round(36 * scale);
  const textFill = dark ? 'url(#gelax-silver)' : '#202124';

  return (
    <svg
      width={w}
      height={h}
      viewBox="0 0 320 76"
      fill="none"
      role="img"
      aria-label="GELAX"
      style={{ display: 'block', overflow: 'visible' }}
    >
      <defs>
        <linearGradient id="gelax-silver" x1="0" y1="0" x2="0" y2="70" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#FFFFFF" />
          <stop offset="100%" stopColor="#CBD5E1" />
        </linearGradient>
        <linearGradient id="gelax-lime" x1="250" y1="42" x2="295" y2="68" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#D9FF00" />
          <stop offset="100%" stopColor="#A6D600" />
        </linearGradient>
      </defs>

      {/* G */}
      <path
        d="M14 14 H56 V24 H22 V54 H46 V41 H34 V32 H58 V58 C58 62 55 64 50 64 H14 C8 64 6 61 6 56 V22 C6 17 8 14 14 14 Z"
        fill={textFill}
      />
      {/* E */}
      <path
        d="M72 14 H122 V24 H84 V34 H114 V43 H84 V54 H122 V64 H72 Z"
        fill={textFill}
      />
      {/* L */}
      <path
        d="M136 14 H148 V54 H184 V64 H136 Z"
        fill={textFill}
      />
      {/* A */}
      <path
        d="M214 14 H228 L254 64 H240 L234 52 H208 L202 64 H188 L214 14 Z M212 43 H230 L221 25 L212 43 Z"
        fill={textFill}
      />
      {/* X upper/outer strokes */}
      <path
        d="M260 14 H275 L289 33 L303 14 H318 L296 41 L318 64 H303 L289 47 L275 64 H260 L282 41 Z"
        fill={textFill}
      />
      {/* Distinctive Neon-Lime Chevron Signature integrated under/into X */}
      <path
        d="M273 64 L289 46 L305 64 H295 L289 56 L283 64 Z"
        fill="url(#gelax-lime)"
      />
    </svg>
  );
}
