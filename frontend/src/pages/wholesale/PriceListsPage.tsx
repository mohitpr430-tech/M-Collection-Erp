import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, TableWrap, EmptyState, ErrorState, Spinner, Badge,
  Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { wholesaleApi, type PriceListView } from '../../api/wholesale';
import { formatInr } from '../../lib/format';

/** WHO-005 price lists + WHO-006 editor (items + assignments). */
export default function PriceListsPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<PriceListView | null>(null);

  const lists = useQuery({ queryKey: ['ws-price-lists'], queryFn: wholesaleApi.priceLists });

  return (
    <div className="page">
      <PageHeader
        title="Wholesale price lists"
        subtitle="Customer → category → default → master fallback; quantity tiers; effective windows"
        actions={hasPermission('PRICE_LIST_CREATE') && <Button onClick={() => setCreating(true)}>+ New price list</Button>}
      />
      {lists.isLoading && <Spinner />}
      {lists.isError && <ErrorState message={(lists.error as Error).message} />}
      {(lists.data?.length ?? 0) === 0 && !lists.isLoading && !lists.isError && (
        <EmptyState title="No price lists" description="Create a wholesale list and assign it to customers or categories." />
      )}
      <div style={{ display: 'grid', gap: 10 }}>
        {(lists.data ?? []).map((pl) => (
          <div key={pl.id} className="card" style={{ padding: 14, cursor: 'pointer' }} onClick={() => setEditing(pl)}>
            <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 6 }}>
              <div>
                <b>{pl.code}</b> — {pl.name}
                {pl.isDefault && <Badge tone="success">default</Badge>}
                <Badge tone="muted">{pl.listType}</Badge>
                <Badge tone={pl.status === 'ACTIVE' ? 'success' : 'muted'}>{pl.status}</Badge>
              </div>
              <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
                effective {pl.effectiveFrom}{pl.effectiveTo ? ` → ${pl.effectiveTo}` : ' →'} · priority {pl.priority} · {pl.items.length} items
              </div>
            </div>
          </div>
        ))}
      </div>

      {creating && <CreateListModal onClose={() => setCreating(false)}
        onSaved={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['ws-price-lists'] }); }} />}
      {editing && <ListEditor list={editing} onClose={() => setEditing(null)} />}
    </div>
  );
}

function CreateListModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ code: '', name: '', listType: 'WHOLESALE', priority: 0, effectiveFrom: new Date().toISOString().slice(0, 10), effectiveTo: '', isDefault: false });
  const save = useMutation({
    mutationFn: () => wholesaleApi.createPriceList({
      ...f, effectiveTo: f.effectiveTo || undefined,
    }),
    onSuccess: (pl) => { toast('success', `Price list ${pl.code} created`); onSaved(); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  return (
    <Modal open title="New price list" onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate(); }} style={{ display: 'grid', gap: 10 }}>
        <Field label="Code" required><Input value={f.code} onChange={(e) => setF({ ...f, code: e.target.value.toUpperCase() })} /></Field>
        <Field label="Name" required><Input value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} /></Field>
        <Field label="Type">
          <Select value={f.listType} onChange={(e) => setF({ ...f, listType: e.target.value })}>
            {['RETAIL', 'WHOLESALE', 'DISTRIBUTOR', 'DEALER', 'SPECIAL', 'PROMOTIONAL'].map((t) => <option key={t}>{t}</option>)}
          </Select>
        </Field>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 8 }}>
          <Field label="Priority"><Input type="number" value={f.priority} onChange={(e) => setF({ ...f, priority: Number(e.target.value) })} /></Field>
          <Field label="Effective from" required><Input type="date" value={f.effectiveFrom} onChange={(e) => setF({ ...f, effectiveFrom: e.target.value })} /></Field>
          <Field label="Effective to"><Input type="date" value={f.effectiveTo} onChange={(e) => setF({ ...f, effectiveTo: e.target.value })} /></Field>
        </div>
        <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 'var(--text-sm)' }}>
          <input type="checkbox" checked={f.isDefault} onChange={(e) => setF({ ...f, isDefault: e.target.checked })} />
          Company default wholesale list (fallback when no assignment applies)
        </label>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
          <Button type="submit" disabled={save.isPending}>Create</Button>
        </div>
      </form>
    </Modal>
  );
}

