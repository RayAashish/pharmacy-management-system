import { NetworkBaseUrlResolver, STORAGE_KEYS, StorageAdapter } from '../../contracts';

export class WebNetworkResolver implements NetworkBaseUrlResolver {
  private readonly storage: StorageAdapter;

  constructor(storage: StorageAdapter) {
    this.storage = storage;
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
    return '';
  }
}
