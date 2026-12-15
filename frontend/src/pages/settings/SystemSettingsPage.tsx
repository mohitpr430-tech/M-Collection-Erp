import { useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Button, Input, Spinner, ErrorState, toast } from '../../components/ui';
import { settingsApi } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** System settings: SKU template, barcode strategy, media & import limits (SETTINGS_*). */
export function SystemSettingsPage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const settings = useQuery({ queryKey: ['settings'], queryFn: settingsApi.all });
  const [drafts, setDrafts] = useState<Record<string, string>>({});

  const save = useMutation({
    mutationFn: ({ key, value }: { key: string; value: unknown }) => settingsApi.update(key, value),
    onSuccess: () => { toast('success', 'Setting saved'); void queryClient.invalidateQueries({ queryKey: ['settings'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Save failed'),
  });

  if (settings.isLoading) return <Spinner />;
  if (settings.isError) return <ErrorState message={settings.error instanceof Error ? settings.error.message : 'Failed'} />;

  const data = settings.data!;
  const editable = hasPermission('SETTINGS_UPDATE');

  const stringDraft = (key: string, path: string, fallback: string) => {
    const dk = `${key}.${path}`;
    if (drafts[dk] !== undefined) return drafts[dk];
    const cfg = data[key] as Record<string, unknown> | undefined;
    // traverse a.b.c paths
    let node: unknown = cfg;
    for (const part of path.split('.')) {
      if (node && typeof node === 'object' && part in (node as Record<string, unknown>)) {
        node = (node as Record<string, unknown>)[part];
      } else return fallback;
    }
    return typeof node === 'string' || typeof node === 'number' ? String(node) : fallback;
  };

  const setDraft = (key: string, path: string, value: string) =>
    setDrafts({ ...drafts, [`${key}.${path}`]: value });

  const saveField = (key: string, path: string) => {
    const cfg = { ...(data[key] as Record<string, unknown>) };
    const parts = path.split('.');
    let node: Record<string, unknown> = cfg;
    for (const p of parts.slice(0, -1)) node = node[p] as Record<string, unknown>;
    node[parts[parts.length - 1]] = drafts[`${key}.${path}`];
    save.mutate({ key, value: cfg });
  };

  const rows: { key: string; path: string; label: string; hint: string }[] = [
    { key: 'sku_generation', path: 'template', label: 'SKU template', hint: 'Tokens: {CAT} {ORIGIN} {BRAND} {ARTICLE} {COLOR} {SIZE} {SEQ}. Example: MC-{CAT}-{ORIGIN}-{BRAND}-{ARTICLE}-{COLOR}-{SIZE} → MC-SHO-CH-NK-AF1-WHT-UK09' },
    { key: 'barcode_generation', path: 'publicLookupBaseUrl', label: 'Public lookup base URL (QR)', hint: 'QR codes encode this URL + "/" + barcode code. Google Lens opens it directly.' },
    { key: 'barcode_generation', path: 'defaultSymbology', label: 'Default barcode symbology', hint: 'CODE128 or QR' },
    { key: 'media_limits', path: 'maxFileSizeMb', label: 'Max image size (MB)', hint: 'Applies to product media uploads' },
    { key: 'import_limits', path: 'maxRows', label: 'Max CSV import rows', hint: 'Files larger are rejected at validation' },
  ];

  return (
    <>
      <PageHeader
        breadcrumb="Settings / System"
        title="System Settings"
        subtitle="Administrator-configurable runtime configuration. Stored in the database, applied immediately."
      />
      <div className="card" style={{ maxWidth: 760 }}>
        {rows.map((r) => (
          <div key={`${r.key}.${r.path}`} className="field">
            <label className="field-label">{r.label}</label>
            <div style={{ display: 'flex', gap: 8 }}>
              <Input value={stringDraft(r.key, r.path, '')} disabled={!editable}
                onChange={(e) => setDraft(r.key, r.path, e.target.value)} />
              {editable && drafts[`${r.key}.${r.path}`] !== undefined && (
                <Button small onClick={() => saveField(r.key, r.path)} disabled={save.isPending}>Save</Button>
              )}
            </div>
            <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{r.hint}</span>
          </div>
        ))}
        {!editable && <p style={{ color: 'var(--ink-muted)', fontSize: 'var(--text-sm)' }}>Read-only view — SETTINGS_UPDATE permission required to change values.</p>}
      </div>
    </>
  );
}
