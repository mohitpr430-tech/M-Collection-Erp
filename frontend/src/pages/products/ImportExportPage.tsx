import { useRef, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Button, Spinner, ErrorState, EmptyState, StatusBadge, toast } from '../../components/ui';
import { importExportApi, type ImportJobView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';
import { formatDate } from '../../lib/format';

/** PROD-012 — Bulk Import/Export: template download, preview-before-commit, row errors, history. */
export function ImportExportPage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const fileInput = useRef<HTMLInputElement>(null);
  const [activeJob, setActiveJob] = useState<string | null>(null);

  const history = useQuery({ queryKey: ['import-history'], queryFn: () => importExportApi.history() });
  const job = useQuery({
    queryKey: ['import-job', activeJob],
    queryFn: () => importExportApi.job(activeJob!),
    enabled: Boolean(activeJob),
  });

  const upload = useMutation({
    mutationFn: (file: File) => importExportApi.upload(file),
    onSuccess: (j) => {
      toast('success', `Validated: ${j.validRows} valid, ${j.errorRows} with errors`);
      setActiveJob(j.id);
      void queryClient.invalidateQueries({ queryKey: ['import-history'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Upload failed'),
  });

  const commit = useMutation({
    mutationFn: (id: string) => importExportApi.commit(id),
    onSuccess: (j) => {
      toast('success', `Import committed — ${j.errorSummary ?? ''}`);
      void queryClient.invalidateQueries({ queryKey: ['import-history'] });
      void queryClient.invalidateQueries({ queryKey: ['import-job', j.id] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Commit failed'),
  });

  const downloadTemplate = async () => {
    const blob = await importExportApi.template();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = 'mcollection-products-template.csv'; a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <>
      <PageHeader
        breadcrumb="Products & Inventory / Import-Export"
        title="Bulk Import / Export"
        subtitle="CSV with validation preview. Invalid rows are reported, never silently committed."
        actions={
          <>
            <Button variant="secondary" onClick={downloadTemplate}>Download template</Button>
            {hasPermission('PRODUCT_EXPORT') && (
              <Button variant="secondary" onClick={() => {
                const a = document.createElement('a');
                a.href = importExportApi.exportUrl(); a.download = 'mcollection-products-export.csv'; a.click();
              }}>Export CSV</Button>
            )}
            {hasPermission('PRODUCT_IMPORT') && (
              <>
                <input ref={fileInput} type="file" accept=".csv,text/csv" hidden
                  onChange={(e) => { const f = e.target.files?.[0]; if (f) upload.mutate(f); e.target.value = ''; }} />
                <Button disabled={upload.isPending} onClick={() => fileInput.current?.click()}>
                  {upload.isPending ? 'Validating…' : '+ Import CSV'}
                </Button>
              </>
            )}
          </>
        }
      />

      {activeJob && (
        <section className="card" style={{ marginBottom: 16 }}>
          <h3 style={{ color: 'var(--navy)', marginBottom: 8 }}>Import job review</h3>
          {job.isLoading && <Spinner />}
          {job.data && (
            <>
              <div style={{ display: 'flex', gap: 18, flexWrap: 'wrap', marginBottom: 12 }}>
                <div><span style={statLabel}>File</span><strong>{job.data.job.fileName}</strong></div>
                <div><span style={statLabel}>Total rows</span><strong>{job.data.job.totalRows}</strong></div>
                <div><span style={{ ...statLabel, color: 'var(--success)' }}>Valid</span><strong>{job.data.job.validRows}</strong></div>
                <div><span style={{ ...statLabel, color: 'var(--danger)' }}>Errors</span><strong>{job.data.job.errorRows}</strong></div>
                <div><span style={statLabel}>Status</span><StatusBadge status={job.data.job.status} /></div>
              </div>
              {job.data.errorRows.length > 0 && (
                <div style={{ maxHeight: 220, overflowY: 'auto', border: '1px solid var(--border)', borderRadius: 'var(--radius-md)' }}>
                  <table className="erp-table" style={{ minWidth: 0 }}>
                    <thead><tr><th>Row</th><th>Errors</th></tr></thead>
                    <tbody>
                      {job.data.errorRows.map((r) => (
                        <tr key={r.rowNumber}>
                          <td>{r.rowNumber}</td>
                          <td style={{ color: 'var(--danger)' }}>{r.errorMessages}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              {job.data.job.status === 'AWAITING_REVIEW' && hasPermission('PRODUCT_IMPORT') && (
                <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 12 }}>
                  <Button onClick={() => commit.mutate(job.data!.job.id)} disabled={commit.isPending}>
                    {commit.isPending ? 'Committing…' : `Commit ${job.data.job.validRows} valid rows`}
                  </Button>
                </div>
              )}
            </>
          )}
        </section>
      )}

      <h3 style={{ color: 'var(--navy)', margin: '6px 0 10px' }}>Job history</h3>
      {history.data && history.data.length === 0 && (
        <div className="card"><EmptyState title="No import/export jobs yet" description="Download the template, fill it, and run an import — validation happens before anything is written." /></div>
      )}
      {history.data && history.data.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>When</th><th>File</th><th>Type</th><th className="num">Rows</th><th className="num">Valid</th><th className="num">Errors</th><th>Status</th></tr></thead>
            <tbody>
              {history.data.map((j) => (
                <tr key={j.id} onClick={() => setActiveJob(j.id)} style={{ cursor: 'pointer' }}>
                  <td>{formatDate(j.createdAt)}</td>
                  <td>{j.fileName ?? '—'}</td>
                  <td>{j.jobType}</td>
                  <td className="num">{j.totalRows}</td>
                  <td className="num" style={{ color: 'var(--success)' }}>{j.validRows}</td>
                  <td className="num" style={{ color: j.errorRows > 0 ? 'var(--danger)' : undefined }}>{j.errorRows}</td>
                  <td><StatusBadge status={j.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}
    </>
  );
}

const statLabel: React.CSSProperties = { fontSize: 'var(--text-xs)', color: 'var(--ink-muted)', textTransform: 'uppercase', marginRight: 6 };
