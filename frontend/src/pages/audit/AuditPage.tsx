import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { PageHeader, TableWrap, Pagination, Select, Spinner, ErrorState, EmptyState, DebouncedInput } from '../../components/ui';
import { auditApi, type AuditView } from '../../api/entities';
import { formatDate } from '../../lib/format';

/** USER-005 / PROD-013 support — Audit trail viewer (AUDIT_VIEW). */
export function AuditPage() {
  const [entityType, setEntityType] = useState('');
  const [action, setAction] = useState('');
  const [actor, setActor] = useState('');
  const [page, setPage] = useState(0);

  const logs = useQuery({
    queryKey: ['audit', entityType, action, actor, page],
    queryFn: () => auditApi.list({ entityType: entityType || undefined, action: action || undefined, actor: actor || undefined, page }),
  });

  return (
    <>
      <PageHeader
        breadcrumb="Administration / Audit"
        title="Audit Log"
        subtitle="Immutable record of critical operations. UPDATE/DELETE is blocked at the database level."
      />
      <div className="card" style={{ padding: 14, marginBottom: 14, display: 'flex', gap: 10, flexWrap: 'wrap' }}>
        <DebouncedInput placeholder="Filter by actor email…" aria-label="Filter actor" value={actor} onChange={(v) => { setActor(v); setPage(0); }} style={{ width: 240 }} />
        <Select aria-label="Filter entity type" value={entityType} onChange={(e) => { setEntityType(e.target.value); setPage(0); }} style={{ width: 190, height: 38 }}>
          <option value="">All entities</option>
          {['USER', 'ROLE', 'COMPANY', 'CATEGORY', 'BRAND', 'ATTRIBUTE', 'PRODUCT', 'PRODUCT_VARIANT', 'PRODUCT_MEDIA', 'IMPORT_JOB', 'SETTINGS'].map((t) => (
            <option key={t} value={t}>{t}</option>
          ))}
        </Select>
        <DebouncedInput placeholder="Filter by action, e.g. SKU_GENERATED" aria-label="Filter action" value={action} onChange={(v) => { setAction(v.toUpperCase()); setPage(0); }} style={{ width: 260 }} />
      </div>

      {logs.isLoading && <Spinner />}
      {logs.isError && <ErrorState message={logs.error instanceof Error ? logs.error.message : 'Failed'} onRetry={() => void logs.refetch()} />}
      {logs.data && logs.data.totalElements === 0 && (
        <div className="card"><EmptyState title="No audit entries" description="Actions on users, catalog, products, variants, SKUs, barcodes, prices and settings appear here." /></div>
      )}
      {logs.data && logs.data.totalElements > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>When</th><th>Action</th><th>Entity</th><th>Actor</th><th>IP</th><th>Correlation</th><th>Details</th></tr></thead>
            <tbody>
              {logs.data.content.map((a: AuditView) => (
                <tr key={a.id}>
                  <td style={{ whiteSpace: 'nowrap' }}>{formatDate(a.occurredAt)}</td>
                  <td style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{a.action}</td>
                  <td style={{ fontSize: 'var(--text-sm)' }}>{a.entityType}{a.entityId ? ` · ${a.entityId.slice(0, 8)}…` : ''}</td>
                  <td>{a.actorUsername ?? 'system'}</td>
                  <td style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{a.ipAddress ?? '—'}</td>
                  <td style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{a.correlationId ?? '—'}</td>
                  <td style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)', maxWidth: 340, overflowWrap: 'anywhere' }}>{a.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <Pagination page={page} size={logs.data.size} totalElements={logs.data.totalElements} onPage={setPage} />
        </TableWrap>
      )}
    </>
  );
}
