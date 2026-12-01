import {
  FileExportAdapter,
  NetworkBaseUrlResolver,
  PlatformRuntime,
  PrintOptions,
  PrinterAdapter,
  STORAGE_KEYS,
  StorageAdapter,
} from '../../contracts';
import { invokeNativeCommand } from '../../tauriBridge';
import { WebFileExportAdapter } from '../web/webFileExport';
import { WebPrinterAdapter } from '../web/webPrinter';
import { WebStorageAdapter } from '../web/webStorage';

export interface DesktopPlatformConfig {
  target: 'macos' | 'windows' | 'linux';
  storageNamespace: string;
  printCommand: string;
  saveFileCommand: string;
  defaultServerUrl: string;
}

class DesktopStorageAdapter implements StorageAdapter {
  private readonly fallback: WebStorageAdapter;
  private readonly namespace: string;

  constructor(namespace: string) {
    this.namespace = namespace;
    this.fallback = new WebStorageAdapter(namespace);
  }

  getItem(key: string): string | null {
    return this.fallback.getItem(key);
  }

  setItem(key: string, value: string): void {
    this.fallback.setItem(key, value);
    void invokeNativeCommand('plugin:store|set', {
      store: this.namespace,
      key,
      value,
    }).catch(() => null);
  }

  removeItem(key: string): void {
    this.fallback.removeItem(key);
    void invokeNativeCommand('plugin:store|delete', {
      store: this.namespace,
      key,
    }).catch(() => null);
  }

  getSessionItem(key: string): string | null {
    return this.fallback.getSessionItem(key);
  }

  setSessionItem(key: string, value: string): void {
    this.fallback.setSessionItem(key, value);
  }

  removeSessionItem(key: string): void {
    this.fallback.removeSessionItem(key);
  }

  getJson<T>(key: string): T | null {
    return this.fallback.getJson<T>(key);
  }

  setJson<T>(key: string, value: T): void {
    this.setItem(key, JSON.stringify(value));
  }
}

class DesktopPrinterAdapter implements PrinterAdapter {
  private readonly printCommand: string;
  private readonly webFallback = new WebPrinterAdapter();

  constructor(printCommand: string) {
    this.printCommand = printCommand;
  }

  supportsDirectThermal(): boolean {
    return true;
  }

  async printActiveReceipt(options: PrintOptions): Promise<void> {
    try {
      const receiptEl = document.getElementById('pharmaflow-printable-receipt');
      const handled = await invokeNativeCommand<boolean>(this.printCommand, {
        paperSize: options.paperSize,
        documentTitle: options.documentTitle ?? 'NepalPharma-Receipt',
        htmlContent: receiptEl?.outerHTML ?? '',
      });
      if (handled === true) return;
    } catch {
      // Fall back to OS webview print dialog when direct ESC/POS printer is not attached
    }
    await this.webFallback.printActiveReceipt(options);
  }
}

class DesktopFileExportAdapter implements FileExportAdapter {
  private readonly saveFileCommand: string;
  private readonly webFallback = new WebFileExportAdapter();

  constructor(saveFileCommand: string) {
    this.saveFileCommand = saveFileCommand;
  }

  async saveBlob(blob: Blob, filename: string): Promise<void> {
    try {
      const bytes = Array.from(new Uint8Array(await blob.arrayBuffer()));
      const saved = await invokeNativeCommand<boolean>(this.saveFileCommand, {
        filename,
        bytes,
      });
      if (saved === true) return;
    } catch {
      // Fall back to browser download if native save dialog command is unavailable
    }
    await this.webFallback.saveBlob(blob, filename);
  }
}

class DesktopNetworkResolver implements NetworkBaseUrlResolver {
  private readonly storage: StorageAdapter;
  private readonly defaultServerUrl: string;

  constructor(storage: StorageAdapter, defaultServerUrl: string) {
    this.storage = storage;
    this.defaultServerUrl = defaultServerUrl;
  }

  resolveBaseUrl(): string {
    const override = this.storage.getItem(STORAGE_KEYS.API_BASE_URL);
    if (override && override.trim().length > 0) {
      return override.replace(/\/+$/, '');
    }
    const envUrl = import.meta.env.VITE_API_BASE_URL as string | undefined;
    if (envUrl && envUrl.trim().length > 0) {
      return envUrl.replace(/\/+$/, '');
    }
    return this.defaultServerUrl;
  }
}

export function createDesktopPlatformRuntime(config: DesktopPlatformConfig): PlatformRuntime {
  const storage = new DesktopStorageAdapter(config.storageNamespace);
  return {
    descriptor: {
      target: config.target,
      formFactor: 'desktop',
      isNativeRuntime: true,
      supportsDirectThermal: true,
      storageNamespace: config.storageNamespace,
    },
    storage,
    printer: new DesktopPrinterAdapter(config.printCommand),
    fileExport: new DesktopFileExportAdapter(config.saveFileCommand),
    networkResolver: new DesktopNetworkResolver(storage, config.defaultServerUrl),
  };
}
