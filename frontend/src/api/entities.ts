/**
 * Typed API modules for all Phase 1 entities.
 * Permission gating is server-side; these functions simply call endpoints.
 */
import { get, post, put, del, download } from './client';

/* ---------------------------------------------------------------- types */
export interface Page<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }

export interface RoleView { id: string; code: string; name: string; description?: string; system: boolean; permissions: string[] }
export interface PermissionView { code: string; module: string; description?: string }
export interface UserView {
  id: string; email: string; fullName: string; phone?: string; active: boolean; superAdmin: boolean;
  mustChangePassword: boolean; roles: string[]; lastLoginAt?: string; createdAt: string; updatedAt: string; version: number;
}
export interface CompanyView {
  id: string; code: string; name: string; legalName?: string; email?: string; phone?: string;
  addressLine1?: string; addressLine2?: string; city?: string; state?: string; postalCode?: string;
  countryCode: string; currency: string; timezone: string; fyStartMonth: number; docNumbering: string;
}
export interface CategoryTreeNode {
  category: CategoryView; children: CategoryTreeNode[];
}
export interface CategoryView {
  id: string; parentId?: string; code: string; name: string; type?: string; path: string;
  depth: number; status: string; sortOrder: number;
}
export interface BrandView { id: string; code?: string; name: string; website?: string; logoStorageKey?: string; status: string }
export interface OptionView { id: string; value: string; label: string; sortOrder: number; active: boolean }
export interface AttributeView {
  id: string; code: string; name: string; dataType: string; level: string; unit?: string;
  variantDimension: boolean; system: boolean; status: string; options: OptionView[];
}
export interface EffectiveAttributeView {
  attributeId: string; code: string; name: string; dataType: string; level: string;
  variantDimension: boolean; required: boolean; sortOrder: number; inherited: boolean; options: OptionView[];
}
export interface ProductView {
  id: string; type: string; code: string; articleNo?: string; name: string; description?: string;
  category?: { id: string; code: string; name: string; type?: string };
  brand?: { id: string; code?: string; name: string };
  origin?: string; status: string; mainImageId?: string;
  attributes: { attributeCode: string; attributeName: string; dataType: string; displayValue?: string; optionId?: string }[];
  variants: VariantBrief[]; version: number; createdAt: string; updatedAt: string;
}
export interface VariantBrief {
  id: string; sku?: string; sizeValue?: string; colorName?: string; packaging?: string;
  sellingPrice?: number; status: string;
}
export interface VariantView {
  id: string; productId: string; sku?: string; sizeSystem?: string; sizeValue?: string; colorName?: string;
  packaging?: string; origin?: string; sellingPrice?: number; currency: string; status: string;
  primaryBarcode?: string; attributes: string[]; version: number;
}
export interface AttributeValueInput {
  attributeCode: string; text?: string; number?: number; bool?: boolean; date?: string; optionId?: string;
}
export interface MediaView {
  id: string; productId: string; fileName: string; mimeType: string; sizeBytes: number;
  sortOrder: number; main: boolean; uploadedAt: string;
}
export interface ImportJobView {
  id: string; jobType: string; status: string; fileName?: string; totalRows: number; validRows: number;
  errorRows: number; errorSummary?: string; createdAt: string; committedAt?: string;
}
export interface BarcodeView {
  id: string; variantId: string; code: string; symbology: string; primary: boolean; active: boolean;
  generatedAt: string; retiredAt?: string;
}
export interface AuditView {
  id: string; actorUsername: string; action: string; entityType: string; entityId?: string;
  correlationId?: string; ipAddress?: string; occurredAt: string; details: string;
}
export interface DashboardStats {
  products: number; productsActive: number; productsDraft: number; variants: number; variantsWithSku: number;
  variantsWithBarcode: number; categories: number; brands: number; attributes: number; users: number;
  importJobsCommitted: number; companyName: string; currency: string; phaseNote: string;
}

