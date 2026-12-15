import { useEffect, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Field, Input, Select, Button, Spinner, ErrorState, toast } from '../../components/ui';
import { companyApi, type CompanyView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** CORE-005 — Company Settings (M Collection, INR, Asia/Kolkata). */
export function CompanySettingsPage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const company = useQuery({ queryKey: ['company'], queryFn: companyApi.get });
  const [form, setForm] = useState<Record<string, string>>({});
  const [fyStartMonth, setFyStartMonth] = useState(4);

  useEffect(() => {
    const c = company.data;
    if (c) {
      setForm({
        name: c.name, legalName: c.legalName ?? '', email: c.email ?? '', phone: c.phone ?? '',
        addressLine1: c.addressLine1 ?? '', addressLine2: c.addressLine2 ?? '',
        city: c.city ?? '', state: c.state ?? '', postalCode: c.postalCode ?? '',
      });
      setFyStartMonth(c.fyStartMonth);
    }
  }, [company.data]);

  const save = useMutation({
    mutationFn: () => companyApi.update({
      name: form.name, legalName: form.legalName || undefined, email: form.email || undefined,
      phone: form.phone || undefined, addressLine1: form.addressLine1 || undefined,
      addressLine2: form.addressLine2 || undefined, city: form.city || undefined,
      state: form.state || undefined, postalCode: form.postalCode || undefined,
      countryCode: company.data?.countryCode, currency: company.data?.currency,
      timezone: company.data?.timezone, fyStartMonth,
    }),
    onSuccess: () => { toast('success', 'Company configuration saved'); void queryClient.invalidateQueries({ queryKey: ['company'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Save failed'),
  });

  if (company.isLoading) return <Spinner />;
  if (company.isError) return <ErrorState message={company.error instanceof Error ? company.error.message : 'Failed'} />;

  const c: CompanyView = company.data!;

  return (
    <>
      <PageHeader
        breadcrumb="Settings / Company"
        title="Company Configuration"
        subtitle="Single legal entity (Phase 1). GST configuration arrives in the dedicated GST phase."
      />
      <form className="card" onSubmit={(e: FormEvent) => { e.preventDefault(); if (hasPermission('COMPANY_UPDATE')) save.mutate(); }} style={{ maxWidth: 760 }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '0 16px' }}>
          <Field label="Company name" required><Input value={form.name ?? ''} required disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
          <Field label="Legal name"><Input value={form.legalName ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, legalName: e.target.value })} /></Field>
          <Field label="Business email"><Input type="email" value={form.email ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, email: e.target.value })} /></Field>
          <Field label="Phone"><Input value={form.phone ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, phone: e.target.value })} /></Field>
          <Field label="Address line 1"><Input value={form.addressLine1 ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, addressLine1: e.target.value })} /></Field>
          <Field label="Address line 2"><Input value={form.addressLine2 ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, addressLine2: e.target.value })} /></Field>
          <Field label="City"><Input value={form.city ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, city: e.target.value })} /></Field>
          <Field label="State"><Input value={form.state ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, state: e.target.value })} /></Field>
          <Field label="Postal code"><Input value={form.postalCode ?? ''} disabled={!hasPermission('COMPANY_UPDATE')} onChange={(e) => setForm({ ...form, postalCode: e.target.value })} /></Field>
          <Field label="Currency" hint="Default INR; change is a business decision for later phases"><Input value={c.currency} disabled /></Field>
          <Field label="Timezone" hint="Default Asia/Kolkata"><Input value={c.timezone} disabled /></Field>
          <Field label="Financial year starts" hint="Indian FY default: April">
            <Select value={fyStartMonth} disabled={!hasPermission('COMPANY_UPDATE')}
              onChange={(e) => setFyStartMonth(Number(e.target.value))}>
              {['January','February','March','April','May','June','July','August','September','October','November','December']
                .map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
            </Select>
          </Field>
        </div>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 8 }}>
          {hasPermission('COMPANY_UPDATE') && <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Save changes'}</Button>}
        </div>
      </form>
    </>
  );
}
