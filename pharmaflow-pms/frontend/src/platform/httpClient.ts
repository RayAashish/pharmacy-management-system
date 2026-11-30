import {
  ApiClient,
  FileExportAdapter,
  NetworkBaseUrlResolver,
  STORAGE_KEYS,
  StorageAdapter,
} from './contracts';

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors?: Record<string, string>;

  constructor(
    status: number,
    code: string,
    message: string,
    fieldErrors?: Record<string, string>
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }
}

export class HttpApiClient implements ApiClient {
  private readonly urlResolver: NetworkBaseUrlResolver;
  private readonly storage: StorageAdapter;
  private readonly fileExport: FileExportAdapter;
  private unauthorizedHandler?: () => void;

  constructor(
    urlResolver: NetworkBaseUrlResolver,
    storage: StorageAdapter,
    fileExport: FileExportAdapter
  ) {
    this.urlResolver = urlResolver;
    this.storage = storage;
    this.fileExport = fileExport;
  }

  setUnauthorizedHandler(handler?: () => void): void {
    this.unauthorizedHandler = handler;
  }

  private notifyIfSessionExpired(path: string, status: number): void {
    if (status !== 401 || !this.unauthorizedHandler) {
      return;
    }
    const isAuthChallengeEndpoint =
      path.startsWith('/api/v1/auth/login') ||
      path.startsWith('/api/v1/auth/verify-credentials') ||
      path.startsWith('/api/v1/auth/change-my-credentials') ||
      path.startsWith('/api/v1/auth/forgot-password');
    if (!isAuthChallengeEndpoint && this.storage.getItem(STORAGE_KEYS.AUTH_TOKEN)) {
      this.unauthorizedHandler();
    }
  }

  private buildHeaders(includeJsonContentType: boolean): HeadersInit {
    const headers: Record<string, string> = {};
    if (includeJsonContentType) {
      headers['Content-Type'] = 'application/json';
    }
    const token = this.storage.getItem(STORAGE_KEYS.AUTH_TOKEN);
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const terminal =
      this.storage.getSessionItem(STORAGE_KEYS.TERMINAL_CODE) ??
      this.storage.getItem(STORAGE_KEYS.TERMINAL_CODE);
    if (terminal) {
      headers['X-Terminal-Code'] = terminal;
    }
    const terminalId = this.storage.getSessionItem(STORAGE_KEYS.TERMINAL_ID);
    if (terminalId) {
      headers['X-Terminal-Id'] = terminalId;
    }
    return headers;
  }

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    const base = this.urlResolver.resolveBaseUrl();
    const hasBody = body !== undefined;
    const response = await fetch(`${base}${path}`, {
      method,
      headers: this.buildHeaders(hasBody),
      body: hasBody ? JSON.stringify(body) : undefined,
    });

    if (response.status === 204) {
      return undefined as T;
    }

    const text = await response.text();
    let parsed: unknown = null;
    if (text) {
      try {
        parsed = JSON.parse(text);
      } catch {
        parsed = text;
      }
    }

    if (!response.ok) {
      this.notifyIfSessionExpired(path, response.status);
      const errObj = (typeof parsed === 'object' && parsed !== null ? parsed : {}) as {
        code?: string;
        message?: string;
        fieldErrors?: Record<string, string>;
      };
      throw new ApiError(
        response.status,
        errObj.code ?? `HTTP_${response.status}`,
        errObj.message ?? `Request failed (${response.status})`,
        errObj.fieldErrors
      );
    }

    return parsed as T;
  }

  resolveUrl(path: string): string {
    if (!path) return '';
    if (path.startsWith('http://') || path.startsWith('https://') || path.startsWith('data:')) {
      return path;
    }
    if (path.startsWith('/api/')) {
      const base = this.urlResolver.resolveBaseUrl();
      return `${base}${path}`;
    }
    return path;
  }

  get<T>(path: string): Promise<T> {
    return this.request<T>('GET', path);
  }

  post<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>('POST', path, body);
  }

  async postMultipart<T>(path: string, formData: FormData): Promise<T> {
    const base = this.urlResolver.resolveBaseUrl();
    const response = await fetch(`${base}${path}`, {
      method: 'POST',
      headers: this.buildHeaders(false),
      body: formData,
    });
    const text = await response.text();
    let parsed: unknown = null;
    if (text) {
      try {
        parsed = JSON.parse(text);
      } catch {
        parsed = text;
      }
    }
    if (!response.ok) {
      this.notifyIfSessionExpired(path, response.status);
      const errObj = (typeof parsed === 'object' && parsed !== null ? parsed : {}) as {
        code?: string;
        message?: string;
        fieldErrors?: Record<string, string>;
      };
      throw new ApiError(
        response.status,
        errObj.code ?? `HTTP_${response.status}`,
        errObj.message ?? `Upload failed (${response.status})`,
        errObj.fieldErrors
      );
    }
    return parsed as T;
  }

  put<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>('PUT', path, body);
  }

  patch<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>('PATCH', path, body);
  }

  delete<T = void>(path: string, body?: unknown): Promise<T> {
    return this.request<T>('DELETE', path, body);
  }

  async downloadBlob(path: string, fallbackFilename: string): Promise<void> {
    const base = this.urlResolver.resolveBaseUrl();
    const response = await fetch(`${base}${path}`, {
      method: 'GET',
      headers: this.buildHeaders(false),
    });
    if (!response.ok) {
      this.notifyIfSessionExpired(path, response.status);
      throw new ApiError(response.status, 'DOWNLOAD_FAILED', `Download failed (${response.status})`);
    }
    const blob = await response.blob();
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const match = disposition.match(/filename="?([^"]+)"?/i);
    const filename = match?.[1] ?? fallbackFilename;
    await this.fileExport.saveBlob(blob, filename);
  }

  openAuthenticatedStream(path: string, signal: AbortSignal): Promise<Response> {
    const base = this.urlResolver.resolveBaseUrl();
    return fetch(`${base}${path}`, {
      method: 'GET',
      headers: {
        ...this.buildHeaders(false),
        Accept: 'text/event-stream',
      },
      signal,
    });
  }
}