/* ---------------------------------------------------------------- identity */
export const usersApi = {
  list: (q?: string, active?: boolean, page = 0, size = 20) =>
    get<Page<UserView>>(`/users?page=${page}&size=${size}${q ? `&q=${encodeURIComponent(q)}` : ''}${active === undefined ? '' : `&active=${active}`}`),
  get: (id: string) => get<UserView>(`/users/${id}`),
  create: (body: unknown) => post<UserView>('/users', body),
  update: (id: string, body: unknown) => put<UserView>(`/users/${id}`, body),
  setStatus: (id: string, active: boolean) => put<UserView>(`/users/${id}/status`, { active }),
  resetPassword: (id: string, newPassword: string) => put<void>(`/users/${id}/password`, { newPassword }),
};

export const rolesApi = {
  list: () => get<RoleView[]>('/roles'),
  permissions: () => get<PermissionView[]>('/permissions'),
  create: (body: unknown) => post<RoleView>('/roles', body),
  update: (id: string, body: unknown) => put<RoleView>(`/roles/${id}`, body),
};

export const companyApi = {
  get: () => get<CompanyView>('/company'),
  update: (body: unknown) => put<CompanyView>('/company', body),
};

/* ---------------------------------------------------------------- catalog */
export const categoriesApi = {
  tree: (includeArchived = false) => get<CategoryTreeNode[]>(`/categories?includeArchived=${includeArchived}`),
  effectiveAttributes: (id: string) => get<EffectiveAttributeView[]>(`/categories/${id}/attributes`),
  bindAttributes: (id: string, bindings: { attributeId: string; required: boolean; sortOrder?: number }[]) =>
    put<EffectiveAttributeView[]>(`/categories/${id}/attributes`, bindings),
  create: (body: unknown) => post<CategoryView>('/categories', body),
  update: (id: string, body: unknown) => put<CategoryView>(`/categories/${id}`, body),
  setStatus: (id: string, status: 'ACTIVE' | 'ARCHIVED') => put<CategoryView>(`/categories/${id}/status`, { status }),
};

export const brandsApi = {
  list: (includeArchived = false) => get<BrandView[]>(`/brands?includeArchived=${includeArchived}`),
  create: (body: unknown) => post<BrandView>('/brands', body),
  update: (id: string, body: unknown) => put<BrandView>(`/brands/${id}`, body),
  setStatus: (id: string, status: 'ACTIVE' | 'ARCHIVED') => put<BrandView>(`/brands/${id}/status`, { status }),
};

export const attributesApi = {
  list: (includeArchived = false) => get<AttributeView[]>(`/attributes?includeArchived=${includeArchived}`),
  create: (body: unknown) => post<AttributeView>('/attributes', body),
  update: (id: string, body: unknown) => put<AttributeView>(`/attributes/${id}`, body),
  setStatus: (id: string, status: 'ACTIVE' | 'ARCHIVED') => put<AttributeView>(`/attributes/${id}/status`, { status }),
};

