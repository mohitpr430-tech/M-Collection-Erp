import { useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { categoriesApi, brandsApi, productsApi, type ProductView } from '../../api/entities';
import { PageHeader, TableWrap, Pagination, DebouncedInput, Select, Spinner, ErrorState, EmptyState, StatusBadge, Button } from '../../components/ui';
import { formatInr } from '../../lib/format';
import { useAuth } from '../../auth/AuthContext';

/** PROD-001 — Product Listing (grid/table per approved mockup). */
export function ProductListPage() {
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const [params] = useSearchParams();
  const initialQ = params.get('q') ?? '';

  const [q, setQ] = useState(initialQ);
  const [categoryId, setCategoryId] = useState('');
  const [brandId, setBrandId] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);

  const categories = useQuery({ queryKey: ['categories', 'all'], queryFn: () => categoriesApi.tree(true) });
  const brands = useQuery({ queryKey: ['brands'], queryFn: () => brandsApi.list() });

  const products = useQuery({
    queryKey: ['products', q, categoryId, brandId, status, page],
    queryFn: () => productsApi.list({ q, categoryId: categoryId || undefined, brandId: brandId || undefined, status: status || undefined, page }),
  });

  const flatCategories = useMemo(() => {
    const out: { id: string; label: string }[] = [];
    const walk = (nodes: typeof categories.data, depth: number) => {
      for (const n of nodes ?? []) {
        out.push({ id: n.category.id, label: '—'.repeat(depth) + ' ' + n.category.name });
        walk(n.children, depth + 1);
      }
    };
    walk(categories.data, 0);
    return out;
  }, [categories.data]);

  return (
    <>
      <PageHeader
        breadcrumb="Products & Inventory / Products"
        title="Product Management"
        subtitle="Manage your product catalog and variants"
        actions={
          <>
            {hasPermission('PRODUCT_IMPORT') && (
              <Button variant="secondary" onClick={() => navigate('/import-export')}>Import / Export</Button>
            )}
            {hasPermission('PRODUCT_CREATE') && (
              <Button onClick={() => navigate('/products/new')}>+ Add Product</Button>
            )}
          </>
        }
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0,1fr)', gap: 14 }}>
        <div className="card" style={{ padding: 14, display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div style={{ flex: '1 1 220px', minWidth: 180 }}>
            <DebouncedInput placeholder="Search by name, SKU or code…" aria-label="Search products"
              value={q} onChange={(v) => { setQ(v); setPage(0); }} />
          </div>
          <Select aria-label="Filter category" value={categoryId} onChange={(e) => { setCategoryId(e.target.value); setPage(0); }}
            style={{ width: 180, height: 38 }}>
            <option value="">All Categories</option>
            {flatCategories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
          </Select>
          <Select aria-label="Filter brand" value={brandId} onChange={(e) => { setBrandId(e.target.value); setPage(0); }}
            style={{ width: 150, height: 38 }}>
            <option value="">All Brands</option>
            {(brands.data ?? []).map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </Select>
          <Select aria-label="Filter status" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}
            style={{ width: 130, height: 38 }}>
            <option value="">All Status</option>
            <option value="ACTIVE">Active</option>
            <option value="DRAFT">Draft</option>
            <option value="ARCHIVED">Archived</option>
          </Select>
        </div>

        {products.isLoading && <Spinner />}
        {products.isError && <ErrorState message={products.error instanceof Error ? products.error.message : 'Failed to load products'} onRetry={() => void products.refetch()} />}

        {products.data && products.data.totalElements === 0 && (
          <div className="card">
            <EmptyState
              title="No products found"
              description={q || categoryId || brandId || status
                ? 'No products match the current filters. Try clearing them.'
                : 'Your catalogue is empty. Create your first product or import from CSV.'}
              action={hasPermission('PRODUCT_CREATE') ? <Button onClick={() => navigate('/products/new')}>+ Add Product</Button> : undefined}
            />
          </div>
        )}

        {products.data && products.data.totalElements > 0 && (
          <TableWrap>
            <table className="erp-table">
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Code</th>
                  <th>Article</th>
                  <th>Category</th>
                  <th>Brand</th>
                  <th className="num">Variants</th>
                  <th className="num">Price from</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {products.data.content.map((p: ProductView) => {
                  const prices = p.variants.map((v) => v.sellingPrice).filter((v): v is number => v != null);
                  const minPrice = prices.length ? Math.min(...prices) : undefined;
                  return (
                    <tr key={p.id} onClick={() => navigate(`/products/${p.id}`)} style={{ cursor: 'pointer' }}>
                      <td style={{ fontWeight: 600, color: 'var(--navy)' }}>{p.name}</td>
                      <td>{p.code}</td>
                      <td>{p.articleNo ?? '—'}</td>
                      <td>{p.category?.name ?? '—'}</td>
                      <td>{p.brand?.name ?? '—'}</td>
                      <td className="num">{p.variants.length}</td>
                      <td className="num">{minPrice !== undefined ? formatInr(minPrice) : '—'}</td>
                      <td><StatusBadge status={p.status} /></td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
            <Pagination page={page} size={products.data.size} totalElements={products.data.totalElements}
              onPage={(p) => setPage(p)} />
          </TableWrap>
        )}
      </div>
    </>
  );
}
