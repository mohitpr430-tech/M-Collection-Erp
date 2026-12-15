/**
 * API client: bearer-session auth, correlation IDs, typed error handling.
 * The session token lives in sessionStorage (cleared on tab close); the
 * backend enforces real authorization — the client only controls UX.
 */
const API_BASE = '/api/v1';

const TOKEN_KEY = 'mc.session.token';

export function getToken(): string | null {
  return sessionStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string | null): void {
  if (token) sessionStorage.setItem(TOKEN_KEY, token);
  else sessionStorage.removeItem(TOKEN_KEY);
}

export class ApiError extends Error {
  status: number;
  code: string;
  fieldIssues: { field: string; message: string }[];

  constructor(status: number, code: string, message: string, fieldIssues: { field: string; message: string }[] = []) {
    super(message);
    this.status = status;
    this.code = code;
    this.fieldIssues = fieldIssues;
  }
}

function correlationId(): string {
  return Math.random().toString(36).slice(2, 14);
}

export async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (!headers.has('Content-Type') && init.body && !(init.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json');
  }
  const token = getToken();
  if (token) headers.set('Authorization', `Bearer ${token}`);
  headers.set('X-Correlation-Id', correlationId());

  const res = await fetch(`${API_BASE}${path}`, { ...init, headers });

  if (!res.ok) {
    let status = res.status;
    let code = 'HTTP_ERROR';
    let message = res.statusText;
    let issues: { field: string; message: string }[] = [];
    try {
      const body = await res.json();
      status = body.status ?? status;
      code = body.code ?? code;
      message = body.message ?? message;
      issues = body.fieldIssues ?? [];
    } catch {
      /* non-JSON error (proxy/network) */
    }
    throw new ApiError(status, code, message, issues);
  }
  if (res.status === 204) return undefined as T;
  const ct = res.headers.get('content-type') ?? '';
  if (ct.includes('application/json')) return (await res.json()) as T;
  return (await res.blob()) as unknown as T;
}

export function get<T>(path: string): Promise<T> {
  return apiFetch<T>(path);
}

/** Extra headers (e.g. Idempotency-Key) ride along on mutating calls. */
export function post<T>(path: string, body?: unknown, extraHeaders?: Record<string, string>): Promise<T> {
  return apiFetch<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body), headers: extraHeaders });
}

export function put<T>(path: string, body?: unknown, extraHeaders?: Record<string, string>): Promise<T> {
  return apiFetch<T>(path, { method: 'PUT', body: body === undefined ? undefined : JSON.stringify(body), headers: extraHeaders });
}

export function del<T>(path: string): Promise<T> {
  return apiFetch<T>(path, { method: 'DELETE' });
}

export async function download(path: string): Promise<Blob> {
  return apiFetch<Blob>(path);
}

/** Load an authenticated image (bearer-protected) as an object URL for <img src>. */
export async function authedImageUrl(path: string): Promise<string> {
  const blob = await apiFetch<Blob>(path);
  return URL.createObjectURL(blob);
}
