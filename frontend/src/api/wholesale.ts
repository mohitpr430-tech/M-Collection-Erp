// Phase 5 — Wholesale API layer
import { get, post, put } from './client';

export interface PageResponse<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }

export interface CustomerCategory { id: string; code: string; name: string; description?: string; isDefault: boolean }

export interface CustomerView {
  id: string; code: string; businessName: string; contactPerson?: string; mobile: string;
  altMobile?: string; email?: string; billingAddress?: string; shippingAddress?: string;
  state?: string; city?: string; pincode?: string; gstin?: string; pan?: string;
  businessType?: string; categoryId: string; categoryName?: string; salespersonId?: string;
  salespersonName?: string; creditLimit: number; creditPeriodDays: number; creditStatus: string;
  paymentTerms?: string; defaultPriceListId?: string; defaultPriceListCode?: string;
  status: string; internalNotes?: string; version: number;
}

export interface CustomerUpsert {
  code?: string; businessName: string; contactPerson?: string; mobile: string; altMobile?: string;
  email?: string; billingAddress?: string; shippingAddress?: string; state?: string; city?: string;
  pincode?: string; gstin?: string; pan?: string; businessType?: string; categoryId: string;
  salespersonId?: string; creditLimit?: number; creditPeriodDays?: number; creditStatus?: string;
  paymentTerms?: string; defaultPriceListId?: string; status?: string; internalNotes?: string;
}

export interface CreditView {
  customerId: string; customerCode: string; businessName: string; creditLimit: number;
  creditPeriodDays: number; creditStatus: string; invoiceOutstanding: number;
  committedOrderExposure: number; totalExposure: number; availableCredit: number;
  overdueAmount: number; unallocatedAdvances: number; lastPaymentDate?: string;
  oldestOutstandingInvoice?: string; oldestOutstandingDueDate?: string; version: number;
  approvals: { id: string; type: string; amount: number; reason: string; approvedByName?: string; approvedAt: string; orderId?: string }[];
}

export interface PriceListView {
  id: string; code: string; name: string; listType: string; priority: number;
  effectiveFrom: string; effectiveTo?: string; isDefault: boolean; status: string; version: number;
  items: { id: string; variantId: string; sku: string; productName: string; minQty: number; fixedPrice?: number; discountPercent?: number }[];
}

export interface QuoteItem { variantId: string; qty: number; unitPrice?: number; discountPercent?: number }

export interface QuotationView {
  id: string; quoteNo: string; customerId: string; customerName: string; status: string;
  validUntil?: string; deliveryNotes?: string; paymentTerms?: string; internalNotes?: string;
  salespersonId?: string; salespersonName?: string; subtotal: number; discountTotal: number;
  taxTotal: number; cgstTotal: number; sgstTotal: number; igstTotal: number; grandTotal: number;
  convertedOrderId?: string; createdAt: string; version: number; canConvert: boolean;
  items: { id: string; lineNo: number; variantId: string; sku: string; productName: string;
    sizeValue?: string; colorName?: string; qty: number; unitPrice: number; priceSource?: string;
    discountPercent: number; taxRatePercent: number; lineTotal: number }[];
}

export interface OrderItemView {
  id: string; lineNo: number; variantId: string; sku: string; productName: string;
  sizeValue?: string; colorName?: string; qty: number; minQty: number; unitPrice: number;
  priceSource?: string; priceOverridden: boolean; discountPercent: number; taxRatePercent: number;
  lineTotal: number; reservedQty: number; fulfilledQty: number; invoicedQty: number;
}

export interface OrderView {
  id: string; orderNo: string; customerId: string; customerName: string; warehouseId: string;
  warehouseCode?: string; status: string; quotationId?: string; quotationNo?: string;
  salespersonId?: string; salespersonName?: string; deliveryAddress?: string; deliveryNotes?: string;
  paymentTerms?: string; creditException: boolean; subtotal: number; discountTotal: number;
  taxTotal: number; cgstTotal: number; sgstTotal: number; igstTotal: number; grandTotal: number;
  cancelReason?: string; createdAt: string; version: number; items: OrderItemView[];
}

