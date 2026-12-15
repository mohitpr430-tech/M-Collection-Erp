// Phase 3 — procurement API layer (suppliers, requisitions, POs, GRNs,
// landed cost, returns, credit notes, payable, costing).
import { get, post, put, apiFetch } from './client';

export interface PageResponse<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }

// ---------------------------------------------------------------- suppliers

export interface SupplierView {
  id: string; code: string; name: string; supplierType: string; origin: string;
  contactPerson?: string; mobile?: string; whatsapp?: string; email?: string;
  addressLine?: string; city?: string; state?: string; country: string;
  gstin?: string; pan?: string; paymentTerms?: string;
  creditLimit: number; openingBalance: number; notes?: string;
  status: string; archivedAt?: string; version: number;
  contacts: { id: string; name: string; designation?: string; mobile?: string; whatsapp?: string; email?: string; primary: boolean }[];
  addresses: { id: string; label: string; addressLine: string; city?: string; state?: string; country: string; pincode?: string; defaultAddress: boolean }[];
}

export interface OutstandingView {
  supplierId: string; supplierCode: string; supplierName: string;
  openingBalance: number; balanceLedgerTotal: number; outstanding: number;
  openInvoiceTotal: number;
  openInvoices: { invoice_no: string; invoice_amount: number; remaining: number; status: string }[];
}

export const suppliersApi = {
  list: (f: { q?: string; type?: string; origin?: string; status?: string; country?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.q) p.set('q', f.q);
    if (f.type) p.set('type', f.type);
    if (f.origin) p.set('origin', f.origin);
    if (f.status) p.set('status', f.status);
    if (f.country) p.set('country', f.country);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 12));
    return get<PageResponse<SupplierView>>(`/suppliers?${p}`);
  },
  get: (id: string) => get<SupplierView>(`/suppliers/${id}`),
  create: (body: unknown) => post<SupplierView>('/suppliers', body),
  update: (id: string, v: number, body: unknown) => put<SupplierView>(`/suppliers/${id}?v=${v}`, body),
  block: (id: string, reason?: string) => post<SupplierView>(`/suppliers/${id}/block`, { reason }),
  unblock: (id: string) => post<SupplierView>(`/suppliers/${id}/unblock`, null),
  archive: (id: string) => post<SupplierView>(`/suppliers/${id}/archive`, null),
  history: (id: string, page = 0, size = 20) =>
    get<{ content: { docType: string; docNo: string; status: string; docDate: string; amount: number; docId: string }[]; totalElements: number; page: number; size: number }>(
      `/suppliers/${id}/history?page=${page}&size=${size}`),
  outstanding: (id: string) => get<OutstandingView>(`/suppliers/${id}/outstanding`),
  uploadDocument: (id: string, file: File, docType: string) => {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('docType', docType);
    return apiFetch<{ id: string }>(`/suppliers/${id}/documents`, { method: 'POST', body: fd });
  },
  documents: (id: string) => get<{ id: string; docType: string; fileName: string; mimeType: string; sizeBytes: number }[]>(`/suppliers/${id}/documents`),
};

// ---------------------------------------------------- purchase requisitions

export interface RequisitionView {
  id: string; requisitionNo: string; status: string; priority: string;
  requestedByName: string; expectedDate?: string; notes?: string;
  submittedAt?: string; approvedAt?: string; rejectionReason?: string;
  convertedPoId?: string; convertedPoNumber?: string; version: number;
  lines: { id: string; variantId: string; sku: string; productName: string; sizeValue?: string;
           requestedQty: number; preferredSupplierId?: string; preferredSupplierName?: string;
           expectedUnitPrice?: number; lineNotes?: string }[];
}

