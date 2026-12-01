import { STORAGE_KEYS } from '../platform/contracts';
import { storageAdapter } from '../platform/storage';
import type { LoginResponse, WorkspaceBrandingDto } from '../types';

export interface BoundWorkspaceConfig {
  tenantSlug: string;
  pharmacyDisplayName: string;
  tagline: string;
  logoUrl: string;
  defaultTerminalCode: string;
  connectionMode?: 'STANDALONE' | 'CLIENT';
  serverUrl?: string;
  boundAt: string;
}

export function getBoundWorkspace(): BoundWorkspaceConfig | null {
  const raw = storageAdapter.getJson<BoundWorkspaceConfig>(STORAGE_KEYS.BOUND_WORKSPACE);
  if (!raw || !raw.tenantSlug || !raw.tenantSlug.trim()) {
    return null;
  }
  return raw;
}

export function saveBoundWorkspace(config: Omit<BoundWorkspaceConfig, 'boundAt'>): BoundWorkspaceConfig {
  const normalized: BoundWorkspaceConfig = {
    ...config,
    tenantSlug: config.tenantSlug.trim().toLowerCase(),
    defaultTerminalCode: config.defaultTerminalCode || 'Counter-1',
    boundAt: new Date().toISOString(),
  };
  storageAdapter.setJson(STORAGE_KEYS.BOUND_WORKSPACE, normalized);
  return normalized;
}

export function bindWorkspaceFromBranding(
  branding: WorkspaceBrandingDto,
  opts?: {
    terminalCode?: string;
    connectionMode?: 'STANDALONE' | 'CLIENT';
    serverUrl?: string;
  }
): BoundWorkspaceConfig {
  return saveBoundWorkspace({
    tenantSlug: branding.tenantSlug,
    pharmacyDisplayName: branding.pharmacyDisplayName || branding.storeName,
    tagline: branding.tagline || '',
    logoUrl: branding.logoUrl || '/logo.svg',
    defaultTerminalCode: opts?.terminalCode || branding.defaultTerminalCode || 'Counter-1',
    connectionMode: opts?.connectionMode,
    serverUrl: opts?.serverUrl,
  });
}

export function bindWorkspaceFromLogin(
  res: LoginResponse,
  opts?: { connectionMode?: 'STANDALONE' | 'CLIENT'; serverUrl?: string }
): BoundWorkspaceConfig | null {
  if (res.user.role === 'SUPER_ADMIN') {
    return null;
  }
  return saveBoundWorkspace({
    tenantSlug: res.user.tenantSlug,
    pharmacyDisplayName: res.storeSettings.storeName,
    tagline: res.storeSettings.tagline || '',
    logoUrl: res.storeSettings.logoUrl || '/logo.svg',
    defaultTerminalCode: res.terminalCode || 'Counter-1',
    connectionMode: opts?.connectionMode,
    serverUrl: opts?.serverUrl,
  });
}

export function clearBoundWorkspace(): void {
  storageAdapter.removeItem(STORAGE_KEYS.BOUND_WORKSPACE);
}