export interface OrderUpsert {
  customerId: string; warehouseId: string; salespersonId?: string; deliveryAddress?: string;
  deliveryNotes?: string; paymentTerms?: string;
  items: { variantId: string; qty: number; unitPrice?: number; discountPercent?: number; minQty?: number }[];
}

export interface FulfillmentView {
  id: string; fulfillmentNo: string; orderId: string; orderNo: string; warehouseCode?: string;
  status: string; notes?: string; fulfilledByName?: string; createdAt: string;
  items: { id: string; orderItemId: string; sku: string; productName: string; qty: number; locationCode?: string }[];
}

export interface InvoiceView {
  id: string; invoiceNo: string; customerId: string; customerName: string; customerGstin?: string;
  billingAddress?: string; shippingAddress?: string; orderId?: string; orderNo?: string; status: string;
  invoiceDate: string; dueDate?: string; paymentTerms?: string; subtotal: number; discountTotal: number;
  taxTotal: number; cgstTotal: number; sgstTotal: number; igstTotal: number; grandTotal: number;
  paidTotal: number; creditNoteTotal: number; outstanding: number; paymentStatus: string;
  createdAt: string; version: number;
  items: { id: string; lineNo: number; orderItemId?: string; variantId: string; sku: string;
    productName: string; sizeValue?: string; colorName?: string; qty: number; unitPrice: number;
    discountPercent: number; taxRatePercent: number; taxableValue: number; cgst: number;
    sgst: number; igst: number; lineTotal: number }[];
}

export interface ReceiptView {
  id: string; receiptNo: string; customerId: string; customerName: string; receiptDate: string;
  amount: number; method: string; referenceNo?: string; txnId?: string; status: string;
  allocatedAmount: number; unallocatedAmount: number; notes?: string; recordedByName?: string;
  verifiedByName?: string; verifiedAt?: string; reversedByName?: string; reversedAt?: string;
  reversalReason?: string;
  allocations: { id: string; invoiceId: string; invoiceNo: string; amount: number; allocatedByName?: string; allocatedAt: string }[];
}

export interface OutstandingView {
  customerId: string; customerCode: string; businessName: string; creditLimit: number;
  creditStatus: string; totalOutstanding: number; currentDue: number; overdueAmount: number;
  availableCredit: number; unallocatedAdvances: number; lastPaymentDate?: string;
  oldestOutstandingInvoice?: string;
  invoices: { invoiceId: string; invoiceNo: string; invoiceDate: string; dueDate?: string;
    grandTotal: number; paidTotal: number; creditNoteTotal: number; outstanding: number; bucket: string }[];
}

export interface StatementView {
  customerId: string; customerCode: string; businessName: string; openingBalanceNote: string;
  closingBalance: number;
  rows: { date: string; type: string; reference: string; description?: string; debit: number; credit: number; balance: number }[];
}

export interface WReturnView {
  id: string; returnNo: string; invoiceId: string; invoiceNo: string; customerName: string;
  status: string; reason?: string; refundMethod?: string; refundReference?: string;
  refundAmount: number; creditNoteId?: string; creditNo?: string; requestedByName?: string;
  approvedByName?: string; postedAt?: string; version: number;
  items: { id: string; invoiceItemId: string; variantId: string; sku: string; productName: string;
    qty: number; condition: string; unitRate: number; reasonCode?: string }[];
}

export interface WReturnEligibilityRow {
  invoiceItemId: string; variantId: string; sku: string; productName: string;
  invoicedQty: number; alreadyReturnedQty: number; eligibleQty: number; unitPrice: number;
}

const headers = (idem?: string) => (idem ? { 'Idempotency-Key': idem } : undefined);