/* ---------------------------------------------------------------- products */
export const productsApi = {
  list: (filters: { q?: string; categoryId?: string; brandId?: string; status?: string; type?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (filters.q) p.set('q', filters.q);
    if (filters.categoryId) p.set('categoryId', filters.categoryId);
    if (filters.brandId) p.set('brandId', filters.brandId);
    if (filters.status) p.set('status', filters.status);
    if (filters.type) p.set('type', filters.type);
    p.set('page', String(filters.page ?? 0));
    p.set('size', String(filters.size ?? 12));
    return get<Page<ProductView>>(`/products?${p.toString()}`);
  },
  get: (id: string) => get<ProductView>(`/products/${id}`),
  create: (body: unknown) => post<ProductView>('/products', body),
  update: (id: string, body: unknown) => put<ProductView>(`/products/${id}`, body),
  setStatus: (id: string, status: string) => put<ProductView>(`/products/${id}/status`, { status }),
  history: (id: string, limit = 100) => get<Array<Record<string, string>>>(`/products/${id}/history?limit=${limit}`),
};

export const variantsApi = {
  listByProduct: (productId: string) => get<VariantView[]>(`/products/${productId}/variants`),
  get: (id: string) => get<VariantView>(`/variants/${id}`),
  create: (productId: string, body: unknown) => post<VariantView>(`/products/${productId}/variants`, body),
  update: (id: string, body: unknown) => put<VariantView>(`/variants/${id}`, body),
  matrix: (productId: string, body: unknown) =>
    post<{ productId: string; rows: { sizeValue?: string; colorName?: string; packaging?: string; exists: boolean; existingVariantId?: string }[]; created: number; skipped: string[] }>(
      `/products/${productId}/variants/matrix`, body),
  generateSku: (id: string, force = false) => post<{ variantId: string; sku: string }>(`/variants/${id}/generate-sku?force=${force}`),
  updatePrice: (id: string, newPrice: number, reason?: string) => put<{ variantId: string; sellingPrice: number }>(`/variants/${id}/price`, { newPrice, reason }),
  priceHistory: (id: string) => get<unknown[]>(`/variants/${id}/price-history`),
  cost: (id: string) => get<unknown>(`/variants/${id}/cost`),
};

export const barcodeApi = {
  listForVariant: (id: string) => get<BarcodeView[]>(`/variants/${id}/barcode`),
  generate: (id: string, symbology: 'CODE128' | 'QR') => post<BarcodeView>(`/variants/${id}/generate-barcode?symbology=${symbology}`),
  imageUrl: (entryId: string) => `/api/v1/barcode/${entryId}/image.png`,
  lookup: (code: string) => get<Record<string, unknown>>(`/barcode/lookup/${encodeURIComponent(code)}`),
};

export const mediaApi = {
  listForProduct: (productId: string) => get<MediaView[]>(`/products/${productId}/media`),
  upload: async (productId: string, file: File, makeMain = false) => {
    const body = new FormData();
    body.append('file', file);
    return post<MediaView>(`/products/${productId}/media?makeMain=${makeMain}`, body);
  },
  setMain: (productId: string, mediaId: string) => put(`/products/${productId}/media/${mediaId}/main`),
  reorder: (productId: string, mediaIds: string[]) => put(`/products/${productId}/media/reorder`, { mediaIds }),
  remove: (productId: string, mediaId: string) => del(`/products/${productId}/media/${mediaId}`),
  rawUrl: (mediaId: string) => `/api/v1/media/${mediaId}/raw`,
};

export const importExportApi = {
  template: () => download('/products/import/template'),
  upload: async (file: File) => {
    const body = new FormData();
    body.append('file', file);
    return post<ImportJobView>('/products/import', body);
  },
  job: (id: string) => get<{ job: ImportJobView; errorRows: { rowNumber: number; status: string; errorMessages?: string; rawData: Record<string, string> }[] }>(`/products/import/${id}`),
  commit: (id: string) => post<ImportJobView>(`/products/import/${id}/commit`),
  history: () => get<ImportJobView[]>('/products/import/history'),
  exportUrl: (q?: string) => `/api/v1/products/export${q ? `?q=${encodeURIComponent(q)}` : ''}`,
};

/* -------------------------------------------------------- platform */
export const settingsApi = {
  all: () => get<Record<string, unknown>>('/settings'),
  update: (key: string, value: unknown) => put<unknown>(`/settings/${key}`, value),
};

export const auditApi = {
  list: (filters: { entityType?: string; entityId?: string; action?: string; actor?: string; page?: number }) => {
    const p = new URLSearchParams();
    if (filters.entityType) p.set('entityType', filters.entityType);
    if (filters.entityId) p.set('entityId', filters.entityId);
    if (filters.action) p.set('action', filters.action);
    if (filters.actor) p.set('actor', filters.actor);
    p.set('page', String(filters.page ?? 0));
    p.set('size', '25');
    return get<Page<AuditView>>(`/audit-logs?${p.toString()}`);
  },
};

export const dashboardApi = {
  stats: () => get<DashboardStats>('/dashboard'),
};
