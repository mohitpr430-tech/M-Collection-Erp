import { get, post } from './client';

export interface DashboardOperations {
  businessDate: string;
  totalProducts: number;
  chinaProducts: number;
  indiaProducts: number;
  todaySalesAmount: number;
  todayBills: number;
  todayPairsSold: number;
  todayPaidAmount: number;
  todayPendingAmount: number;
  totalStockPairs: number;
  lowStockProducts: number;
  outOfStockProducts: number;
  pendingPaymentsTotal: number;
  totalCustomers: number;
}

export interface SizeStockInput {
  sizeValue: string;
  packaging: 'BOX' | 'WITHOUT_BOX';
  colorName?: string;
  qty: number;
  sellingPrice?: number;
  purchaseCost?: number;
  warehouseId?: string;
  locationId?: string;
}

export interface CreateMasterProductPayload {
  name: string;
  modelName: string;
  origin: 'CHINA' | 'INDIA';
  qualityGrade?: string;
  packagingDefault: 'BOX' | 'WITHOUT_BOX';
  hsnCode?: string;
  categoryId?: string;
  brandId?: string;
  description?: string;
  mainImageId?: string;
  sizes: SizeStockInput[];
}

export const gelaxApi = {
  dashboardOperations: () => get<DashboardOperations>('/dashboard/operations'),

  createMasterProduct: (payload: CreateMasterProductPayload) =>
    post<any>('/catalog/master-products', payload),

  catalogOverview: (params?: { origin?: string; q?: string; packaging?: string }) => {
    const qs = new URLSearchParams();
    if (params?.origin) qs.set('origin', params.origin);
    if (params?.q) qs.set('q', params.q);
    if (params?.packaging) qs.set('packaging', params.packaging);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any>(`/catalog/overview${suffix}`);
  },

  generateProductQr: (productId: string) =>
    post<{ productId: string; productCode: string; productName: string; modelName: string; origin: string; token: string; qrPath: string }>(
      `/catalog/products/${productId}/qr`,
      {}
    ),

  publicQrLookup: async (token: string) => {
    const res = await fetch(`/api/v1/public/qr/${encodeURIComponent(token)}`);
    if (!res.ok) {
      throw new Error('QR label not found or inactive');
    }
    return res.json();
  },

  warehouseRacksOverview: (warehouseId: string) =>
    get<any>(`/warehouses/${warehouseId}/racks-overview`),

  transferRackStock: (payload: {
    warehouseId: string;
    fromLocationId: string;
    toLocationId: string;
    variantId: string;
    quantity: number;
    reason?: string;
  }) => post<any>('/warehouses/transfer-stock', payload),

  posProductLookup: (code: string, warehouseId?: string) => {
    const qs = new URLSearchParams({ code });
    if (warehouseId) qs.set('warehouseId', warehouseId);
    return get<any>(`/pos/products/lookup?${qs.toString()}`);
  },

  togglePosGst: (enabled: boolean) =>
    post<{ gstEnabled: boolean }>('/pos/settings/gst-toggle', { enabled }),

  financeSalesReport: (params?: { preset?: string; from?: string; to?: string }) => {
    const qs = new URLSearchParams();
    if (params?.preset) qs.set('preset', params.preset);
    if (params?.from) qs.set('from', params.from);
    if (params?.to) qs.set('to', params.to);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any>(`/finance/sales-report${suffix}`);
  },

  pendingPayments: (params?: { from?: string; to?: string; q?: string }) => {
    const qs = new URLSearchParams();
    if (params?.from) qs.set('from', params.from);
    if (params?.to) qs.set('to', params.to);
    if (params?.q) qs.set('q', params.q);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/finance/pending-payments${suffix}`);
  },

  adminProfitabilitySummary: (params?: { preset?: string; from?: string; to?: string }) => {
    const qs = new URLSearchParams();
    if (params?.preset) qs.set('preset', params.preset);
    if (params?.from) qs.set('from', params.from);
    if (params?.to) qs.set('to', params.to);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any>(`/admin/profitability/summary${suffix}`);
  },

  adminProductProfitability: (params?: { preset?: string; from?: string; to?: string }) => {
    const qs = new URLSearchParams();
    if (params?.preset) qs.set('preset', params.preset);
    if (params?.from) qs.set('from', params.from);
    if (params?.to) qs.set('to', params.to);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/admin/profitability/products${suffix}`);
  },
};
