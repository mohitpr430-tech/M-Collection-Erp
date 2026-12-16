// Phase 6 — Integrations API layer
import { get, post, put } from './client';

export interface PageResponse<T> { content: T[]; totalElements: number; page: number; size: number; totalPages: number }
export interface ChannelView { id: string; code: string; name: string; channelType: string; baseUrl?: string; externalStoreId?: string; authMethod: string; connectionStatus: string; syncConfig: Record<string, unknown>; lastSyncOkAt?: string; lastSyncFailAt?: string; notes?: string; version: number }
export interface MappingView { id: string; channelId: string; externalSku: string; variantId: string; sku?: string; productName?: string; sizeValue?: string; colorName?: string; status: string }
export interface ExternalOrderView { id: string; channelCode?: string; externalOrderId: string; externalOrderNo?: string; status: string; externalStatus?: string; customerName?: string; totalAmount: number; externalPaymentStatus?: string; fulfillmentStatus: string; reviewStatus: string; syncError?: string; importedAt: string; items: { id: string; externalSku: string; mappingStatus: string; sku?: string; productName?: string; qty: number; unitPrice: number; lineTotal: number }[] }
export interface JobView { id: string; channelCode?: string; jobType: string; status: string; attempts: number; maxAttempts: number; nextRunAt: string; lastRunAt?: string; lastError?: string }
export interface WebhookEventView { id: string; channelCode?: string; eventId: string; eventType: string; signatureValid: boolean; status: string; processAttempts: number; lastError?: string; receivedAt: string }
export interface ErrorView { id: string; category: string; message: string; resolutionStatus: string; retryCount: number; operatorNotes?: string; createdAt: string }

export const integrationsApi = {
  dashboard: () => get<Record<string, Record<string, number>>>('/integrations/dashboard'),
  channels: (f: { status?: string; page?: number }) => {
    const p = new URLSearchParams(); if (f.status) p.set('status', f.status); p.set('page', String(f.page ?? 0)); p.set('size', '20');
    return get<PageResponse<ChannelView>>(`/integrations/channels?${p}`);
  },
  createChannel: (b: unknown) => post<ChannelView>('/integrations/channels', b),
  setCredential: (id: string, b: { kind: string; secret: string }) => post(`/integrations/channels/${id}/credentials`, b),
  testChannel: (id: string) => post<{ status: string; message: string }>(`/integrations/channels/${id}/test`, null),
  disconnect: (id: string) => post<ChannelView>(`/integrations/channels/${id}/disconnect`, null),
  mappings: (id: string) => get<MappingView[]>(`/integrations/channels/${id}/products`),
  mapVariant: (id: string, b: unknown) => post<MappingView>(`/integrations/channels/${id}/products/map`, b),
  available: (id: string, variantId: string) => get<{ channelAvailable: number }>(`/integrations/channels/${id}/inventory/available?variantId=${variantId}`),
  setAllocation: (id: string, b: unknown) => post(`/integrations/channels/${id}/inventory`, b),
  syncInventory: (id: string) => post<{ sent: number; skipped: number; failed: number }>(`/integrations/channels/${id}/inventory/sync`, null),
  orders: (f: { status?: string; page?: number }) => {
    const p = new URLSearchParams(); if (f.status) p.set('status', f.status); p.set('page', String(f.page ?? 0)); p.set('size', '20');
    return get<PageResponse<ExternalOrderView>>(`/integrations/orders?${p}`);
  },
  order: (id: string) => get<ExternalOrderView>(`/integrations/orders/${id}`),
  cancelOrder: (id: string, reason: string) => post(`/integrations/orders/${id}/cancel`, { reason }),
  jobs: (f: { page?: number }) => { const p = new URLSearchParams(); p.set('page', String(f.page ?? 0)); p.set('size', '25'); return get<PageResponse<JobView>>(`/integrations/jobs?${p}`); },
  runJob: (id: string) => post<JobView>(`/integrations/jobs/${id}/run`, null),
  retryJob: (id: string) => post<JobView>(`/integrations/jobs/${id}/retry`, null),
  createJob: (channelId: string, jobType: string) => post<{ jobId: string }>(`/integrations/jobs?channelId=${channelId}`, { jobType }),
  webhookEvents: (f: { page?: number }) => { const p = new URLSearchParams(); p.set('page', String(f.page ?? 0)); p.set('size', '25'); return get<PageResponse<WebhookEventView>>(`/integrations/errors?${p}`); },
  errors: (f: { page?: number }) => { const p = new URLSearchParams(); p.set('page', String(f.page ?? 0)); p.set('size', '25'); return get<PageResponse<ErrorView>>(`/integrations/errors?${p}`); },
  resolveError: (id: string, b: { resolutionStatus: string; operatorNotes?: string }) => post<ErrorView>(`/integrations/errors/${id}/resolve`, b),
};
