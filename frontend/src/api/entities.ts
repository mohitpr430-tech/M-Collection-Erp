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
  generatedAt: string; retiredAt?: string; lookupUrl?: string;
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

/* ======================================================== Phase 2: warehouse */
export interface WarehouseView { id: string; code: string; name: string; addressLine1?: string; city?: string; state?: string; status: string; version: number }
export interface LocationView {
  id: string; warehouseId: string; parentId?: string; code: string; name: string;
  locationType: 'WAREHOUSE' | 'ZONE' | 'RACK' | 'SHELF' | 'BIN'; status: 'ACTIVE' | 'BLOCKED' | 'MAINTENANCE';
  capacityQty?: string; capacityUnit: string; sortOrder: number; notes?: string; version: number;
}
export interface CapacityView {
  locationId: string; code: string; name: string; capacityQty?: string; capacityUnit: string;
  occupiedUnits: string; availableUnits?: string; rules: { packaging: string; unitsPerItem: string }[];
}

export const warehousesApi = {
  list: () => get<WarehouseView[]>('/warehouses'),
  create: (body: { code: string; name: string; addressLine1?: string; city?: string; state?: string }) => post<WarehouseView>('/warehouses', body),
  locations: (warehouseId: string) => get<LocationView[]>(`/warehouses/${warehouseId}/locations`),
  racks: (warehouseId: string) => get<LocationView[]>(`/warehouses/${warehouseId}/racks`),
  createRack: (body: { warehouseId: string; parentZoneId?: string; code: string; name?: string; shelfCount?: number; defaultShelfCapacity?: string; notes?: string }) =>
    post<LocationView[]>('/racks', body),
  shelves: (rackId: string) => get<LocationView[]>(`/racks/${rackId}/shelves`),
  updateShelf: (id: string, body: { capacityQty?: string; capacityUnit?: string; status?: string; notes?: string; overrideReason?: string }, version?: number) =>
    put<LocationView>(`/shelves/${id}${version != null ? `?v=${version}` : ''}`, body),
  updateLocation: (id: string, body: { name?: string; status?: string; notes?: string }, version?: number) =>
    put<LocationView>(`/locations/${id}${version != null ? `?v=${version}` : ''}`, body),
  capacity: (locationId: string) => get<CapacityView>(`/locations/${locationId}/capacity`),
  locationStock: (locationId: string, page = 0, size = 50) =>
    get<{ content: Record<string, unknown>[]; totalElements: number }>(`/locations/${locationId}/stock?page=${page}&size=${size}`),
};

/* ======================================================== Phase 2: inventory */
export interface InventoryRow {
  balance_id: string; variant_id: string; sku: string; size_system?: string; size_value?: string; color_name?: string;
  packaging?: string; origin?: string; product_name: string; product_code: string; product_type: string;
  warehouse_code: string; location_code: string; location_name: string; stock_status: string;
  on_hand_qty: string; reserved_qty: string; available_qty: string; min_qty?: string; reorder_qty?: string; version: number;
}
export interface LedgerRow {
  id: string; movement_no?: string; sku: string; product_name: string; warehouse_code: string;
  from_location_code?: string; to_location_code?: string; stock_status: string; quantity_delta: string;
  movement_type: string; reference_no?: string; reason?: string; user_email?: string; created_at: string;
}
export interface MovementRow {
  id: string; movement_no: string; movement_type: string; status: string; warehouse_code: string;
  from_location_code?: string; to_location_code?: string; sku: string; product_name: string;
  stock_status: string; quantity: string; reason?: string; reference_no?: string; reversal_of?: string;
  posted_by_email?: string; posted_at: string;
}
export interface AdjustmentView {
  id: string; adjustmentNo: string; warehouseId: string; status: string; reasonCode: string; reasonNote: string;
  requiresApproval: boolean; createdBy: string; submittedAt?: string; approvedAt?: string; rejectionReason?: string;
  lines: { variantId: string; locationId: string; stockStatus: string; currentQty: string; newQty: string; deltaQty: string }[];
  version: number;
}
export interface CountView {
  id: string; countNo: string; warehouseId: string; locationId?: string; scope: string; status: string; note?: string;
  createdBy: string; submittedAt?: string; approvedAt?: string; version: number;
  lines: { id: string; variantId: string; locationId: string; stockStatus: string; systemQty: string; countedQty?: string; varianceQty?: string }[];
}
export interface ReservationView {
  id: string; variantId: string; warehouseId: string; locationId: string; quantity: string;
  source: string; referenceOrderId: string; status: string; expiresAt: string;
}
export interface LookupSettingsView { showAvailability: boolean; showLocation: boolean; showProductImage: boolean; allowCodeLookup: boolean }

const qs = (params: Record<string, string | number | undefined>) => {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') p.set(k, String(v));
  const s = p.toString();
  return s ? `?${s}` : '';
};

