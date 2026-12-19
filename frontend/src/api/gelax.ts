import { get, getToken, post, put } from './client';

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

  posProductCatalog: (q?: string, warehouseId?: string) => {
    const qs = new URLSearchParams();
    if (q) qs.set('q', q);
    if (warehouseId) qs.set('warehouseId', warehouseId);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/pos/products/catalog${suffix}`);
  },

  posCustomerSearch: (q?: string) => {
    const qs = new URLSearchParams();
    if (q) qs.set('q', q);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/pos/customers/search${suffix}`);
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

  payrollEmployees: () => get<any[]>('/finance/payroll/employees'),

  createEmployee: (payload: any) => post<any>('/finance/payroll/employees', payload),

  updateEmployee: (id: string, payload: any) => put<any>(`/finance/payroll/employees/${id}`, payload),

  monthlyPayroll: (year: number, month: number) =>
    get<any>(`/finance/payroll/monthly?year=${year}&month=${month}`),

  paySalary: (payload: any) => post<any>('/finance/payroll/pay', payload),

  payrollAttendance: (date?: string) =>
    get<any[]>(`/finance/payroll/attendance${date ? `?date=${encodeURIComponent(date)}` : ''}`),

  markAttendance: (payload: { employeeId: string; attendanceDate: string; status: string; workSummary?: string }) =>
    post<any>('/finance/payroll/attendance', payload),

  salaryHistory: (params?: { employeeId?: string; year?: number; month?: number; status?: string }) => {
    const qs = new URLSearchParams();
    if (params?.employeeId) qs.set('employeeId', params.employeeId);
    if (params?.year) qs.set('year', String(params.year));
    if (params?.month) qs.set('month', String(params.month));
    if (params?.status) qs.set('status', params.status);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/finance/payroll/history${suffix}`);
  },

  // --- Wholesale Customer 360° Profile ---
  wholesaleCustomerProfile: (customerId: string) =>
    get<any>(`/wholesale/customers/${customerId}/profile`),

  // --- Wholesale Product Catalogue (Admin-only, non-financial) ---
  catalogueItems: (params?: {
    origin?: string;
    categoryId?: string;
    brandId?: string;
    inStockOnly?: boolean;
    sizeValue?: string;
    q?: string;
  }) => {
    const qs = new URLSearchParams();
    if (params?.origin) qs.set('origin', params.origin);
    if (params?.categoryId) qs.set('categoryId', params.categoryId);
    if (params?.brandId) qs.set('brandId', params.brandId);
    if (params?.inStockOnly !== undefined) qs.set('inStockOnly', String(params.inStockOnly));
    if (params?.sizeValue) qs.set('sizeValue', params.sizeValue);
    if (params?.q) qs.set('q', params.q);
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return get<any[]>(`/wholesale/catalogue/items${suffix}`);
  },

  downloadCataloguePdf: async (payload: {
    origin?: string;
    categoryId?: string;
    brandId?: string;
    inStockOnly?: boolean;
    sizeValue?: string;
    q?: string;
    productIds?: string[];
  }): Promise<Blob> => {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    const token = getToken();
    if (token) headers['Authorization'] = `Bearer ${token}`;
    const res = await fetch('/api/v1/wholesale/catalogue/pdf', {
      method: 'POST',
      headers,
      body: JSON.stringify(payload),
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => 'Failed to generate PDF');
      throw new Error(txt || `HTTP ${res.status}`);
    }
    return res.blob();
  },

  shareCatalogueWhatsApp: (payload: { phone: string; customerName?: string; note?: string }) =>
    post<{ ok: boolean; clickToChatUrl?: string; messageId?: string; status?: string }>(
      '/wholesale/catalogue/share-whatsapp',
      payload
    ),

  // --- Wholesale Product Enquiries ---
  wholesaleEnquiries: (status?: string) =>
    get<any[]>(`/wholesale/enquiries${status ? `?status=${encodeURIComponent(status)}` : ''}`),

  createWholesaleEnquiry: (payload: {
    customerId?: string;
    customerName: string;
    customerMobile?: string;
    productCode: string;
    requestedSize: string;
    requestedQty: number;
    notes?: string;
  }) => post<any>('/wholesale/enquiries', payload),

  approveWholesaleEnquiry: (id: string) => post<any>(`/wholesale/enquiries/${id}/approve`, {}),

  rejectWholesaleEnquiry: (id: string) => post<any>(`/wholesale/enquiries/${id}/reject`, {}),

  createOrderFromEnquiry: (id: string) => post<any>(`/wholesale/enquiries/${id}/create-order`, {}),

  // --- WhatsApp Integration ---
  whatsappStatus: () => get<any>('/integrations/whatsapp/status'),

  whatsappConnect: (payload: {
    businessName: string;
    phoneNumber?: string;
    phoneNumberId?: string;
    wabaId?: string;
    accessToken?: string;
    mode?: string;
  }) => post<any>('/integrations/whatsapp/connect', payload),

  whatsappDisconnect: () => post<any>('/integrations/whatsapp/disconnect', {}),

  whatsappReconnect: () => post<any>('/integrations/whatsapp/reconnect', {}),

  whatsappTemplates: () => get<any[]>('/integrations/whatsapp/templates'),

  whatsappUpdateTemplate: (id: string, payload: { messageBody: string; isActive: boolean; businessName?: string }) =>
    put<any>(`/integrations/whatsapp/templates/${id}`, payload),

  whatsappMessages: (status?: string) =>
    get<any[]>(`/integrations/whatsapp/messages${status ? `?status=${encodeURIComponent(status)}` : ''}`),

  whatsappRetryMessage: (id: string) => post<any>(`/integrations/whatsapp/messages/${id}/retry`, {}),

  whatsappSendManual: (payload: {
    eventType: string;
    salesChannel?: string;
    recipientPhone: string;
    recipientName?: string;
    vars?: Record<string, string>;
    dedupKey?: string;
  }) => post<any>('/integrations/whatsapp/send-manual', payload),
};
