import { StorageAdapter } from '../../contracts';

export class WebStorageAdapter implements StorageAdapter {
  private readonly keyPrefix: string;
  private readonly memoryFallback = new Map<string, string>();
  private readonly sessionMemoryFallback = new Map<string, string>();

  constructor(keyPrefix = 'pharmaflow.web.') {
    this.keyPrefix = keyPrefix;
  }

  getItem(key: string): string | null {
    const namespaced = this.keyPrefix + key;
    try {
      return window.localStorage.getItem(namespaced);
    } catch {
      return this.memoryFallback.get(namespaced) ?? null;
    }
  }

  setItem(key: string, value: string): void {
    const namespaced = this.keyPrefix + key;
    try {
      window.localStorage.setItem(namespaced, value);
    } catch {
      this.memoryFallback.set(namespaced, value);
    }
  }

  removeItem(key: string): void {
    const namespaced = this.keyPrefix + key;
    try {
      window.localStorage.removeItem(namespaced);
    } catch {
      this.memoryFallback.delete(namespaced);
    }
  }

  getSessionItem(key: string): string | null {
    const namespaced = this.keyPrefix + key;
    try {
      return window.sessionStorage.getItem(namespaced);
    } catch {
      return this.sessionMemoryFallback.get(namespaced) ?? null;
    }
  }

  setSessionItem(key: string, value: string): void {
    const namespaced = this.keyPrefix + key;
    try {
      window.sessionStorage.setItem(namespaced, value);
    } catch {
      this.sessionMemoryFallback.set(namespaced, value);
    }
  }

  removeSessionItem(key: string): void {
    const namespaced = this.keyPrefix + key;
    try {
      window.sessionStorage.removeItem(namespaced);
    } catch {
      this.sessionMemoryFallback.delete(namespaced);
    }
  }

  getJson<T>(key: string): T | null {
    const raw = this.getItem(key);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as T;
    } catch {
      return null;
    }
  }

  setJson<T>(key: string, value: T): void {
    this.setItem(key, JSON.stringify(value));
  }
}
