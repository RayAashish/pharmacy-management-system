import { apiClient } from './runtime';

export type { ApiClient, NetworkBaseUrlResolver } from './contracts';
export { ApiError } from './httpClient';
export { apiClient };

export function resolveMediaUrl(path?: string | null): string {
  if (!path) return '';
  return apiClient.resolveUrl(path);
}