export const requisitionsApi = {
  list: (f: { status?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<RequisitionView>>(`/purchase-requisitions?${p}`);
  },
  get: (id: string) => get<RequisitionView>(`/purchase-requisitions/${id}`),
  create: (body: unknown) => post<RequisitionView>('/purchase-requisitions', body),
  submit: (id: string) => post<RequisitionView>(`/purchase-requisitions/${id}/submit`, null),
  approve: (id: string) => post<RequisitionView>(`/purchase-requisitions/${id}/approve`, null),
  reject: (id: string, reason: string) => post<RequisitionView>(`/purchase-requisitions/${id}/reject`, { reason }),
  cancel: (id: string, reason?: string) => post<RequisitionView>(`/purchase-requisitions/${id}/cancel`, { reason }),
  convert: (id: string, warehouseId: string) =>
    post<unknown>(`/purchase-orders/from-requisition/${id}`, { warehouseId }),
};

// ---------------------------------------------------------- purchase orders

export interface PoView {
  id: string; poNumber: string; supplierId: string; supplierCode?: string; supplierName: string;
  warehouseId: string; warehouseCode?: string; status: string; orderDate: string;
  expectedDelivery?: string; supplierRefNo?: string; origin?: string; currency: string;
  paymentTerms?: string; deliveryTerms?: string; notes?: string;
  subtotal: number; discountTotal: number; taxTotal: number; grandTotal: number;
  totalOrderedQty: number; totalReceivedQty: number; version: number;
  lines: { id: string; lineNo: number; variantId: string; sku: string; article?: string;
           sizeValue?: string; origin?: string; packaging: string; unit: string;
           orderedQty: number; receivedQty: number; remainingQty: number; unitPrice: number;
           discountPercent: number; taxRatePercent: number; lineTotal: number }[];
  approvals: { id: string; action: string; comment?: string; actorName?: string; actedAt: string }[];
}

export const purchaseOrdersApi = {
  list: (f: { status?: string; supplierId?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.supplierId) p.set('supplierId', f.supplierId);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<{ id: string; poNumber: string; supplierName: string; status: string; orderDate: string; expectedDelivery?: string; grandTotal: number; totalOrderedQty: number; totalReceivedQty: number; origin?: string }>>(`/purchase-orders?${p}`);
  },
  get: (id: string) => get<PoView>(`/purchase-orders/${id}`),
  create: (body: unknown) => post<PoView>('/purchase-orders', body),
  update: (id: string, v: number, body: unknown) => put<PoView>(`/purchase-orders/${id}?v=${v}`, body),
  replaceLines: (id: string, v: number, lines: unknown[]) => put<PoView>(`/purchase-orders/${id}/lines?v=${v}`, lines),
  submit: (id: string) => post<PoView>(`/purchase-orders/${id}/submit`, null),
  approve: (id: string) => post<PoView>(`/purchase-orders/${id}/approve`, null),
  reject: (id: string, reason: string) => post<PoView>(`/purchase-orders/${id}/reject`, { reason }),
  send: (id: string, supplierRefNo?: string) => post<PoView>(`/purchase-orders/${id}/send`, { supplierRefNo }),
  hold: (id: string, reason: string) => post<PoView>(`/purchase-orders/${id}/hold`, { reason }),
  resume: (id: string) => post<PoView>(`/purchase-orders/${id}/resume`, null),
  cancel: (id: string, reason: string) => post<PoView>(`/purchase-orders/${id}/cancel`, { reason }),
  close: (id: string) => post<PoView>(`/purchase-orders/${id}/close`, null),
};

// --------------------------------------------------------------- GRN

export interface ScaffoldView {
  poId: string; poNumber: string; supplierId: string; supplierName: string;
  warehouseId: string; warehouseCode: string; poStatus: string;
  lines: { poLineId: string; variantId: string; sku: string; productName: string;
           sizeValue?: string; unit: string; origin?: string; orderedQty: number;
           alreadyReceivedQty: number; remainingQty: number; unitPriceNet: number }[];
}

export interface GrnView {
  id: string; grnNumber: string; poId: string; poNumber: string;
  supplierId: string; supplierCode?: string; supplierName: string;
  warehouseId: string; warehouseCode?: string; status: string; receiptDate: string;
  receivedByName?: string; supplierChallanNo?: string; transportRef?: string; notes?: string;
  postedAt?: string; version: number; totalReceivedQty: number; totalAcceptedQty: number;
  lines: { id: string; poLineId: string; variantId: string; sku: string; productName: string;
           shelfLocationId: string; shelfCode?: string; orderedQty: number; receivedQty: number;
           acceptedQty: number; damagedQty: number; rejectedQty: number;
           quarantineLocationId?: string; quarantineCode?: string; notes?: string }[];
  inspections: { id: string; grnLineId: string; inspectedByName?: string; inspectedAt: string;
                 acceptedQty: number; damagedQty: number; rejectedQty: number;
                 quarantineLocationId?: string; notes?: string }[];
}

export const grnApi = {
  scaffold: (poId: string) => get<ScaffoldView>(`/goods-receipts/next?poId=${poId}`),
  list: (f: { status?: string; supplierId?: string; poId?: string; q?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.supplierId) p.set('supplierId', f.supplierId);
    if (f.poId) p.set('poId', f.poId);
    if (f.q) p.set('q', f.q);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<{ id: string; grnNumber: string; poNumber: string; supplierName: string; status: string; receiptDate: string; totalReceivedQty: number; transportRef?: string }>>(`/goods-receipts?${p}`);
  },
  create: (body: unknown) => post<GrnView>('/goods-receipts', body),
  get: (id: string) => get<GrnView>(`/goods-receipts/${id}`),
  inspect: (id: string, body: unknown) => post<GrnView>(`/goods-receipts/${id}/inspect`, body),
  post: (id: string, idempotencyKey: string) =>
    post<GrnView>(`/goods-receipts/${id}/post`, null, { 'Idempotency-Key': idempotencyKey }),
};

// ----------------------------------------------------------- landed cost

export interface ChargeView {
  id: string; chargeNo: string; poId: string; poNumber: string; chargeType: string;
  amount: number; currency: string; chargeDate: string; invoiceRef?: string;
  status: string; allocationMethod?: string; notes?: string; version: number;
  allocations: { id: string; grnLineId: string; variantId: string; sku?: string;
                 allocatedAmount: number; method: string; manual: boolean; overrideReason?: string }[];
}

export const landedCostApi = {
  list: (f: { status?: string; poId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.poId) p.set('poId', f.poId);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<{ id: string; chargeNo: string; poNumber: string; chargeType: string; amount: number; status: string; allocationMethod?: string; chargeDate: string }>>(`/landed-costs?${p}`);
  },
  create: (body: unknown) => post<ChargeView>('/landed-costs', body),
  get: (id: string) => get<ChargeView>(`/landed-costs/${id}`),
  allocate: (id: string, body: unknown) => post<ChargeView>(`/landed-costs/${id}/allocate`, body),
  post: (id: string, idempotencyKey: string) =>
    post<ChargeView>(`/landed-costs/${id}/post`, null, { 'Idempotency-Key': idempotencyKey }),
};

// ------------------------------------------------------------- returns

export interface ReturnView {
  id: string; returnNo: string; supplierId: string; supplierCode?: string; supplierName: string;
  grnId: string; grnNumber: string; status: string; reasonCode: string; reasonNote?: string;
  totalQty: number; totalValue: number; postedAt?: string; version: number;
  lines: { id: string; grnLineId: string; variantId: string; sku: string;
           shelfLocationId: string; shelfCode?: string; qty: number; unitCost: number; reasonCode?: string }[];
}

export const returnsApi = {
  list: (f: { status?: string; supplierId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.supplierId) p.set('supplierId', f.supplierId);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<{ id: string; returnNo: string; supplierName: string; grnNumber: string; status: string; reasonCode: string; totalQty: number; totalValue: number }>>(`/purchase-returns?${p}`);
  },
  create: (body: unknown) => post<ReturnView>('/purchase-returns', body),
  get: (id: string) => get<ReturnView>(`/purchase-returns/${id}`),
  approve: (id: string) => post<ReturnView>(`/purchase-returns/${id}/approve`, null),
  post: (id: string, idempotencyKey: string) =>
    post<ReturnView>(`/purchase-returns/${id}/post`, null, { 'Idempotency-Key': idempotencyKey }),
};

export interface CreditNoteView {
  id: string; creditNoteNo: string; supplierId: string; supplierName: string;
  returnId?: string; returnNo?: string; amount: number; status: string; issueDate: string; notes?: string;
}

export const creditNotesApi = {
  list: (f: { status?: string; supplierId?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.supplierId) p.set('supplierId', f.supplierId);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<CreditNoteView>>(`/supplier-credit-notes?${p}`);
  },
};

// ------------------------------------------------------------- payable

export interface InvoiceRefView {
  id: string; supplierId: string; supplierName: string; invoiceNo: string;
  invoiceDate: string; dueDate: string; poId: string; poNumber: string;
  invoiceAmount: number; advanceAmount: number; creditNoteAmount: number;
  paidAmount: number; remaining: number; paymentTerms: string; status: string;
  notes: string; version: number;
}

export const payableApi = {
  list: (f: { supplierId?: string; status?: string; page?: number; size?: number }) => {
    const p = new URLSearchParams();
    if (f.supplierId) p.set('supplierId', f.supplierId);
    if (f.status) p.set('status', f.status);
    p.set('page', String(f.page ?? 0));
    p.set('size', String(f.size ?? 20));
    return get<PageResponse<InvoiceRefView>>(`/supplier-invoices?${p}`);
  },
  create: (body: unknown) => post<InvoiceRefView>('/supplier-invoices', body),
  get: (id: string) => get<InvoiceRefView>(`/supplier-invoices/${id}`),
  void: (id: string, reason?: string) => post<InvoiceRefView>(`/supplier-invoices/${id}/void`, { reason }),
  transactions: (supplierId: string, limit = 100) =>
    get<{ id: string; txn_type: string; amount: number; reference_type: string; txn_date: string; notes: string }[]>(
      `/supplier-invoices/supplier/${supplierId}/transactions?limit=${limit}`),
};

// ------------------------------------------------------------- costing

export interface VariantCostView {
  variantId: string; qtyOnHand: number; avgCost: number; totalValue: number; updatedAt?: string;
  originSplit: { origin: string; qty_received: number; qty_returned: number; updated_at: string }[];
  layers: { id: string; grn_id: string; unit_cost: number; qty: number; qty_remaining: number; status: string; received_at: string }[];
}

export const costingApi = {
  variant: (variantId: string) => get<VariantCostView>(`/costing/variants/${variantId}`),
  history: (variantId: string, page = 0, size = 20) =>
    get<PageResponse<{ id: string; eventType: string; eventNo?: string; qtyBefore: number; qtyAfter: number;
                       costBefore: number; costAfter: number; valueBefore: number; valueAfter: number;
                       valueDelta: number; occurredAt: string }>>(
      `/costing/variants/${variantId}/history?page=${page}&size=${size}`),
  valuation: () => get<{ summary: { total_value: number; variants_with_stock: number; currency: string };
                        rows: { variant_id: string; product_name: string; sku: string; qty_on_hand: number; avg_cost: number; total_value: number }[] }>(
    '/costing/valuation'),
};

// shared lookups for procurement forms
export const procurementLookups = {
  warehouses: () => get<{ id: string; code: string; name: string }[]>('/warehouses'),
  locations: (warehouseId: string) =>
    get<{ id: string; code: string; name: string; locationType: string; status: string }[]>(
      `/warehouses/${warehouseId}/locations`),
  barcodeLookup: (code: string) =>
    get<{ variantId: string; sku: string; productName: string; sizeValue?: string }>(`/barcode/lookup/${encodeURIComponent(code)}`),
};
