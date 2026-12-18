import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { useNavigate, useParams, Link } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Field, Input, Textarea, Select, Button, Spinner, ErrorState, toast } from '../../components/ui';
import { categoriesApi, brandsApi, attributesApi, productsApi, warehousesApi, mediaApi, type AttributeValueInput } from '../../api/entities';
import { gelaxApi, type SizeStockInput } from '../../api/gelax';
import { useAuth } from '../../auth/AuthContext';

const DEFAULT_SIZES = ['6', '7', '8', '9', '10'];

/** PROD-002 (add) / PROD-004 (edit) — Product form with dynamic attributes. */
export function ProductFormPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const isEdit = Boolean(id);

  const categories = useQuery({ queryKey: ['categories', 'active'], queryFn: () => categoriesApi.tree(false) });
  const brands = useQuery({ queryKey: ['brands'], queryFn: () => brandsApi.list() });
  const warehouses = useQuery({ queryKey: ['warehouses'], queryFn: warehousesApi.list, enabled: !isEdit });
  const product = useQuery({ queryKey: ['product', id], queryFn: () => productsApi.get(id!), enabled: isEdit });

  const canSeeCost = hasPermission('PURCHASE_COST_VIEW');
  const [quickMode, setQuickMode] = useState(!isEdit);
  const [form, setForm] = useState({ type: 'SHOES', code: '', articleNo: '', name: '', description: '', categoryId: '', brandId: '', origin: 'CHINA', qualityGrade: '', packagingDefault: 'BOX' as 'BOX' | 'WITHOUT_BOX', hsnCode: '' });
  const [imageFile, setImageFile] = useState<File | null>(null);
  const [imagePreview, setImagePreview] = useState<string>('');
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [sizeRows, setSizeRows] = useState<{ sizeValue: string; qty: string; sellingPrice: string; purchaseCost: string; packaging: 'BOX' | 'WITHOUT_BOX' }[]>(
    DEFAULT_SIZES.map((s) => ({ sizeValue: s, qty: '0', sellingPrice: '', purchaseCost: '', packaging: 'BOX' }))
  );
  const [attributeValues, setAttributeValues] = useState<Record<string, AttributeValueInput>>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const selectedWhId = warehouseId || warehouses.data?.[0]?.id || '';
  const locations = useQuery({
    queryKey: ['locations', selectedWhId],
    queryFn: () => warehousesApi.locations(selectedWhId),
    enabled: !isEdit && quickMode && Boolean(selectedWhId),
  });
  const shelfLocations = useMemo(
    () => (locations.data ?? []).filter((l) => l.locationType === 'SHELF' || l.locationType === 'BIN' || l.locationType === 'RACK'),
    [locations.data]
  );
  const totalPairs = useMemo(
    () => sizeRows.reduce((acc, r) => acc + Math.max(0, Number(r.qty || 0)), 0),
    [sizeRows]
  );

  useEffect(() => {
    if (product.data) {
      const p = product.data;
      setForm({
        type: p.type, code: p.code, articleNo: p.articleNo ?? '', name: p.name,
        description: p.description ?? '', categoryId: p.category?.id ?? '',
        brandId: p.brand?.id ?? '', origin: p.origin ?? '', qualityGrade: '', packagingDefault: 'BOX', hsnCode: '',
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
      } else if (quickMode) {
        const sizes: SizeStockInput[] = sizeRows
          .filter((r) => r.sizeValue.trim())
          .map((r) => ({
            sizeValue: r.sizeValue.trim(),
            packaging: r.packaging,
            qty: Number(r.qty || 0),
            sellingPrice: r.sellingPrice ? Number(r.sellingPrice) : undefined,
            purchaseCost: canSeeCost && r.purchaseCost ? Number(r.purchaseCost) : undefined,
            warehouseId: selectedWhId || undefined,
            locationId: locationId || shelfLocations[0]?.id || undefined,
          }));
        const created = await gelaxApi.createMasterProduct({
          name: form.name.trim(),
          modelName: form.articleNo.trim() || form.name.trim(),
          origin: (form.origin === 'INDIA' ? 'INDIA' : 'CHINA'),
          qualityGrade: form.qualityGrade.trim() || undefined,
          packagingDefault: form.packagingDefault,
          hsnCode: form.hsnCode.trim() || undefined,
          categoryId: form.categoryId || undefined,
          brandId: form.brandId || undefined,
          description: form.description.trim() || undefined,
          sizes,
        });
        if (imageFile) {
          try {
            await mediaApi.upload(created.id, imageFile, true);
          } catch {
            toast('info', 'Product created, but image upload failed — retry on Details page');
          }
        }
        toast('success', `Created ${created.code} with ${sizes.length} sizes`);
        await queryClient.invalidateQueries({ queryKey: ['products'] });
        await queryClient.invalidateQueries({ queryKey: ['dashboard-operations'] });
        navigate(`/products/${created.id}`);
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
        subtitle={quickMode ? 'Master shoe model registration with auto Product Code, packaging, sizes & warehouse stock' : 'A product is the catalogue item; sellable identities are its variants.'}
        actions={!isEdit ? (
          <Button type="button" variant="secondary" onClick={() => setQuickMode((q) => !q)}>
            {quickMode ? 'Switch to Manual Code Mode' : 'Switch to Master Size-Stock Mode'}
          </Button>
        ) : undefined}
      />
      <form onSubmit={submit} style={{ display: 'grid', gap: 14 }}>
        <section className="card">
          <h3 style={{ color: 'var(--navy)', marginBottom: 14 }}>Basic information</h3>
          {!isEdit && (
            <div style={{
              display: 'flex', alignItems: 'center', gap: 16, flexWrap: 'wrap',
              padding: 14, marginBottom: 16, borderRadius: 12,
              background: '#F8F9F6', border: '1px dashed var(--border-strong)',
            }}>
              <div style={{
                width: 84, height: 84, borderRadius: 12, overflow: 'hidden',
                border: '1px solid var(--border)', background: '#fff',
                display: 'grid', placeItems: 'center', flexShrink: 0,
              }}>
                {imagePreview ? (
                  <img src={imagePreview} alt="Shoe preview" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                ) : (
                  <span style={{ fontSize: 11, color: 'var(--ink-muted)', textAlign: 'center', padding: 6 }}>No Shoe Image</span>
                )}
              </div>
              <div style={{ flex: 1, minWidth: 200 }}>
                <div style={{ fontWeight: 700, fontSize: 13, color: '#202124', letterSpacing: '0.04em' }}>
                  PRODUCT IMAGE / SHOE THUMBNAIL
                </div>
                <p style={{ fontSize: 12, color: 'var(--ink-muted)', margin: '4px 0 8px' }}>
                  Upload once — used automatically across Catalogue, Warehouse, Scanner, QR Lookup &amp; POS (JPG/PNG/WebP, max 5 MB).
                </p>
                <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    onChange={(e) => {
                      const f = e.target.files?.[0];
                      if (!f) return;
                      if (!['image/jpeg', 'image/png', 'image/webp'].includes(f.type)) {
                        toast('error', 'Please upload a JPG, PNG, or WebP image.');
                        return;
                      }
                      if (f.size > 5 * 1024 * 1024) {
                        toast('error', 'Image size must be 5 MB or smaller.');
                        return;
                      }
                      setImageFile(f);
                      setImagePreview(URL.createObjectURL(f));
                    }}
                  />
                  {imagePreview && (
                    <Button
                      type="button"
                      variant="ghost"
                      small
                      onClick={() => { setImageFile(null); setImagePreview(''); }}
                    >
                      Remove
                    </Button>
                  )}
                </div>
              </div>
            </div>
          )}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '0 16px' }}>
            <Field label="Product type" required>
              <Select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
                <option value="SHOES">Shoes</option>
                <option value="CLOTHING">Clothing</option>
                <option value="GENERAL">General</option>
              </Select>
            </Field>
            {!quickMode || isEdit ? (
              <Field label="Product code" required hint="Unique per company, e.g. MC-2026-0135">
                <Input value={form.code} required={!quickMode || isEdit} onChange={(e) => setForm({ ...form, code: e.target.value })} />
              </Field>
            ) : (
              <Field label="Product code (Auto-generated)" hint="Format: CN-/IN-MODEL-000100">
                <Input value={`${form.origin === 'INDIA' ? 'IN' : 'CN'}-${(form.articleNo || form.name || 'SHOE').replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 10) || 'SHOE'}-AUTO`} disabled />
              </Field>
            )}
            <Field label="Product model / Article" required={quickMode}>
              <Input value={form.articleNo} required={quickMode} onChange={(e) => setForm({ ...form, articleNo: e.target.value })} placeholder="AIRMAX 2026" />
            </Field>
            <Field label="Product name" required>
              <Input value={form.name} required onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Running Shoes" />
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
            <Field label="Origin" required={quickMode}>
              <Select value={form.origin} onChange={(e) => setForm({ ...form, origin: e.target.value })}>
                {!quickMode && <option value="">— unspecified —</option>}
                <option value="CHINA">China</option>
                <option value="INDIA">India</option>
              </Select>
            </Field>
            {quickMode && !isEdit && (
              <>
                <Field label="Quality / Grade">
                  <Input value={form.qualityGrade} onChange={(e) => setForm({ ...form, qualityGrade: e.target.value })} placeholder="A+ / Premium" />
                </Field>
                <Field label="Default packaging" required>
                  <Select value={form.packagingDefault} onChange={(e) => {
                    const pkg = e.target.value as 'BOX' | 'WITHOUT_BOX';
                    setForm({ ...form, packagingDefault: pkg });
                    setSizeRows((rows) => rows.map((r) => ({ ...r, packaging: pkg })));
                  }}>
                    <option value="BOX">With Box</option>
                    <option value="WITHOUT_BOX">Without Box</option>
                  </Select>
                </Field>
                <Field label="HSN Code" hint="Tax classification (separate from Product Code)">
                  <Input value={form.hsnCode} onChange={(e) => setForm({ ...form, hsnCode: e.target.value })} placeholder="6404" />
                </Field>
              </>
            )}
          </div>
          <Field label="Description">
            <Textarea value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
          </Field>
        </section>

        {quickMode && !isEdit && (
          <section className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10, marginBottom: 14 }}>
              <div>
                <h3 style={{ color: 'var(--navy)' }}>Sizes, Quantities &amp; Warehouse Allocation</h3>
                <p style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 2 }}>
                  All sizes belong to one master Product Code. Total Available Pairs: <strong>{totalPairs}</strong>
                </p>
              </div>
              <Button
                type="button"
                variant="secondary"
                small
                onClick={() => setSizeRows((rows) => [...rows, { sizeValue: '', qty: '0', sellingPrice: '', purchaseCost: '', packaging: form.packagingDefault }])}
              >
                + Add Size
              </Button>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '0 16px', marginBottom: 14 }}>
              <Field label="Warehouse">
                <Select value={selectedWhId} onChange={(e) => { setWarehouseId(e.target.value); setLocationId(''); }}>
                  {(warehouses.data ?? []).map((w) => (
                    <option key={w.id} value={w.id}>{w.name} ({w.code})</option>
                  ))}
                </Select>
              </Field>
              <Field label="Rack / Shelf Location">
                <Select value={locationId || shelfLocations[0]?.id || ''} onChange={(e) => setLocationId(e.target.value)}>
                  {shelfLocations.length === 0 && <option value="">— No shelves configured —</option>}
                  {shelfLocations.map((l) => (
                    <option key={l.id} value={l.id}>{l.code} — {l.name}</option>
                  ))}
                </Select>
              </Field>
            </div>

            <div style={{ overflowX: 'auto' }}>
              <table className="table">
                <thead>
                  <tr>
                    <th>Size</th>
                    <th>Packaging</th>
                    <th>Quantity (Pairs)</th>
                    <th>Selling Price (INR)</th>
                    {canSeeCost && <th>Purchase Cost (Admin Only)</th>}
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {sizeRows.map((row, idx) => (
                    <tr key={idx}>
                      <td>
                        <Input
                          value={row.sizeValue}
                          onChange={(e) => setSizeRows((rows) => rows.map((r, i) => i === idx ? { ...r, sizeValue: e.target.value } : r))}
                          placeholder="8"
                        />
                      </td>
                      <td>
                        <Select
                          value={row.packaging}
                          onChange={(e) => setSizeRows((rows) => rows.map((r, i) => i === idx ? { ...r, packaging: e.target.value as 'BOX' | 'WITHOUT_BOX' } : r))}
                        >
                          <option value="BOX">With Box</option>
                          <option value="WITHOUT_BOX">Without Box</option>
                        </Select>
                      </td>
                      <td>
                        <Input
                          type="number"
                          min="0"
                          value={row.qty}
                          onChange={(e) => setSizeRows((rows) => rows.map((r, i) => i === idx ? { ...r, qty: e.target.value } : r))}
                        />
                      </td>
                      <td>
                        <Input
                          type="number"
                          min="0"
                          step="0.01"
                          value={row.sellingPrice}
                          onChange={(e) => setSizeRows((rows) => rows.map((r, i) => i === idx ? { ...r, sellingPrice: e.target.value } : r))}
                          placeholder="Optional"
                        />
                      </td>
                      {canSeeCost && (
                        <td>
                          <Input
                            type="number"
                            min="0"
                            step="0.01"
                            value={row.purchaseCost}
                            onChange={(e) => setSizeRows((rows) => rows.map((r, i) => i === idx ? { ...r, purchaseCost: e.target.value } : r))}
                            placeholder="Admin cost"
                          />
                        </td>
                      )}
                      <td>
                        {sizeRows.length > 1 && (
                          <Button
                            type="button"
                            variant="ghost"
                            small
                            onClick={() => setSizeRows((rows) => rows.filter((_, i) => i !== idx))}
                          >
                            Remove
                          </Button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        )}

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
