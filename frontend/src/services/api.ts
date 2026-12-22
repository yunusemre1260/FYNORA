import axios, { AxiosError, type AxiosRequestConfig } from 'axios';
import type { ApiResponse, ErrorResponse } from '../types/api';

const STORAGE_KEY = 'fynora_session';
export interface StoredSession { accessToken: string; expiresAt: number; user: { id: number; fullName: string; email: string; role: 'USER' | 'SUPER_ADMIN'; institutionManager?: boolean }; }

export function getStoredSession(): StoredSession | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const session = JSON.parse(raw) as StoredSession;
    if (!session.accessToken || session.expiresAt <= Date.now()) {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return session;
  } catch { return null; }
}
export function storeSession(session: StoredSession) { sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session)); }
export function clearSession() { sessionStorage.removeItem(STORAGE_KEY); }

export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api',
  headers: { 'Content-Type': 'application/json' },
  timeout: 20000,
});

api.interceptors.request.use((config) => {
  const session = getStoredSession();
  if (session) config.headers.Authorization = `Bearer ${session.accessToken}`;
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error: AxiosError<ErrorResponse>) => {
    if (error.response?.status === 401 && !error.config?.url?.includes('/auth/')) {
      clearSession();
      window.dispatchEvent(new Event('fynora:unauthorized'));
    }
    return Promise.reject(error);
  },
);

export function errorMessage(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const data = (error as AxiosError<ErrorResponse>).response?.data;
    if (data?.fieldErrors && Object.keys(data.fieldErrors).length > 0) {
      return Object.values(data.fieldErrors).join(' ');
    }
    if (data?.message) return data.message;
    if (!error.response) return 'Sunucuya ulaşılamadı. Bağlantınızı ve backend adresini kontrol edin.';
  }
  if (error instanceof Error) return error.message;
  return 'Beklenmeyen bir hata oluştu.';
}

export async function unwrap<T>(promise: Promise<{ data: ApiResponse<T> }>): Promise<T> {
  const response = await promise;
  return response.data.data;
}

export function buildParams(values: Record<string, unknown>): Record<string, string | number | boolean> {
  const params: Record<string, string | number | boolean> = {};
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== null && value !== '') params[key] = value as string | number | boolean;
  }
  return params;
}

export const get = <T>(url: string, config?: AxiosRequestConfig) => unwrap<T>(api.get<ApiResponse<T>>(url, config));
export const post = <T>(url: string, body?: unknown, config?: AxiosRequestConfig) => unwrap<T>(api.post<ApiResponse<T>>(url, body, config));
export const put = <T>(url: string, body?: unknown) => unwrap<T>(api.put<ApiResponse<T>>(url, body));
export const patch = <T>(url: string, body?: unknown) => unwrap<T>(api.patch<ApiResponse<T>>(url, body));
export const del = <T>(url: string) => unwrap<T>(api.delete<ApiResponse<T>>(url));
