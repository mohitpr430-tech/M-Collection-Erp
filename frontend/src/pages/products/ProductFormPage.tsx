import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { useNavigate, useParams, Link } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Field, Input, Textarea, Select, Button, Spinner, ErrorState, toast } from '../../components/ui';
import { categoriesApi, brandsApi, attributesApi, productsApi, type AttributeValueInput } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** PROD-002 (add) / PROD-004 (edit) — Product form with dynamic attributes. */
export function ProductFormPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const isEdit = Boolean(id);

  const categories = useQuery({ queryKey: ['categories', 'active'], queryFn: () => categoriesApi.tree(false) });
  const brands = useQuery({ queryKey: ['brands'], queryFn: () => brandsApi.list() });
  const product = useQuery({ queryKey: ['product', id], queryFn: () => productsApi.get(id!), enabled: isEdit });

  const [form, setForm] = useState({ type: 'SHOES', code: '', articleNo: '', name: '', description: '', categoryId: '', brandId: '', origin: '' });
  const [attributeValues, setAttributeValues] = useState<Record<string, AttributeValueInput>>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (product.data) {
      const p = product.data;
      setForm({
        type: p.type, code: p.code, articleNo: p.articleNo ?? '', name: p.name,
        description: p.description ?? '', categoryId: p.category?.id ?? '',
        brandId: p.brand?.id ?? '', origin: p.origin ?? '',
      });
      const vals: Record<string, AttributeValueInput> = {};
      for (const a of p.attributes) {
        vals[a.attributeCode] = {
          attributeCode: a.attributeCode,
          text: a.dataType === 'TEXT' ? a.displayValue ?? undefined : undefined,
          number: a.dataType === 'NUMBER' ? Number(a.displayValue) : undefined,
          bool: undefined,
          date: undefined,
          optionId: a.optionId ?? undefined,
        };
      }
      setAttributeValues(vals);
    }
  }, [product.data]);

  const effective = useQuery({
    queryKey: ['effective-attributes', form.categoryId],
    queryFn: () => categoriesApi.effectiveAttributes(form.categoryId),
    enabled: Boolean(form.categoryId),
  });

  const flatCategories = useMemo(() => {
    const out: { id: string; label: string; type?: string }[] = [];
    const walk = (nodes: typeof categories.data, depth: number) => {
      for (const n of nodes ?? []) {
        out.push({ id: n.category.id, label: '—'.repeat(depth) + ' ' + n.category.name, type: n.category.type });
        walk(n.children, depth + 1);
      }
    };
    walk(categories.data, 0);
    return out;
  }, [categories.data]);

  const inferTypeFromCategory = (cid: string) => flatCategories.find((c) => c.id === cid)?.type;

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const body = {
        type: form.type,
        code: form.code.trim(),
        articleNo: form.articleNo.trim() || undefined,
        name: form.name.trim(),
        description: form.description.trim() || undefined,
        categoryId: form.categoryId || undefined,
        brandId: form.brandId || undefined,
        origin: form.origin || undefined,
        attributes: Object.values(attributeValues).filter((v) =>
          v.text != null || v.number != null || v.bool != null || v.date != null || v.optionId != null),
      };
      if (isEdit) {
        await productsApi.update(id!, body);
        toast('success', 'Product updated');
        await queryClient.invalidateQueries({ queryKey: ['product', id] });
        navigate(`/products/${id}`);
      } else {
        const created = await productsApi.create(body);
        toast('success', 'Product created — now add variants');
        await queryClient.invalidateQueries({ queryKey: ['products'] });
        navigate(`/products/${created.id}`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Save failed');
    } finally {
      setBusy(false);
    }
  };

  if (isEdit && product.isLoading) return <Spinner label="Loading product" />;
  if (isEdit && product.isError) return <ErrorState message={product.error instanceof Error ? product.error.message : 'Not found'} />;

  return (
    <>
      <PageHeader
        breadcrumb={<><Link to="/products">Products</Link> / {isEdit ? 'Edit' : 'Add'}</>}
        title={isEdit ? `Edit product — ${form.name || ''}` : 'Add Product'}
        subtitle="A product is the catalogue item; sellable identities are its variants."
      />
      <form onSubmit={submit} style={{ display: 'grid', gap: 14 }}>
        <section className="card">
          <h3 style={{ color: 'var(--navy)', marginBottom: 14 }}>Basic information</h3>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '0 16px' }}>
            <Field label="Product type" required>
              <Select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
                <option value="SHOES">Shoes</option>
                <option value="CLOTHING">Clothing</option>
                <option value="GENERAL">General</option>
              </Select>
            </Field>
            <Field label="Product code" required hint="Unique per company, e.g. MC-2026-0135">
              <Input value={form.code} required onChange={(e) => setForm({ ...form, code: e.target.value })} />
            </Field>
            <Field label="Article / model">
              <Input value={form.articleNo} onChange={(e) => setForm({ ...form, articleNo: e.target.value })} placeholder="AF1X" />
            </Field>
            <Field label="Product name" required>
              <Input value={form.name} required onChange={(e) => setForm({ ...form, name: e.target.value })} />
            </Field>
            <Field label="Category" hint="Drives the dynamic attribute set below">
              <Select value={form.categoryId} onChange={(e) => {
                const t = inferTypeFromCategory(e.target.value);
                setForm({ ...form, categoryId: e.target.value, type: t && t !== 'GENERAL' ? t : form.type });
              }}>
                <option value="">— none —</option>
                {flatCategories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
              </Select>
            </Field>
            <Field label="Brand">
              <Select value={form.brandId} onChange={(e) => setForm({ ...form, brandId: e.target.value })}>
                <option value="">— none —</option>
                {(brands.data ?? []).filter((b) => b.status === 'ACTIVE').map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
              </Select>
            </Field>
            <Field label="Origin">
              <Select value={form.origin} onChange={(e) => setForm({ ...form, origin: e.target.value })}>
                <option value="">— unspecified —</option>
                <option value="CHINA">China</option>
                <option value="INDIA">India</option>
              </Select>
            </Field>
          </div>
          <Field label="Description">
            <Textarea value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
          </Field>
        </section>

        {form.categoryId && (
          <section className="card">
            <h3 style={{ color: 'var(--navy)', marginBottom: 4 }}>Attributes for this category</h3>
            <p style={{ color: 'var(--ink-muted)', fontSize: 'var(--text-sm)', marginBottom: 14 }}>
              Dynamic attributes configured for the category (inherited from parents marked “inherited”).
            </p>
            {effective.isLoading && <Spinner label="Loading attributes" />}
            {effective.data && effective.data.length === 0 && (
              <p style={{ color: 'var(--ink-secondary)' }}>No attributes bound to this category yet. Configure them under Attributes.</p>
            )}
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '0 16px' }}>
              {effective.data?.map((a) => {
                const current = attributeValues[a.code] ?? { attributeCode: a.code };
                const update = (patch: Partial<AttributeValueInput>) =>
                  setAttributeValues({ ...attributeValues, [a.code]: { ...current, ...patch } });
                return (
                  <Field key={a.code} label={`${a.name} ${a.inherited ? '(inherited)' : ''}`} required={a.required}>
                    {a.dataType === 'SELECT' || a.dataType === 'COLOR' || a.dataType === 'SIZE' || a.dataType === 'MULTI_SELECT' ? (
                      <Select value={current.optionId ?? ''} onChange={(e) => update({ optionId: e.target.value || undefined })}>
                        <option value="">— choose —</option>
                        {a.options.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                      </Select>
                    ) : a.dataType === 'NUMBER' ? (
                      <Input type="number" step="any" value={current.number ?? ''} onChange={(e) => update({ number: e.target.value === '' ? undefined : Number(e.target.value) })} />
                    ) : a.dataType === 'DATE' ? (
                      <Input type="date" value={current.date ?? ''} onChange={(e) => update({ date: e.target.value || undefined })} />
                    ) : a.dataType === 'BOOLEAN' ? (
                      <Select value={current.bool === undefined ? '' : String(current.bool)} onChange={(e) => update({ bool: e.target.value === '' ? undefined : e.target.value === 'true' })}>
                        <option value="">— choose —</option>
                        <option value="true">Yes</option>
                        <option value="false">No</option>
                      </Select>
                    ) : (
                      <Input value={current.text ?? ''} onChange={(e) => update({ text: e.target.value || undefined })} />
                    )}
                  </Field>
                );
              })}
            </div>
          </section>
        )}

        {error && (
          <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '10px 14px', borderRadius: 'var(--radius-md)' }}>
            {error}
          </div>
        )}

        <div style={{ display: 'flex', gap: 10, justifyContent: 'flex-end' }}>
          <Button variant="secondary" onClick={() => navigate(isEdit ? `/products/${id}` : '/products')}>Cancel</Button>
          <Button type="submit" disabled={busy}>{busy ? 'Saving…' : isEdit ? 'Save changes' : 'Create product'}</Button>
        </div>
      </form>
    </>
  );
}
