import { useState } from 'react';

export function ProductThumbnail({
  mainImageId,
  alt = 'Shoe product',
  size = 42,
}: {
  mainImageId?: string | null;
  alt?: string;
  size?: number;
}) {
  const [broken, setBroken] = useState(false);

  if (mainImageId && !broken) {
    return (
      <img
        src={`/api/v1/public/media/${mainImageId}/raw`}
        alt={alt}
        onError={() => setBroken(true)}
        style={{
          width: size,
          height: size,
          objectFit: 'cover',
          borderRadius: 10,
          border: '1px solid var(--border)',
          background: '#F5F6F3',
          flexShrink: 0,
        }}
      />
    );
  }

  return (
    <div
      aria-label="Default shoe placeholder"
      style={{
        width: size,
        height: size,
        borderRadius: 10,
        border: '1px solid var(--border)',
        background: '#F5F6F3',
        color: '#777D78',
        display: 'grid',
        placeItems: 'center',
        flexShrink: 0,
      }}
    >
      <svg width={Math.round(size * 0.54)} height={Math.round(size * 0.54)} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
        <path d="M3 16h18v2a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2z" />
        <path d="M4 16l2.5-6.5L10 12l3-4 4 4.5c1.5.5 3.5 1.2 4 3.5" />
      </svg>
    </div>
  );
}
