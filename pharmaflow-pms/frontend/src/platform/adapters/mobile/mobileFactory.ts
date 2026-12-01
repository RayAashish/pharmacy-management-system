import {
  FileExportAdapter,
  NetworkBaseUrlResolver,
  PlatformRuntime,
  PrintOptions,
  PrinterAdapter,
  STORAGE_KEYS,
  StorageAdapter,
} from '../../contracts';
import { invokeNativeCommand, isTauriRuntime } from '../../tauriBridge';
import { WebFileExportAdapter } from '../web/webFileExport';
import { WebPrinterAdapter } from '../web/webPrinter';
import { WebStorageAdapter } from '../web/webStorage';

export interface MobilePlatformConfig {
  target: 'android' | 'ios';
  storageNamespace: string;
  printCommand: string;
  shareFileCommand: string;
  defaultLanUrl: string;
}

class MobileStorageAdapter implements StorageAdapter {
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

class MobilePrinterAdapter implements PrinterAdapter {
  private readonly printCommand: string;
  private readonly webFallback = new WebPrinterAdapter();

  constructor(printCommand: string) {
    this.printCommand = printCommand;
  }

  supportsDirectThermal(): boolean {
    return isTauriRuntime();
  }

  async printActiveReceipt(options: PrintOptions): Promise<void> {
    if (isTauriRuntime()) {
      try {
        const receiptEl = document.getElementById('pharmaflow-printable-receipt');
        const printed = await invokeNativeCommand<boolean>(this.printCommand, {
          paperSize: options.paperSize,
          documentTitle: options.documentTitle ?? 'NepalPharma-Receipt',
          htmlContent: receiptEl?.outerHTML ?? '',
        });
        if (printed === true) return;
      } catch {
        // Fallback to mobile browser print / AirPrint / Android PrintManager
      }
    }
    await this.webFallback.printActiveReceipt(options);
  }
}

class MobileFileExportAdapter implements FileExportAdapter {
  private readonly shareFileCommand: string;
  private readonly webFallback = new WebFileExportAdapter();

  constructor(shareFileCommand: string) {
    this.shareFileCommand = shareFileCommand;
  }

  async saveBlob(blob: Blob, filename: string): Promise<void> {
    if (isTauriRuntime()) {
      try {
        const bytes = Array.from(new Uint8Array(await blob.arrayBuffer()));
        const exported = await invokeNativeCommand<boolean>(this.shareFileCommand, {
          filename,
          bytes,
        });
        if (exported === true) return;
      } catch {
        // Fallback to browser blob export
      }
    }
    await this.webFallback.saveBlob(blob, filename);
  }
}

class MobileNetworkResolver implements NetworkBaseUrlResolver {
  private readonly storage: StorageAdapter;
  private readonly defaultLanUrl: string;

  constructor(storage: StorageAdapter, defaultLanUrl: string) {
    this.storage = storage;
    this.defaultLanUrl = defaultLanUrl;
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
    return isTauriRuntime() ? this.defaultLanUrl : '';
  }
}

export function createMobilePlatformRuntime(config: MobilePlatformConfig): PlatformRuntime {
  const storage = new MobileStorageAdapter(config.storageNamespace);
  return {
    descriptor: {
      target: config.target,
      formFactor: 'mobile',
      isNativeRuntime: isTauriRuntime(),
      supportsDirectThermal: isTauriRuntime(),
      storageNamespace: config.storageNamespace,
    },
    storage,
    printer: new MobilePrinterAdapter(config.printCommand),
    fileExport: new MobileFileExportAdapter(config.shareFileCommand),
    networkResolver: new MobileNetworkResolver(storage, config.defaultLanUrl),
  };
}