export const inventoryApi = {
  search: (params: Record<string, string | number | undefined>) => get<Page<InventoryRow>>(`/inventory${qs(params)}`),
  variantStock: (variantId: string) => get<{
    onHand: string; available: string; reserved: string; damaged: string; quarantined: string; blocked: string;
    locations: { location_code: string; location_name: string; warehouse_code: string; stock_status: string; on_hand_qty: string; reserved_qty: string; available_qty: string }[];
  }>(`/inventory/variants/${variantId}`),
  ledger: (params: Record<string, string | number | undefined>) => get<Page<LedgerRow>>(`/inventory/ledger${qs(params)}`),
  summary: () => get<{ sellableOnHand: string; reserved: string; available: string; damaged: string; quarantined: string; activeReservations: number; movementsToday: number }>('/inventory/summary'),
  alerts: () => get<{ variant_id: string; sku: string; product_name: string; size_value?: string; available_qty: string; min_qty: string; reorder_qty: string; alert: string }[]>('/inventory/alerts'),
  reconcile: () => get<Record<string, unknown>[]>('/inventory/reconcile'),
  setThresholds: (variantId: string, body: { minQty?: string; reorderQty?: string; preferredLocationId?: string }) =>
    put<unknown>(`/inventory/variants/${variantId}/thresholds`, body),
};

export const openingStockApi = {
  post: (body: { warehouseId: string; referenceNo?: string; reason: string; lines: { variantId: string; locationId: string; stockStatus?: string; quantity: string; referenceNo?: string }[] }, idemKey?: string) =>
    post<{ postedLines: number }>('/inventory/opening-stock', body, idemKey ? { 'Idempotency-Key': idemKey } : undefined),
  importPreview: (csv: string, fileName: string) => post<{ jobId: string; totalRows: number; validRows: number; errorRows: number; errorSummary?: string }>(`/inventory/opening-stock/import?fileName=${encodeURIComponent(fileName)}`, csv),
  importCommit: (jobId: string) => post<{ committedRows: number }>(`/inventory/opening-stock/import/${jobId}/commit`),
  job: (jobId: string) => get<{ status: string; totalRows: number; validRows: number; errorRows: number; errorSummary: string }>(`/inventory/opening-stock/import/${jobId}`),
  templateUrl: '/api/v1/inventory/opening-stock/template',
};

export const movementsApi = {
  transfer: (body: { warehouseId: string; fromLocationId: string; toLocationId: string; variantId: string; stockStatus?: string; quantity: string; referenceNo?: string; reason?: string; capacityOverrideReason?: string }, idemKey?: string) =>
    post<{ movementNo: string }>('/inventory/movements', body, idemKey ? { 'Idempotency-Key': idemKey } : undefined),
  list: (params: Record<string, string | number | undefined>) => get<Page<MovementRow>>(`/inventory/movements${qs(params)}`),
  reverse: (id: string, reason: string) => post<{ reversalMovementNo: string }>(`/inventory/movements/${id}/reverse`, { reason }),
};

export const adjustmentsApi = {
  list: (status?: string) => get<Page<AdjustmentView>>(`/inventory/adjustments${qs({ status })}`),
  get: (id: string) => get<AdjustmentView>(`/inventory/adjustments/${id}`),
  create: (body: { warehouseId: string; reasonCode: string; reasonNote: string; lines: { variantId: string; locationId: string; stockStatus?: string; newQty: string }[] }) => post<AdjustmentView>('/inventory/adjustments', body),
  submit: (id: string) => post<AdjustmentView>(`/inventory/adjustments/${id}/submit`),
  approve: (id: string) => post<AdjustmentView>(`/inventory/adjustments/${id}/approve`),
  reject: (id: string, reason: string) => post<AdjustmentView>(`/inventory/adjustments/${id}/reject`, { reason }),
  post: (id: string) => post<AdjustmentView>(`/inventory/adjustments/${id}/post`),
};

export const countsApi = {
  list: (status?: string) => get<Page<CountView>>(`/stock-counts${qs({ status })}`),
  get: (id: string) => get<CountView>(`/stock-counts/${id}`),
  create: (body: { warehouseId: string; locationId?: string; scope: string; variantIds?: string[]; note?: string }) => post<CountView>('/stock-counts', body),
  entry: (id: string, body: { variantId: string; locationId: string; stockStatus?: string; countedQty: string }) =>
    post<{ systemQty: string; countedQty: string; varianceQty: string }>(`/stock-counts/${id}/entries`, body),
  submit: (id: string) => post<CountView>(`/stock-counts/${id}/submit`),
  approve: (id: string) => post<CountView>(`/stock-counts/${id}/approve`),
  post: (id: string) => post<CountView>(`/stock-counts/${id}/post`),
};

export const reservationsApi = {
  list: (status?: string) => get<Page<ReservationView>>(`/inventory/reservations${qs({ status })}`),
  reserve: (body: { variantId: string; warehouseId: string; locationId?: string; quantity: string; source?: string; referenceOrderId?: string; expiryDays?: number }) =>
    post<ReservationView>('/inventory/reservations', body),
  release: (id: string, reason?: string) => post<ReservationView>(`/inventory/reservations/${id}/release`, { reason }),
};

export const barcodeExtApi = {
  lookupSettings: () => get<LookupSettingsView>('/barcode/lookup-settings'),
  updateLookupSettings: (body: LookupSettingsView) => put<LookupSettingsView>('/barcode/lookup-settings', body),
  regenerateToken: (entryId: string) => post<{ lookupUrl: string }>(`/barcode/${entryId}/regenerate-lookup-token`),
  lookupLocations: (code: string) => get<{ locations: { location_code: string; location_name: string; warehouse_code: string; available_qty: string }[] }>(`/barcode/lookup/${code}/locations`),
  publicTokenLookup: (token: string) => fetch(`/api/v1/public/lookup/token/${token}`).then((r) => r.ok ? r.json() : r.json().then((j) => Promise.reject(new Error(j.message || 'Lookup failed')))),
};
