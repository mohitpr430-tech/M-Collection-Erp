// Phase 4 — POS API layer (search, barcode, carts, checkout, sales, returns, shifts, reports)
import { get, post, put } from './client';

export interface PageResponse<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }

export interface ProductRow {
  variantId: string; sku: string; productName: string; article?: string;
  sizeValue?: string; colorName?: string; categoryName?: string;
  sellingPrice: number; availableQty: number; productStatus: string; mainImageId?: string;
}

export interface BarcodeView {
  variantId: string; barcode: string; sku: string; productName: string; article?: string;
  sizeValue?: string; colorName?: string; sellingPrice: number; availableQty: number;
  productStatus: string; barcodeSymbology: string;
}

export interface CartItemView {
  variantId: string; sku: string; productName: string; sizeValue?: string; colorName?: string;
  qty: number; unitPrice: number; priceOverridden: boolean; discountPercent: number;
  discountApprovedBy?: string; taxRatePercent: number; hsn?: string;
}

export interface CartView {
  id: string; status: string; cashierId: string; warehouseId: string; terminalId?: string;
  shiftId?: string; customerName?: string; customerMobile?: string; customerGstin?: string;
  customerState?: string; invoiceDiscountPercent: number; invoiceDiscountAmount: number;
  notes?: string; version: number; items: CartItemView[]; estimatedTotal: number;
}

export interface CartItemRequest {
  variantId: string; qty: number; unitPrice?: number; discountPercent?: number;
  discountApprovedBy?: string; taxRatePercent?: number; hsn?: string;
}

export interface SettingsView {
  id: string; gstEnabled: boolean; pricesTaxInclusive: boolean; defaultGstRatePercent: number;
  sellerState?: string; cashierDiscountPercentLimit: number; shiftVarianceApprovalLimit: number;
  returnPolicyText?: string; invoiceFooter?: string; version: number;
}

export interface TerminalView { id: string; code: string; name: string; warehouseId: string; warehouseCode: string; status: string }

export interface PaymentRequest {
  method: 'CASH' | 'UPI' | 'CARD' | 'BANK_TRANSFER' | 'COD' | 'CREDIT' | 'OTHER'; amount: number; tenderedAmount?: number;
  referenceNo?: string; txnId?: string;
}

export interface CheckoutResponse {
  saleId: string; invoiceNo: string; grandTotal: number; changeDue: number;
  paymentStatus: string; balanceDue: number; status: string;
}

export interface SaleItemView {
  id: string; lineNo: number; variantId: string; sku: string; productName: string;
  sizeValue?: string; colorName?: string; hsn?: string; qty: number; unitPrice: number;
  priceOverridden: boolean; discountPercent: number; discountAmount: number;
  taxRatePercent: number; taxableValue: number; cgst: number; sgst: number; igst: number; lineTotal: number;
}

export interface PaymentView {
  id: string; method: string; amount: number; tenderedAmount?: number; status: string;
  referenceNo?: string; txnId?: string; verifiedByName?: string; verifiedAt?: string;
}

export interface SaleView {
  id: string; invoiceNo: string; status: string; paymentStatus: string;
  warehouseId: string; warehouseCode?: string; terminalId?: string; terminalCode?: string;
  shiftId?: string; cashierName?: string; customerName?: string; customerMobile?: string;
  customerGstin?: string; customerState?: string;
  subtotal: number; itemDiscountTotal: number; invoiceDiscount: number; taxTotal: number;
  cgstTotal: number; sgstTotal: number; igstTotal: number; grandTotal: number;
  paidTotal: number; balanceDue: number; changeDue: number; notes?: string;
  gstEnabled: string; gstRatePercent: number; sellerState?: string;
  returnPolicyText?: string; invoiceFooter?: string; createdAt: string; version: number;
  canCancel: boolean; items: SaleItemView[]; payments: PaymentView[];
}

export interface ReturnItemView {
  id: string; saleItemId: string; variantId: string; sku: string; productName: string;
  qty: number; condition: string; unitRate: number; reasonCode?: string;
}

export interface ReturnView {
  id: string; returnNo: string; saleId: string; invoiceNo: string; status: string;
  reason?: string; refundMethod?: string; refundReference?: string; refundAmount: number;
  exchangeNote?: string; relatedNewSaleId?: string; requestedByName?: string;
  approvedByName?: string; postedAt?: string; version: number; items: ReturnItemView[];
}

export interface ReturnEligibilityRow {
  saleItemId: string; variantId: string; sku: string; productName: string; sizeValue?: string;
  soldQty: number; alreadyReturnedQty: number; eligibleQty: number; unitPrice: number;
}

export interface ShiftView {
  id: string; terminalId: string; terminalCode?: string; cashierName?: string; status: string;
  openingCash: number; openingNotes?: string; openedAt: string;
  expectedCash?: number; countedCash?: number; cashVariance?: number;
  cashSalesTotal?: number; upiTotal?: number; cardTotal?: number; refundTotal?: number;
  cashInTotal: number; cashOutTotal: number; expenseTotal: number;
  closingNotes?: string; approvalRequired: boolean; closedAt?: string; version: number;
  movements: { id: string; type: string; amount: number; reason: string; createdByName?: string; createdAt: string }[];
}

