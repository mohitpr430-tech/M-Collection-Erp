import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader, Button, Modal, Field, Input, Select, Spinner, ErrorState, EmptyState, StatusBadge, toast } from '../../components/ui';
import { categoriesApi, type CategoryTreeNode } from '../../api/entities';
import { useAuth } from '../../auth/AuthContext';

/** PROD-005 — Category Management (hierarchy, archive, attribute binding link). */
export function CategoryPage() {
  const queryClient = useQueryClient();
  const { hasPermission } = useAuth();
  const [includeArchived, setIncludeArchived] = useState(false);
  const [createOpen, setCreateOpen] = useState(false);
  const [editNode, setEditNode] = useState<CategoryTreeNode | null>(null);

  const tree = useQuery({ queryKey: ['categories', includeArchived], queryFn: () => categoriesApi.tree(includeArchived) });

  const setStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: 'ACTIVE' | 'ARCHIVED' }) => categoriesApi.setStatus(id, status),
    onSuccess: () => { toast('success', 'Category updated'); void queryClient.invalidateQueries({ queryKey: ['categories'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  return (
    <>
      <PageHeader
        breadcrumb="Products & Inventory / Categories"
        title="Category Management"
        subtitle="Shoes and clothing hierarchy. Attributes are bound per category (inherited by children)."
        actions={
          <>
            <label style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 'var(--text-sm)', color: 'var(--ink-secondary)' }}>
              <input type="checkbox" checked={includeArchived} onChange={(e) => setIncludeArchived(e.target.checked)} />
              Show archived
            </label>
            {hasPermission('CATEGORY_CREATE') && <Button onClick={() => setCreateOpen(true)}>+ Add category</Button>}
          </>
        }
      />
      {tree.isLoading && <Spinner />}
      {tree.isError && <ErrorState message={tree.error instanceof Error ? tree.error.message : 'Failed to load'} onRetry={() => void tree.refetch()} />}
      {tree.data && tree.data.length === 0 && (
        <div className="card"><EmptyState title="No categories" description="Create top-level categories like Footwear and Clothing, then add children." /></div>
      )}
      {tree.data && tree.data.length > 0 && (
        <div className="card" style={{ padding: 0 }}>
          <CategoryRows nodes={tree.data} hasPermission={hasPermission}
            onEdit={setEditNode}
            onArchive={(n) => setStatus.mutate({ id: n.category.id, status: n.category.status === 'ACTIVE' ? 'ARCHIVED' : 'ACTIVE' })} />
        </div>
      )}

      {createOpen && (
        <CategoryModal title="Add category" onClose={() => setCreateOpen(false)}
          onDone={() => { setCreateOpen(false); void queryClient.invalidateQueries({ queryKey: ['categories'] }); }} />
      )}
      {editNode && (
        <CategoryModal title={`Edit — ${editNode.category.name}`} node={editNode}
          onClose={() => setEditNode(null)}
          onDone={() => { setEditNode(null); void queryClient.invalidateQueries({ queryKey: ['categories'] }); }} />
      )}
    </>
  );
}

function CategoryRows({ nodes, depth = 0, hasPermission, onEdit, onArchive }: {
  nodes: CategoryTreeNode[]; depth?: number;
  hasPermission: (p: string) => boolean;
  onEdit: (n: CategoryTreeNode) => void;
  onArchive: (n: CategoryTreeNode) => void;
}) {
  return (
    <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
      {nodes.map((n) => (
        <li key={n.category.id} style={{ borderBottom: '1px solid var(--border)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 16px 10px calc(16px + ' + depth * 24 + 'px)' }}>
            <StatusBadge status={n.category.status} />
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 600 }}>{n.category.name}</div>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-muted)' }}>
                {n.category.code} · {n.category.type ?? 'GENERAL'} {n.children.length > 0 && `· ${n.children.length} children`}
              </div>
            </div>
            <div style={{ flex: 1 }} />
            {hasPermission('CATEGORY_UPDATE') && <button onClick={() => onEdit(n)} style={actBtn}>edit</button>}
            {hasPermission('CATEGORY_ARCHIVE') && (
              <button onClick={() => onArchive(n)} style={{ ...actBtn, color: n.category.status === 'ACTIVE' ? 'var(--danger)' : 'var(--success)' }}>
                {n.category.status === 'ACTIVE' ? 'archive' : 'restore'}
              </button>
            )}
          </div>
          {n.children.length > 0 && (
            <CategoryRows nodes={n.children} depth={depth + 1} hasPermission={hasPermission} onEdit={onEdit} onArchive={onArchive} />
          )}
        </li>
      ))}
    </ul>
  );
}

const actBtn: React.CSSProperties = { background: 'none', border: 'none', color: 'var(--blue)', cursor: 'pointer', fontSize: 'var(--text-sm)', fontWeight: 600, padding: '2px 6px' };

function CategoryModal({ title, node, onClose, onDone }: {
  title: string; node?: CategoryTreeNode; onClose: () => void; onDone: () => void;
}) {
  const tree = useQuery({ queryKey: ['categories', true], queryFn: () => categoriesApi.tree(true) });
  const [form, setForm] = useState({
    name: node?.category.name ?? '',
    code: node?.category.code ?? '',
    parentId: node?.category.parentId ?? '',
    type: node?.category.type ?? 'GENERAL',
    sortOrder: String(node?.category.sortOrder ?? 0),
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const isEdit = Boolean(node);

  const flat: { id: string; label: string }[] = [];
  const walk = (nodes: CategoryTreeNode[], d: number) => {
    for (const n of nodes) {
      if (!isEdit || n.category.id !== node!.category.id) flat.push({ id: n.category.id, label: '—'.repeat(d) + ' ' + n.category.name });
      walk(n.children, d + 1);
    }
  };
  walk(tree.data ?? [], 0);

  const submit = async () => {
    setBusy(true); setError('');
    try {
      if (isEdit) {
        await categoriesApi.update(node!.category.id, {
          name: form.name, parentId: form.parentId || null, type: form.type, sortOrder: Number(form.sortOrder) || 0,
        });
        toast('success', 'Category updated');
      } else {
        await categoriesApi.create({
          name: form.name, code: form.code, parentId: form.parentId || undefined,
          type: form.type, sortOrder: Number(form.sortOrder) || 0,
        });
        toast('success', 'Category created');
      }
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title={title} onClose={onClose}>
      <Field label="Name" required><Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
      {!isEdit && (
        <Field label="Code" required hint="Short unique code, e.g. MENS-FOOTWEAR">
          <Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })} />
        </Field>
      )}
      <Field label="Parent" hint="Leave empty for a top-level category">
        <Select value={form.parentId ?? ''} onChange={(e) => setForm({ ...form, parentId: e.target.value })}>
          <option value="">— top level —</option>
          {flat.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
        </Select>
      </Field>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="Type">
          <Select value={form.type ?? ''} onChange={(e) => setForm({ ...form, type: e.target.value })}>
            <option value="SHOES">Shoes</option>
            <option value="CLOTHING">Clothing</option>
            <option value="GENERAL">General</option>
          </Select>
        </Field>
        <Field label="Sort order"><Input type="number" value={form.sortOrder} onChange={(e) => setForm({ ...form, sortOrder: e.target.value })} /></Field>
      </div>
      {error && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '9px 12px', borderRadius: 'var(--radius-md)', fontSize: 'var(--text-sm)' }}>{error}</div>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button onClick={submit} disabled={busy || !form.name}>{busy ? 'Saving…' : 'Save'}</Button>
      </div>
    </Modal>
  );
}