export const wholesaleApi = {
  categories: () => get<CustomerCategory[]>('/customer-categories'),
  createCategory: (b: unknown) => post<CustomerCategory>('/customer-categories', b),
  customers: (f: { status?: string; categoryId?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.categoryId) p.set('categoryId', f.categoryId);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<CustomerView>>(`/customers?${p}`);
  },
  customer: (id: string) => get<CustomerView>(`/customers/${id}`),
  createCustomer: (b: CustomerUpsert) => post<CustomerView>('/customers', b),
  updateCustomer: (id: string, b: CustomerUpsert) => put<CustomerView>(`/customers/${id}`, b),
  credit: (id: string) => get<CreditView>(`/customers/${id}/credit`),
  updateCredit: (id: string, b: unknown) => put<CustomerView>(`/customers/${id}/credit`, b),

  priceLists: () => get<PriceListView[]>('/wholesale/price-lists'),
  createPriceList: (b: unknown) => post<PriceListView>('/wholesale/price-lists', b),
  addPriceItem: (id: string, b: unknown) => post(`/wholesale/price-lists/${id}/items`, b),
  assignPriceList: (id: string, b: unknown) => post(`/wholesale/price-lists/${id}/assignments`, b),
  assignments: (id: string) => get<{ id: string; scope: string; customerName?: string; categoryName?: string; priceListCode: string }[]>(`/wholesale/price-lists/${id}/assignments`),
  resolvePrice: (variantId: string, qty: number, customerId: string) =>
    get<{ unitPrice: number; source: string }>(`/wholesale/price-resolve?variantId=${variantId}&qty=${qty}&customerId=${customerId}`),

  quotations: (f: { status?: string; customerId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.customerId) p.set('customerId', f.customerId);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<QuotationView>>(`/wholesale/quotations?${p}`);
  },
  quotation: (id: string) => get<QuotationView>(`/wholesale/quotations/${id}`),
  createQuotation: (b: unknown) => post<QuotationView>('/wholesale/quotations', b),
  sendQuotation: (id: string) => post<QuotationView>(`/wholesale/quotations/${id}/send`, null),
  acceptQuotation: (id: string) => post<QuotationView>(`/wholesale/quotations/${id}/accept`, null),
  rejectQuotation: (id: string) => post<QuotationView>(`/wholesale/quotations/${id}/reject`, null),
  convertQuotation: (id: string, warehouseId: string, idem: string) =>
    post<{ orderId: string }>(`/wholesale/quotations/${id}/convert?warehouseId=${warehouseId}`, null, headers(idem)),

  orders: (f: { status?: string; customerId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.customerId) p.set('customerId', f.customerId);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<OrderView>>(`/wholesale/orders?${p}`);
  },
  order: (id: string) => get<OrderView>(`/wholesale/orders/${id}`),
  createOrder: (b: OrderUpsert, submit: boolean) => post<OrderView>(`/wholesale/orders?submit=${submit}`, b),
  submitOrder: (id: string) => post<OrderView>(`/wholesale/orders/${id}/submit`, null),
  confirmOrder: (id: string, b: { overrideApproved?: boolean; overrideReason?: string }, idem: string) =>
    post<OrderView>(`/wholesale/orders/${id}/confirm`, b, headers(idem)),
  reserveOrder: (id: string, idem: string) => post<OrderView>(`/wholesale/orders/${id}/reserve`, null, headers(idem)),
  cancelOrder: (id: string, reason: string) => post<OrderView>(`/wholesale/orders/${id}/cancel`, { reason }),
  fulfillOrder: (id: string, b: { notes?: string; lines: { orderItemId: string; qty: number; locationId?: string }[] }, idem: string) =>
    post<FulfillmentView>(`/wholesale/orders/${id}/fulfill`, b, headers(idem)),
  invoiceOrder: (id: string, idem: string) => post<InvoiceView>(`/wholesale/orders/${id}/invoice`, null, headers(idem)),
  invoices: (f: { status?: string; customerId?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.customerId) p.set('customerId', f.customerId);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<InvoiceView>>(`/wholesale/orders/invoices?${p}`);
  },
  invoice: (id: string) => get<InvoiceView>(`/wholesale/orders/invoices/${id}`),

  outstanding: (customerId: string) => get<OutstandingView>(`/receivables/customers/${customerId}/outstanding`),
  statement: (customerId: string) => get<StatementView>(`/receivables/customers/${customerId}/statement`),
  receipts: (f: { status?: string; customerId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.customerId) p.set('customerId', f.customerId);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<ReceiptView>>(`/receivables/collections?${p}`);
  },
  createReceipt: (b: { customerId: string; amount: number; method: string; txnId?: string; referenceNo?: string; notes?: string; receiptDate?: string }, idem: string) =>
    post<ReceiptView>('/receivables/collections', b, headers(idem)),
  verifyReceipt: (id: string, approve: boolean) => post<ReceiptView>(`/receivables/collections/${id}/verify`, { approve }),
  allocateReceipt: (id: string, lines: { invoiceId: string; amount: number }[], idem: string) =>
    post<ReceiptView>(`/receivables/collections/${id}/allocate`, { lines }, headers(idem)),
  reverseReceipt: (id: string, reason: string) => post<ReceiptView>(`/receivables/collections/${id}/reverse`, { reason }),

  returnEligibility: (invoiceId: string) => get<WReturnEligibilityRow[]>(`/wholesale/returns/eligibility?invoiceId=${invoiceId}`),
  createReturn: (invoiceId: string, b: { reason: string; lines: { invoiceItemId: string; qty: number; condition: string; reasonCode?: string }[] }) =>
    post<WReturnView>(`/wholesale/returns?invoiceId=${invoiceId}`, b),
  returns: (f: { status?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    p.set('page', String(f.page ?? 0)); p.set('size', String(f.size ?? 15));
    return get<PageResponse<WReturnView>>(`/wholesale/returns?${p}`);
  },
  approveReturn: (id: string, b: { refundMethod: string; refundReference?: string }) =>
    post<WReturnView>(`/wholesale/returns/${id}/approve`, b),
  postReturn: (id: string, idem: string) => post<WReturnView>(`/wholesale/returns/${id}/post`, null, headers(idem)),
  creditNotes: () => get<{ id: string; creditNo: string; invoiceNo: string; returnNo: string; customerName: string; amount: number; taxAdjustment: number; status: string; issuedByName?: string; issuedAt: string }[]>('/wholesale/credit-notes'),

  reports: {
    sales: (from: string, to?: string) => get<Record<string, number | string>>(`/reports/wholesale/sales?from=${from}${to ? `&to=${to}` : ''}`),
    customerSales: (from: string, to?: string) => get<{ code: string; business_name: string; invoices: number; sales_value: number; outstanding: number }[]>(`/reports/wholesale/customers?from=${from}${to ? `&to=${to}` : ''}`),
    productSales: (from: string, to?: string) => get<{ sku: string; product_name: string; qty_invoiced: number; sales_value: number; category_name?: string }[]>(`/reports/wholesale/products?from=${from}${to ? `&to=${to}` : ''}`),
    salespersons: (from: string, to?: string) => get<{ salesperson: string; orders: number; order_value: number; quotations_converted: number; quotations_open: number; customers_assigned: number }[]>(`/reports/wholesale/salespersons?from=${from}${to ? `&to=${to}` : ''}`),
    aging: () => get<{ code: string; business_name: string; invoice_no: string; due_date: string; outstanding: number; bucket: string }[]>('/reports/receivables/aging'),
    creditExposure: () => get<{ code: string; business_name: string; credit_limit: string; credit_status: string; invoice_outstanding: number; committed_orders: number; total_exposure: number; available_credit: number }[]>('/reports/receivables/credit-exposure'),
    collections: (from: string, to?: string) => get<{ code: string; business_name: string; method: string; status: string; receipts: number; amount: number }[]>(`/reports/receivables/collections?from=${from}${to ? `&to=${to}` : ''}`),
    fulfillment: () => get<{ order_no: string; business_name: string; status: string; grand_total: string; ordered_qty: number; fulfilled_qty: number; invoiced_qty: number }[]>('/reports/wholesale/fulfillment'),
  },
};
