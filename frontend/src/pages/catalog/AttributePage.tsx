import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, TableWrap, Button, Modal, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast } from '../../components/ui';
import { attributesApi, categoriesApi, type AttributeView } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** PROD-007 — Dynamic Attributes: definitions, options, category binding. */
export function AttributePage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [editing, setEditing] = useState<AttributeView | null>(null);
  const [creating, setCreating] = useState(false);
  const [bindingFor, setBindingFor] = useState<string | null>(null);

  const attrs = useQuery({ queryKey: ['attributes'], queryFn: () => attributesApi.list(false) });

  const setStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: 'ACTIVE' | 'ARCHIVED' }) => attributesApi.setStatus(id, status),
    onSuccess: () => { toast('success', 'Attribute updated'); void queryClient.invalidateQueries({ queryKey: ['attributes'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const optionTypes = ['SELECT', 'MULTI_SELECT', 'COLOR', 'SIZE'];

  return (
    <>
      <PageHeader
        breadcrumb="Products & Inventory / Attributes"
        title="Dynamic Attributes"
        subtitle="Reusable attribute definitions bound to categories — adding a product type never needs a schema change."
        actions={hasPermission('ATTRIBUTE_CREATE') && <Button onClick={() => setCreating(true)}>+ Add attribute</Button>}
      />
      {attrs.isLoading && <Spinner />}
      {attrs.isError && <ErrorState message={attrs.error instanceof Error ? attrs.error.message : 'Failed'} onRetry={() => void attrs.refetch()} />}
      {attrs.data && attrs.data.length === 0 && (
        <div className="card"><EmptyState title="No attributes yet" description="Create attributes like Size, Colour, Material, Fabric… then bind them to categories." /></div>
      )}
      {attrs.data && attrs.data.length > 0 && (
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>Attribute</th><th>Type</th><th>Level</th><th>Options</th><th>Status</th><th>Actions</th></tr></thead>
            <tbody>
              {attrs.data.map((a) => (
                <tr key={a.id}>
                  <td>
                    <div style={{ fontWeight: 600 }}>{a.name}</div>
                    <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>{a.code}{a.system ? ' · system' : ''}{a.variantDimension ? ' · variant dimension' : ''}</div>
                  </td>
                  <td>{a.dataType}</td>
                  <td>{a.level}</td>
                  <td style={{ maxWidth: 320 }}>
                    {optionTypes.includes(a.dataType)
                      ? a.options.map((o) => <span key={o.id} style={{ ...chip, opacity: o.active ? 1 : 0.45 }}>{o.label}</span>)
                      : '—'}
                  </td>
                  <td><StatusBadge status={a.status} /></td>
                  <td>
                    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                      {hasPermission('ATTRIBUTE_UPDATE') && <button onClick={() => setEditing(a)} style={act}>edit</button>}
                      {hasPermission('ATTRIBUTE_BIND') && <button onClick={() => setBindingFor(a.id)} style={act}>bind to category</button>}
                      {hasPermission('ATTRIBUTE_ARCHIVE') && (
                        <button onClick={() => setStatus.mutate({ id: a.id, status: a.status === 'ACTIVE' ? 'ARCHIVED' : 'ACTIVE' })}
                          style={{ ...act, color: a.status === 'ACTIVE' ? 'var(--danger)' : 'var(--success)' }}>
                          {a.status === 'ACTIVE' ? 'archive' : 'restore'}
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableWrap>
      )}

      {creating && <AttributeModal title="Add attribute" onClose={() => setCreating(false)}
        onDone={() => { setCreating(false); void queryClient.invalidateQueries({ queryKey: ['attributes'] }); }} />}
      {editing && <AttributeModal title={`Edit — ${editing.name}`} attribute={editing} onClose={() => setEditing(null)}
        onDone={() => { setEditing(null); void queryClient.invalidateQueries({ queryKey: ['attributes'] }); }} />}
      {bindingFor && <BindingModal attributeId={bindingFor} onClose={() => setBindingFor(null)}
        onDone={() => { setBindingFor(null); toast('success', 'Bindings saved'); }} />}
    </>
  );
}

const act: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', fontWeight: 600, padding: '2px 6px' };
const chip: React.CSSProperties = { display: 'inline-block', background: 'rgba(148, 163, 184, 0.12)', color: 'var(--ink-secondary)', border: '1px solid var(--border)', borderRadius: 999, padding: '2px 8px', fontSize: 'var(--text-xs)', margin: '0 4px 4px 0' };

function AttributeModal({ title, attribute, onClose, onDone }: {
  title: string; attribute?: AttributeView; onClose: () => void; onDone: () => void;
}) {
  const [form, setForm] = useState({
    code: attribute?.code ?? '',
    name: attribute?.name ?? '',
    dataType: attribute?.dataType ?? 'TEXT',
    level: attribute?.level ?? 'PRODUCT',
    unit: attribute?.unit ?? '',
    variantDimension: attribute?.variantDimension ?? false,
  });
  const [options, setOptions] = useState<{ value: string; label: string }[]>(
    (attribute?.options ?? []).filter((o) => o.active).map((o) => ({ value: o.value, label: o.label })),
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const optionTypes = ['SELECT', 'MULTI_SELECT', 'COLOR', 'SIZE'];

  const submit = async () => {
    setBusy(true); setError('');
    try {
      const payloadOptions = optionTypes.includes(form.dataType) ? options : undefined;
      if (attribute) {
        await attributesApi.update(attribute.id, {
          name: form.name, unit: form.unit || undefined, variantDimension: form.variantDimension, options: payloadOptions,
        });
        toast('success', 'Attribute updated');
      } else {
        await attributesApi.create({
          code: form.code, name: form.name, dataType: form.dataType, level: form.level,
          unit: form.unit || undefined, variantDimension: form.variantDimension, options: payloadOptions,
        });
        toast('success', 'Attribute created');
      }
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title={title} onClose={onClose} width={560}>
      {!attribute && (
        <Field label="Code" required hint="lowercase snake_case, e.g. shoe_size_uk">
          <Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.toLowerCase() })} />
        </Field>
      )}
      <Field label="Name" required><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="Data type" required>
          <Select value={form.dataType} onChange={(e) => setForm({ ...form, dataType: e.target.value })} disabled={Boolean(attribute)}>
            {['TEXT', 'NUMBER', 'BOOLEAN', 'SELECT', 'MULTI_SELECT', 'COLOR', 'SIZE', 'DATE'].map((t) => <option key={t} value={t}>{t}</option>)}
          </Select>
        </Field>
        <Field label="Level" hint="VARIANT attributes feed the variant matrix">
          <Select value={form.level} onChange={(e) => setForm({ ...form, level: e.target.value })} disabled={Boolean(attribute)}>
            <option value="PRODUCT">Product</option>
            <option value="VARIANT">Variant</option>
          </Select>
        </Field>
      </div>
      <Field label="Unit" hint="optional, e.g. cm, inches"><Input value={form.unit} onChange={(e) => setForm({ ...form, unit: e.target.value })} /></Field>
      <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)', marginBottom: 12 }}>
        <input type="checkbox" checked={form.variantDimension} onChange={(e) => setForm({ ...form, variantDimension: e.target.checked })} />
        Use as a variant-matrix dimension (size × colour grid)
      </label>

      {optionTypes.includes(form.dataType) && (
        <Field label="Options" required hint="One per line: value | label (label optional)">
          <textarea className="textarea" rows={6}
            value={options.map((o) => (o.label && o.label !== o.value ? `${o.value} | ${o.label}` : o.value)).join('\n')}
            onChange={(e) => setOptions(e.target.value.split('\n').filter(Boolean).map((line) => {
              const [value, label] = line.split('|').map((s) => s.trim());
              return { value: value ?? '', label: label ?? value ?? '' };
            }))} />
        </Field>
      )}

      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)' }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button onClick={submit} disabled={busy || !form.name}>{busy ? 'Saving…' : 'Save'}</Button>
      </div>
    </Modal>
  );
}

/** Bind an attribute to categories (required + order). */
function BindingModal({ attributeId, onClose, onDone }: { attributeId: string; onClose: () => void; onDone: () => void }) {
  const tree = useQuery({ queryKey: ['categories', false], queryFn: () => categoriesApi.tree(false) });
  const [selection, setSelection] = useState<Record<string, { required: boolean; order: string }>>({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [boundCategories, setBoundCategories] = useState<{ id: string; label: string }[]>([]);
  const nodes = tree.data ?? [];

  useEffect(() => {
    void (async () => {
      const out: { id: string; label: string }[] = [];
      const walk = async (list: typeof nodes) => {
        for (const n of list) {
          const attrs = await categoriesApi.effectiveAttributes(n.category.id);
          const own = attrs.find((a) => a.attributeId === attributeId && !a.inherited);
          if (own) out.push({ id: n.category.id, label: n.category.name });
          await walk(n.children);
        }
      };
      await walk(nodes);
      setBoundCategories(out);
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tree.data]);

  const save = async () => {
    setBusy(true); setError('');
    try {
      const bindings = Object.entries(selection).map(([catId, v]) => ({
        attributeId, required: v.required, sortOrder: Number(v.order) || 10,
      }));
      // apply per category (API accepts one category per call)
      for (const [catId] of Object.entries(selection)) {
        const existing = await categoriesApi.effectiveAttributes(catId);
        const others = existing
          .filter((a) => !a.inherited && a.attributeId !== attributeId)
          .map((a) => ({ attributeId: a.attributeId, required: a.required, sortOrder: a.sortOrder }));
        await categoriesApi.bindAttributes(catId, [...others, ...bindings]);
      }
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Bind attribute to categories" onClose={onClose} width={520}>
      {boundCategories.length > 0 && (
        <p style={{ fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)', marginBottom: 10 }}>
          Currently directly bound to: {boundCategories.map((c) => c.label).join(', ')}
        </p>
      )}
      <div style={{ maxHeight: 320, overflowY: 'auto' }}>
        {nodes.length === 0 && <Spinner />}
        {nodes.map((n) => <CategoryCheck node={n} attributeId={attributeId} selection={selection} setSelection={setSelection} />)}
      </div>
      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)' }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 12 }}>
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button onClick={save} disabled={busy || Object.keys(selection).length === 0}>{busy ? 'Saving…' : 'Save bindings'}</Button>
      </div>
    </Modal>
  );
}

function CategoryCheck({ node, attributeId, selection, setSelection, depth = 0 }: {
  node: Awaited<ReturnType<typeof categoriesApi.tree>>[number];
  attributeId: string; depth?: number;
  selection: Record<string, { required: boolean; order: string }>;
  setSelection: React.Dispatch<React.SetStateAction<Record<string, { required: boolean; order: string }>>>;
}) {
  const [checked, setChecked] = useState(false);
  const [required, setRequired] = useState(false);
  const [order, setOrder] = useState('10');
  const [hasOwn, setHasOwn] = useState<boolean | null>(null);
  const attrs = useQuery({
    queryKey: ['eff', node.category.id],
    queryFn: () => categoriesApi.effectiveAttributes(node.category.id),
  });
  if (hasOwn === null && attrs.data) {
    setHasOwn(attrs.data.some((a) => a.attributeId === attributeId && !a.inherited));
  }
  return (
    <>
      <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 4px 6px ' + depth * 20 + 'px' }}>
        <label style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 'var(--text-sm)', flex: 1 }}>
          <input type="checkbox" checked={checked || Boolean(hasOwn)} onChange={(e) => {
            setChecked(e.target.checked);
            if (e.target.checked) setSelection((s) => ({ ...s, [node.category.id]: { required, order } }));
            else setSelection((s) => { const c = { ...s }; delete c[node.category.id]; return c; });
          }} />
          {node.category.name}
          {hasOwn && <span style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>(bound)</span>}
        </label>
        {(checked || hasOwn) && (
          <>
            <label style={{ display: 'flex', gap: 4, alignItems: 'center', fontSize: 'var(--text-xs)' }}>
              <input type="checkbox" checked={required} onChange={(e) => {
                setRequired(e.target.checked);
                setSelection((s) => ({ ...s, [node.category.id]: { required: e.target.checked, order } }));
              }} />
              required
            </label>
            <input type="number" value={order} onChange={(e) => {
              setOrder(e.target.value);
              setSelection((s) => ({ ...s, [node.category.id]: { required, order: e.target.value } }));
            }} style={{ width: 60 }} aria-label="Sort order" />
          </>
        )}
      </div>
      {node.children.map((c) => <CategoryCheck key={c.category.id} node={c} attributeId={attributeId} depth={depth + 1} selection={selection} setSelection={setSelection} />)}
    </>
  );
}
