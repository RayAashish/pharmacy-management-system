import { PaperSize } from '../types';

export type PlatformTarget = 'web' | 'macos' | 'windows' | 'linux' | 'android' | 'ios';
export type PlatformFormFactor = 'web' | 'desktop' | 'mobile';

export interface PlatformDescriptor {
  readonly target: PlatformTarget;
  readonly formFactor: PlatformFormFactor;
  readonly isNativeRuntime: boolean;
  readonly supportsDirectThermal: boolean;
  readonly storageNamespace: string;
}

export interface StorageAdapter {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
  getSessionItem(key: string): string | null;
  setSessionItem(key: string, value: string): void;
  removeSessionItem(key: string): void;
  getJson<T>(key: string): T | null;
  setJson<T>(key: string, value: T): void;
}

export interface PrintOptions {
  paperSize: PaperSize;
  documentTitle?: string;
}

export interface PrinterAdapter {
  printActiveReceipt(options: PrintOptions): Promise<void>;
  supportsDirectThermal(): boolean;
}

export interface FileExportAdapter {
  saveBlob(blob: Blob, filename: string): Promise<void>;
}

export interface NetworkBaseUrlResolver {
  resolveBaseUrl(): string;
}

export interface ApiClient {
  get<T>(path: string): Promise<T>;
  post<T>(path: string, body?: unknown): Promise<T>;
  postMultipart<T>(path: string, formData: FormData): Promise<T>;
  put<T>(path: string, body?: unknown): Promise<T>;
  patch<T>(path: string, body?: unknown): Promise<T>;
  delete<T = void>(path: string, body?: unknown): Promise<T>;
  downloadBlob(path: string, fallbackFilename: string): Promise<void>;
  resolveUrl(path: string): string;
}

export interface PlatformRuntime {
  readonly descriptor: PlatformDescriptor;
  readonly storage: StorageAdapter;
  readonly printer: PrinterAdapter;
  readonly fileExport: FileExportAdapter;
  readonly networkResolver: NetworkBaseUrlResolver;
}

export const STORAGE_KEYS = {
  AUTH_TOKEN: 'auth_token',
  AUTH_USER: 'auth_user',
  TERMINAL_CODE: 'terminal_code',
  TERMINAL_ID: 'terminal_id',
  STORE_SETTINGS: 'store_settings',
  BOUND_WORKSPACE: 'pharmaflow_bound_workspace',
  API_BASE_URL: 'api_base_url',
  PENDING_PEER_SYNC_URL: 'pending_peer_sync_url',
  LAST_LAN_PEER_URL: 'last_lan_peer_url',
} as const;
