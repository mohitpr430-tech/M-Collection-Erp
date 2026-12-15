import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, Button, Field, Input, Select, Spinner, ErrorState, EmptyState, toast, TableWrap,
} from '../../components/ui';
import { barcodeExtApi, type LookupSettingsView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** BAR-006 — Barcode Lookup Settings (public QR visibility policy; audited). */
export function LookupSettingsPage() {
  const { hasPermission } = useAuth();
  const queryClient = useQueryClient();
  const settings = useQuery({ queryKey: ['lookup-settings'], queryFn: barcodeExtApi.lookupSettings });
  const [form, setForm] = useState<LookupSettingsView | null>(null);

  useEffect(() => { if (settings.data && !form) setForm(settings.data); }, [settings.data, form]);

  const save = useMutation({
    mutationFn: () => barcodeExtApi.updateLookupSettings(form!),
    onSuccess: () => {
      toast('success', 'Public lookup policy saved (audit-logged)');
      void queryClient.invalidateQueries({ queryKey: ['lookup-settings'] });
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  if (settings.isLoading) return <Spinner />;
  if (settings.isError) return <ErrorState message={String(settings.error)} onRetry={() => void settings.refetch()} />;
  if (!form) return null;

  return (
    <>
      <PageHeader
        breadcrumb="Barcode / Lookup settings"
        title="QR Lookup Settings"
        subtitle="What the public Google-Lens lookup page may show — cost, margin, customer and supplier data are never exposed"
      />
      {!hasPermission('BARCODE_LOOKUP_SETTINGS') ? (
        <div className="card"><EmptyState title="Read-only" description="You can view the policy but only administrators with BARCODE_LOOKUP_SETTINGS can change it." /></div>
      ) : (
        <div className="card" style={{ padding: 16, maxWidth: 560, display: 'grid', gap: 12 }}>
          <Toggle label="Show availability (total available quantity)" value={form.showAvailability}
                  onChange={(v) => setForm({ ...form, showAvailability: v })} />
          <Toggle label="Show location (warehouse / rack / shelf) — PUBLIC" value={form.showLocation}
                  onChange={(v) => setForm({ ...form, showLocation: v })} />
          {form.showLocation && (
            <p style={{ margin: 0, padding: 10, background: 'var(--warning-bg, #fff7ed)', borderRadius: 8, fontSize: 'var(--text-sm)', color: 'var(--warning)' }}>
              Security trade-off: with location on, anyone scanning a label sees exactly which shelf stores the item.
              Disable it if labels may leave the building.
            </p>
          )}
          <Toggle label="Show product image" value={form.showProductImage} onChange={(v) => setForm({ ...form, showProductImage: v })} />
          <Toggle label="Allow legacy lookup by barcode code" value={form.allowCodeLookup} onChange={(v) => setForm({ ...form, allowCodeLookup: v })} />
          <Button onClick={() => save.mutate()} disabled={save.isPending}>Save policy</Button>
        </div>
      )}
    </>
  );
}

function Toggle({ label, value, onChange }: { label: string; value: boolean; onChange: (v: boolean) => void }) {
  return (
    <label style={{ display: 'flex', gap: 10, alignItems: 'center', fontSize: 'var(--text-sm)' }}>
      <input type="checkbox" checked={value} onChange={(e) => onChange(e.target.checked)} />
      {label}
    </label>
  );
}
