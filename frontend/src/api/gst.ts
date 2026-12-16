// Phase 8 — GST API layer
import { get, post, put } from './client';

export interface ProfileView { id: string; legalName?: string; tradeName?: string; pan?: string; state?: string; stateCode?: string; returnFrequency: string; compositionScheme: boolean; einvoiceApplicable: boolean; ewaybillApplicable: boolean; b2cLargeThreshold: number }
export interface RegistrationView { id: string; gstin: string; legalName?: string; registrationType: string; state?: string; stateCode?: string; verificationStatus: string; active: boolean }
export interface HsnView { id: string; code: string; description: string; category?: string; verificationStatus: string; active: boolean }
export interface RateView { id: string; name: string; taxCategory: string; cgstPct: number; sgstPct: number; igstPct: number; cessPct: number; supplyType: string; taxTreatment: string; effectiveFrom: string; effectiveUntil?: string; sourceReference?: string; status: string }
export interface PurchaseView { id: string; supplierGstin?: string; supplierInvoiceNo: string; supplierInvoiceDate: string; taxableValue: number; cgst: number; sgst: number; igst: number; itcEligibility: string; reconStatus: string; returnPeriod: string }
export interface IssueView { id: string; severity: string; issueType: string; description: string; suggestedResolution?: string; status: string; period?: string; sourceRef?: string }
export interface ReturnPeriodView { id: string; returnType: string; period: string; status: string; preparedAt?: string; filedAt?: string; filingConfirmationRef?: string }

export const gstApi = {
  configuration: () => get<{ profile: ProfileView; registrations: RegistrationView[]; accountMappings: { mappingKey: string; accountCode: string }[] }>('/gst/configuration'),
  updateProfile: (b: unknown) => put<ProfileView>('/gst/configuration', b),
  addRegistration: (b: unknown) => post<RegistrationView>('/gst/registrations', b),
  setVerification: (id: string, b: { status: string; note: string }) => post<RegistrationView>(`/gst/registrations/${id}/verification`, b),
  upsertMapping: (b: { mappingKey: string; accountCode: string }) => post('/gst/account-mappings', b),
  hsn: (q?: string) => get<HsnView[]>(`/gst/hsn${q ? '?q=' + encodeURIComponent(q) : ''}`),
  createHsn: (b: unknown) => post('/gst/hsn', b),
  bulkHsn: (rows: unknown[]) => post<{ imported: number; submitted: number }>('/gst/hsn/bulk', rows),
  classify: (b: unknown) => post('/gst/product-tax-class', b),
  missingHsn: () => get<{ id: string; code: string; name: string }[]>('/gst/reports/missing-hsn'),
  rates: () => get<RateView[]>('/gst/rates'),
  createRate: (b: unknown) => post<RateView>('/gst/rates', b),
  submitRate: (id: string) => post<RateView>(`/gst/rates/${id}/submit`, null),
  approveRate: (id: string) => post<RateView>(`/gst/rates/${id}/approve`, null),
  disableRate: (id: string, reason: string) => post<RateView>(`/gst/rates/${id}/disable`, { reason }),
  dashboard: (from: string, to: string) => get<Record<string, unknown>>(`/gst/dashboard?from=${from}&to=${to}`),
  salesRegister: (from: string, to: string) => get<Record<string, unknown>[]>(`/gst/sales-register?from=${from}&to=${to}`),
  purchaseRegister: (period: string) => get<PurchaseView[]>(`/gst/purchase-register?period=${period}`),
  creditNoteRegister: (period: string) => get<Record<string, unknown>[]>(`/gst/credit-note-register?period=${period}`),
  returns: () => get<ReturnPeriodView[]>('/gst/returns'),
  prepare: (returnType: string, period: string) => post<Record<string, unknown>>('/gst/returns/prepare', { returnType, period }),
  returnView: (id: string) => get<Record<string, unknown>>(`/gst/returns/${id}`),
  approveReturn: (id: string) => post<ReturnPeriodView>(`/gst/returns/${id}/approve`, null),
  exportReturn: (id: string) => post<Record<string, unknown>>(`/gst/returns/${id}/export`, null),
  fileConfirmation: (id: string, b: { confirmationRef: string; withError: boolean }) => post<ReturnPeriodView>(`/gst/returns/${id}/file-confirmation`, b),
  import2b: (b: { period: string; fileName: string; rows: unknown[] }) => post<{ rowsSaved: number }>('/gst/2b/import', b),
  reconciliation: (period: string) => get<{ match_status: string; rows: number; tax_diff: number }[]>(`/gst/2b/reconciliation?period=${period}`),
  resolveRecon: (id: string, note: string) => post(`/gst/2b/reconciliation/${id}/resolve`, { note }),
  scan: (period: string) => post<{ issuesCreated: number }>('/gst/compliance/scan', { period }),
  issues: (status?: string) => get<IssueView[]>(`/gst/compliance-issues${status ? '?status=' + status : ''}`),
  resolveIssue: (id: string, b: { status: string; note: string }) => post<IssueView>(`/gst/compliance-issues/${id}/resolve`, b),
  einvoiceGenerate: (snapshotId: string) => post<{ status: string; message: string }>(`/gst/einvoice/${snapshotId}/generate`, null),
  einvoiceRegister: () => get<Record<string, unknown>[]>('/gst/einvoice-register'),
  ewayGenerate: (b: unknown) => post<{ id: string; status: string; message: string }>('/gst/ewaybill/generate', b),
  ewayRegister: () => get<Record<string, unknown>[]>('/gst/ewaybill-register'),
};