function ListEditor({ list, onClose }: { list: PriceListView; onClose: () => void }) {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();
  const [item, setItem] = useState({ variantId: '', minQty: '1', fixedPrice: '', discountPercent: '' });
  const [variantSearch, setVariantSearch] = useState('');
  const [assignTo, setAssignTo] = useState({ customerId: '', categoryId: '' });

  const products = useQuery({
    queryKey: ['ws-variant-search', variantSearch],
    queryFn: () => import('../../api/pos').then((m) => m.posApi.search('', variantSearch, undefined, 10)),
    enabled: variantSearch.length >= 2,
  });
  const customers = useQuery({ queryKey: ['ws-customers-all'], queryFn: () => wholesaleApi.customers({ size: 50 }) });
  const categories = useQuery({ queryKey: ['ws-categories'], queryFn: wholesaleApi.categories });
  const assignments = useQuery({ queryKey: ['ws-assignments', list.id], queryFn: () => wholesaleApi.assignments(list.id) });

  const addItem = useMutation({
    mutationFn: () => wholesaleApi.addPriceItem(list.id, {
      variantId: item.variantId, minQty: Number(item.minQty) || 1,
      fixedPrice: item.fixedPrice === '' ? undefined : Number(item.fixedPrice),
      discountPercent: item.discountPercent === '' ? undefined : Number(item.discountPercent),
    }),
    onSuccess: () => { toast('success', 'Price item added'); void qc.invalidateQueries({ queryKey: ['ws-price-lists'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });
  const assign = useMutation({
    mutationFn: () => wholesaleApi.assignPriceList(list.id, assignTo.customerId
      ? { priceListId: list.id, scope: 'CUSTOMER', customerId: assignTo.customerId }
      : { priceListId: list.id, scope: 'CATEGORY', categoryId: assignTo.categoryId }),
    onSuccess: () => { toast('success', 'Assigned'); void qc.invalidateQueries({ queryKey: ['ws-assignments', list.id] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const canEdit = hasPermission('PRICE_LIST_EDIT');
  return (
    <Modal open title={`${list.code} — ${list.name}`} onClose={onClose} width={760}>
      <div style={{ display: 'grid', gap: 12 }}>
        <TableWrap>
          <table className="erp-table">
            <thead><tr><th>SKU</th><th>Product</th><th className="num">Min qty</th><th className="num">Fixed price</th><th className="num">Discount %</th></tr></thead>
            <tbody>
              {list.items.map((i) => (
                <tr key={i.id}>
                  <td style={{ fontWeight: 600 }}>{i.sku}</td>
                  <td>{i.productName}</td>
                  <td className="num">{i.minQty}</td>
                  <td className="num">{i.fixedPrice == null ? '—' : formatInr(i.fixedPrice)}</td>
                  <td className="num">{i.discountPercent == null ? '—' : `${i.discountPercent}%`}</td>
                </tr>
              ))}
              {list.items.length === 0 && <tr><td colSpan={5}><EmptyState title="No price rows" /></td></tr>}
            </tbody>
          </table>
        </TableWrap>
        {canEdit && (
          <div className="card" style={{ padding: 10, display: 'grid', gap: 8 }}>
            <Field label="Variant search" hint="type 2+ characters">
              <Input value={variantSearch} onChange={(e) => setVariantSearch(e.target.value)} />
            </Field>
            {products.data && products.data.length > 0 && (
              <Select value={item.variantId} onChange={(e) => setItem({ ...item, variantId: e.target.value })}>
                <option value="">Select variant…</option>
                {products.data.map((v) => <option key={v.variantId} value={v.variantId}>{v.sku} — {v.productName} ({v.sizeValue}) master {formatInr(v.sellingPrice)}</option>)}
              </Select>
            )}
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr auto', gap: 8, alignItems: 'end' }}>
              <Field label="Min qty"><Input type="number" min="1" value={item.minQty} onChange={(e) => setItem({ ...item, minQty: e.target.value })} /></Field>
              <Field label="Fixed price (₹)"><Input type="number" min="0" step="0.01" value={item.fixedPrice} onChange={(e) => setItem({ ...item, fixedPrice: e.target.value, discountPercent: '' })} /></Field>
              <Field label="Discount %"><Input type="number" min="0" max="100" step="0.01" value={item.discountPercent} onChange={(e) => setItem({ ...item, discountPercent: e.target.value, fixedPrice: '' })} /></Field>
              <Button disabled={!item.variantId || addItem.isPending} onClick={() => addItem.mutate()}>Add</Button>
            </div>
          </div>
        )}
        <div>
          <b style={{ fontSize: 'var(--text-sm)' }}>Assignments</b>
          {(assignments.data ?? []).length === 0 && <div style={{ color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)' }}>Not assigned yet — resolution falls to the default list.</div>}
          {(assignments.data ?? []).map((a) => (
            <div key={a.id} style={{ fontSize: 'var(--text-sm)' }}>
              <Badge tone="muted">{a.scope}</Badge> {a.customerName ?? a.categoryName}
            </div>
          ))}
          {canEdit && (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr auto', gap: 8, alignItems: 'end', marginTop: 8 }}>
              <Select value={assignTo.customerId} onChange={(e) => setAssignTo({ customerId: e.target.value, categoryId: '' })}>
                <option value="">Assign to customer…</option>
                {(customers.data?.content ?? []).map((c) => <option key={c.id} value={c.id}>{c.code} — {c.businessName}</option>)}
              </Select>
              <Select value={assignTo.categoryId} onChange={(e) => setAssignTo({ customerId: '', categoryId: e.target.value })}>
                <option value="">…or category</option>
                {(categories.data ?? []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </Select>
              <Button disabled={(!assignTo.customerId && !assignTo.categoryId) || assign.isPending} onClick={() => assign.mutate()}>Assign</Button>
            </div>
          )}
        </div>
      </div>
    </Modal>
  );
}
