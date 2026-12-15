import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Spinner, EmptyState, Button } from '../../components/ui';
import { barcodeExtApi } from '../../api/entities';
import { LookupResultCard } from '../barcode/ScannerPage';

/**
 * BAR-005 — Public QR Lookup Page (Google Lens target), mobile-first.
 * Route /l/:token is PUBLIC: no authentication, policy-controlled fields,
 * rate-limited server-side. Cost/margin/customer/supplier data are never
 * included in the response.
 */
export function PublicLookupPage() {
  const { token } = useParams<{ token: string }>();
  const lookup = useQuery({
    queryKey: ['public-lookup', token],
    queryFn: () => barcodeExtApi.publicTokenLookup(token!),
    retry: false,
  });

  return (
    <div style={{ minHeight: '100vh', background: 'var(--workspace, #F8FAFC)', padding: '24px 16px' }}>
      <div style={{ maxWidth: 520, margin: '0 auto' }}>
        <div style={{ display: 'flex', alignItems: 'baseline', gap: 8, marginBottom: 18 }}>
          <span style={{ fontWeight: 700, color: 'var(--navy)', fontSize: 18 }}>M COLLECTION</span>
          <span style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>Product lookup</span>
        </div>
        {!token ? (
          <div className="card"><EmptyState title="Invalid link" description="Open the QR label with your phone camera (Google Lens)." /></div>
        ) : lookup.isLoading ? (
          <Spinner />
        ) : lookup.isError ? (
          <div className="card"><EmptyState
            title="Product not found"
            description="This label's code is unknown or has been revoked. Try scanning the QR again or contact store staff."
          /></div>
        ) : (
          <>
            <LookupResultCard result={lookup.data as Parameters<typeof LookupResultCard>[0]['result']} publicView />
            <p style={{ marginTop: 16, color: 'var(--ink-tertiary)', fontSize: 'var(--text-xs)', textAlign: 'center' }}>
              Stock and shelf information resolves live — the same label keeps working after stock moves.
            </p>
          </>
        )}
        <div style={{ marginTop: 20, textAlign: 'center' }}>
          <a href="/login" style={{ color: 'var(--ink-tertiary)', fontSize: 'var(--text-sm)' }}>ERP staff sign-in</a>
        </div>
        <Button
          variant="secondary"
          onClick={() => window.location.reload()}
          style={{ marginTop: 8 }}
        >Refresh</Button>
      </div>
    </div>
  );
}