export const posApi = {
  search: (warehouseId: string, q: string, categoryId?: string, limit = 30) => {
    const p = new URLSearchParams();
    p.set('warehouseId', warehouseId);
    if (q) p.set('q', q);
    if (categoryId) p.set('categoryId', categoryId);
    p.set('limit', String(limit));
    return get<ProductRow[]>(`/pos/products/search?${p}`);
  },
  barcode: (code: string, warehouseId: string) =>
    get<BarcodeView>(`/pos/barcodes/${encodeURIComponent(code)}?warehouseId=${warehouseId}`),
  settings: () => get<SettingsView>('/pos/settings'),
  updateSettings: (body: unknown) => put<SettingsView>('/pos/settings', body),
  terminals: () => get<TerminalView[]>('/pos/terminals'),
  createTerminal: (body: unknown) => post<TerminalView>('/pos/terminals', body),
};

export const cartApi = {
  create: (body: unknown) => post<CartView>('/pos/carts', body),
  update: (id: string, version: number, body: unknown) => put<CartView>(`/pos/carts/${id}?v=${version}`, body),
  get: (id: string) => get<CartView>(`/pos/carts/${id}`),
  hold: (id: string) => post<CartView>(`/pos/carts/${id}/hold`, null),
  resume: (id: string) => post<CartView>(`/pos/carts/${id}/resume`, null),
  cancel: (id: string) => post<{ cancelled: boolean }>(`/pos/carts/${id}/cancel`, null),
  held: () => get<CartView[]>('/pos/carts/held'),
};

export interface SaleListRow {
  id: string; invoiceNo: string; status: string; paymentStatus: string;
  cashierName?: string; customerName?: string; grandTotal: number; paidTotal: number;
  balanceDue: number; createdAt: string; paymentMethods: string;
}

export const salesApi = {
  checkout: (body: { cartId: string; payments: PaymentRequest[]; notes?: string }, idemKey: string) =>
    post<CheckoutResponse>('/pos/checkout', body, { 'Idempotency-Key': idemKey }),
  list: (f: { status?: string; paymentStatus?: string; cashierId?: string; mobile?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.paymentStatus) p.set('paymentStatus', f.paymentStatus);
    if (f.cashierId) p.set('cashierId', f.cashierId);
    if (f.mobile) p.set('mobile', f.mobile);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 15));
    return get<PageResponse<SaleListRow>>(`/sales?${p}`);
  },
  get: (id: string) => get<SaleView>(`/sales/${id}`),
  invoice: (id: string, reprint = false) => get<SaleView>(`/sales/${id}/invoice${reprint ? '?reprint=true' : ''}`),
  cancel: (id: string, reason: string) => post<SaleView>(`/sales/${id}/cancel`, { reason }),
  verify: (saleId: string, paymentId: string, approve: boolean) =>
    post<SaleView>(`/sales/${saleId}/payments/${paymentId}/verify`, { approve }),
  returnEligibility: (saleId: string) => get<ReturnEligibilityRow[]>(`/sales/${saleId}/return-eligibility`),
  createReturn: (saleId: string, body: unknown) => post<ReturnView>(`/sales/${saleId}/returns`, body),
  returnsForSale: (saleId: string) => get<ReturnView[]>(`/sales/${saleId}/returns`),
  returnsList: (f: { status?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<{ id: string; returnNo: string; invoiceNo: string; status: string; refundAmount: number; requestedByName?: string; createdAt: string }>>(`/returns?${p}`);
  },
  returnDetail: (id: string) => get<ReturnView>(`/returns/${id}`),
  approveReturn: (id: string, body?: { refundMethod?: string; refundReference?: string }) => post<ReturnView>(`/returns/${id}/approve`, body ?? null),
  postReturn: (id: string, idemKey: string) => post<ReturnView>(`/returns/${id}/post`, null, { 'Idempotency-Key': idemKey }),
};

export const shiftApi = {
  open: (body: { terminalId: string; openingCash?: number; openingNotes?: string }) =>
    post<ShiftView>('/pos/shifts/open', body),
  close: (id: string, body: { countedCash: number; closingNotes?: string }, idemKey: string) =>
    post<ShiftView>(`/pos/shifts/${id}/close`, body, { 'Idempotency-Key': idemKey }),
  get: (id: string) => get<ShiftView>(`/pos/shifts/${id}`),
  addMovement: (id: string, body: { type: string; amount: number; reason: string }) =>
    post<ShiftView>(`/pos/shifts/${id}/cash-movements`, body),
  list: (f: { status?: string; terminalId?: string; cashierId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.terminalId) p.set('terminalId', f.terminalId);
    if (f.cashierId) p.set('cashierId', f.cashierId);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 15));
    return get<PageResponse<ShiftView>>(`/pos/shifts?${p}`);
  },
  openShifts: () => get<ShiftView[]>('/pos/shifts/open'),
};

export const reportApi = {
  daily: (from: string, to?: string) => {
    const p = new URLSearchParams({ from });
    if (to) p.set('to', to);
    return get<Record<string, number | string>>(`/reports/sales/daily?${p}`);
  },
  products: (from: string, to?: string) => {
    const p = new URLSearchParams({ from });
    if (to) p.set('to', to);
    return get<{ sku: string; product_name: string; size_value?: string; color_name?: string; qty_sold: number; sales_value: number; qty_returned: number; net_qty: number }[]>(`/reports/sales/products?${p}`);
  },
  cashiers: (from: string, to?: string) => {
    const p = new URLSearchParams({ from });
    if (to) p.set('to', to);
    return get<{ cashier: string; invoices: number; sales_value: number; discounts: number; collected: number; cash: number; upi: number; card: number; refunds: number }[]>(`/reports/sales/cashiers?${p}`);
  },
};
