import React, { useState } from 'react';
import { CheckCircle2, Monitor, Network, RefreshCw, X } from 'lucide-react';
import { STORAGE_KEYS } from '../platform/contracts';
import { storageAdapter } from '../platform/storage';
import {
  DesktopRuntimeStatus,
  isTauriRuntime,
  switchDesktopConnectionMode,
} from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import type { WorkspaceBrandingDto } from '../types';
import { bindWorkspaceFromBranding, type BoundWorkspaceConfig } from '../utils/workspaceBinding';
import { StoreLogo } from './StoreLogo';

interface LanBindCounterModalProps {
  onBound: (bound: BoundWorkspaceConfig, branding: WorkspaceBrandingDto, nextStatus?: DesktopRuntimeStatus) => void;
  onClose: () => void;
}

export const LanBindCounterModal: React.FC<LanBindCounterModalProps> = ({
  onBound,
  onClose,
}) => {
  const [serverUrl, setServerUrl] = useState(
    storageAdapter.getItem(STORAGE_KEYS.LAST_LAN_PEER_URL) ?? 'http://192.168.1.10:18080'
  );
  const [slugOverride, setSlugOverride] = useState('');
  const [probing, setProbing] = useState(false);
  const [binding, setBinding] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [verifiedHost, setVerifiedHost] = useState<{
    serverUrl: string;
    branding: WorkspaceBrandingDto;
  } | null>(null);
  const [selectedTerminal, setSelectedTerminal] = useState('Counter-1');

  const handleProbe = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setProbing(true);
    try {
      const result = await pharmaApi.probeServerWorkspace(serverUrl, slugOverride);
      setVerifiedHost({ serverUrl: result.serverUrl, branding: result.branding });
      const activeList = result.branding.activeTerminals;
      const candidate =
        activeList.find((t) => t.code !== 'Counter-1')?.code ||
        result.branding.defaultTerminalCode ||
        'Counter-1';
      setSelectedTerminal(candidate);
    } catch (err) {
      setVerifiedHost(null);
      setError(err instanceof Error ? err.message : 'Unable to reach Main Counter server on LAN.');
    } finally {
      setProbing(false);
    }
  };

  const handleConfirmBind = async () => {
    if (!verifiedHost) return;
    setBinding(true);
    setError(null);
    try {
      let nextStatus: DesktopRuntimeStatus | undefined;
      if (isTauriRuntime()) {
        nextStatus = (await switchDesktopConnectionMode('CLIENT', verifiedHost.serverUrl)) ?? undefined;
      }
      storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, verifiedHost.serverUrl);
      storageAdapter.setItem(STORAGE_KEYS.LAST_LAN_PEER_URL, verifiedHost.serverUrl);
      const bound = bindWorkspaceFromBranding(verifiedHost.branding, {
        terminalCode: selectedTerminal,
        connectionMode: 'CLIENT',
        serverUrl: verifiedHost.serverUrl,
      });
      onBound(bound, verifiedHost.branding, nextStatus);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to bind LAN counter workstation.');
    } finally {
      setBinding(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-xl shadow-xl w-full max-w-md p-5 space-y-4">
        <div className="flex items-start justify-between gap-2">
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-lg bg-[#F0FDFA] border border-[#99F6E4] flex items-center justify-center">
              <Network className="w-4 h-4 text-[#0F766E]" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Connect as Additional Counter (LAN)
              </h3>
              <p className="text-[11px] text-[#64748B]">
                Link this desk to your pharmacy&apos;s Main Counter server
              </p>
            </div>
          </div>
          <button type="button" onClick={onClose} className="text-[#64748B] hover:text-[#0F172A] cursor-pointer">
            <X className="w-4 h-4" />
          </button>
        </div>

        {error && (
          <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-xs font-medium text-[#B91C1C]">
            {error}
          </div>
        )}

        <form onSubmit={handleProbe} className="space-y-3 text-xs">
          <div>
            <label className="block font-medium text-[#334155] mb-1">
              Main Counter LAN URL / IP *
            </label>
            <input
              type="text"
              required
              value={serverUrl}
              onChange={(e) => {
                setServerUrl(e.target.value);
                setVerifiedHost(null);
              }}
              placeholder="http://192.168.1.10:18080"
              className="w-full px-3 py-2 font-mono-num border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <div>
            <label className="block font-medium text-[#334155] mb-1">
              Workspace Slug Override (Optional)
            </label>
            <input
              type="text"
              value={slugOverride}
              onChange={(e) => setSlugOverride(e.target.value)}
              placeholder="Auto-detected from Main Counter host"
              className="w-full px-3 py-2 font-mono-num border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <button
            type="submit"
            disabled={probing}
            className="w-full py-2 px-3 rounded-md border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] text-[#0F172A] font-medium inline-flex items-center justify-center gap-1.5 cursor-pointer"
          >
            <RefreshCw className={`w-3.5 h-3.5 text-[#0F766E] ${probing ? 'animate-spin' : ''}`} />
            <span>{probing ? 'Verifying Host & Branding...' : 'Verify Host & Fetch Pharmacy Branding'}</span>
          </button>
        </form>

        {verifiedHost && (
          <div className="p-3.5 rounded-lg border border-[#99F6E4] bg-[#F0FDFA] space-y-3 text-xs">
            <div className="flex items-center gap-3">
              <StoreLogo
                logoUrl={`${verifiedHost.serverUrl}${verifiedHost.branding.logoUrl.startsWith('/') ? '' : '/'}${verifiedHost.branding.logoUrl}`}
                storeName={verifiedHost.branding.pharmacyDisplayName}
                size={40}
              />
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-1.5 text-[11px] font-semibold text-[#047857]">
                  <CheckCircle2 className="w-3.5 h-3.5 shrink-0" />
                  <span>Connected to Pharmacy Workspace</span>
                </div>
                <div className="font-semibold text-sm text-[#0F172A] truncate">
                  {verifiedHost.branding.pharmacyDisplayName}
                </div>
                <div className="text-[11px] font-mono-num text-[#64748B] truncate">
                  @{verifiedHost.branding.tenantSlug}
                </div>
              </div>
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">
                Assign Counter Terminal for This Machine
              </label>
              <div className="relative">
                <Monitor className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2.5" />
                <select
                  value={selectedTerminal}
                  onChange={(e) => setSelectedTerminal(e.target.value)}
                  className="w-full pl-8 pr-3 py-1.5 bg-white border border-[#CBD5E1] rounded-md"
                >
                  {verifiedHost.branding.activeTerminals.length > 0 ? (
                    verifiedHost.branding.activeTerminals.map((t) => (
                      <option key={t.code} value={t.code}>
                        {t.displayName || t.name} ({t.code})
                      </option>
                    ))
                  ) : (
                    <option value="Counter-2">Counter-2 (Client Terminal)</option>
                  )}
                </select>
              </div>
            </div>

            <button
              type="button"
              disabled={binding}
              onClick={() => void handleConfirmBind()}
              className="w-full py-2 px-3 rounded-md bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white font-semibold cursor-pointer"
            >
              {binding ? 'Binding Counter...' : 'Bind This Counter & Continue to Sign In'}
            </button>
          </div>
        )}
      </div>
    </div>
  );
};
