import React, { useEffect, useState } from 'react';
import {
  ArrowLeftRight,
  CheckCircle2,
  KeyRound,
  Laptop,
  Lock,
  Network,
  Printer,
  RefreshCw,
  Server,
  ShieldCheck,
  Wifi,
  X,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { STORAGE_KEYS } from '../platform/contracts';
import { REQUIRE_HOST_SWITCH_AUTH } from '../config/appTarget';
import { storageAdapter } from '../platform/storage';
import {
  DesktopConnectionMode,
  DesktopRuntimeStatus,
  SystemPrinterInfo,
  fetchSystemPrinters,
  printRawEscPos,
  probeServerHealth,
  saveDefaultDesktopPrinter,
  switchDesktopConnectionMode,
} from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import { drainOfflineOutbox, reconcileHostPeers } from '../services/offlineSyncEngine';
import { emitRealtimeTopics } from '../services/realtimeSync';

interface DesktopConnectionModalProps {
  status: DesktopRuntimeStatus;
  isAuthenticated?: boolean;
  currentUsername?: string;
  tenantSlug?: string;
  onStatusChanged: (next: DesktopRuntimeStatus) => void;
  onClose: () => void;
}

const OFFLINE_RECOVERY_PHRASE = 'PHARMAFLOW-RECOVERY';

export const DesktopConnectionModal: React.FC<DesktopConnectionModalProps> = ({
  status,
  isAuthenticated = false,
  currentUsername,
  tenantSlug,
  onStatusChanged,
  onClose,
}) => {
  // Security Gate is disabled by default (enable via VITE_REQUIRE_HOST_SWITCH_AUTH=true)
  const [unlocked, setUnlocked] = useState(!REQUIRE_HOST_SWITCH_AUTH);
  const [authUsername, setAuthUsername] = useState(currentUsername ?? 'admin');
  const [authMode, setAuthMode] = useState<'password' | 'pin'>('password');
  const [authSecret, setAuthSecret] = useState('');
  const [verifyingLock, setVerifyingLock] = useState(false);
  const [lockError, setLockError] = useState<string | null>(null);
  const [offlineBypassMode, setOfflineBypassMode] = useState(false);

  const [selectedMode, setSelectedMode] = useState<DesktopConnectionMode>(status.mode);
  const [clientUrl, setClientUrl] = useState<string>(
    status.mode === 'CLIENT'
      ? status.serverUrl
      : storageAdapter.getItem(STORAGE_KEYS.LAST_LAN_PEER_URL) ?? 'http://192.168.1.10:18080'
  );
  const [syncPeerUrl, setSyncPeerUrl] = useState<string>(
    status.mode === 'CLIENT'
      ? 'http://127.0.0.1:18080'
      : storageAdapter.getItem(STORAGE_KEYS.LAST_LAN_PEER_URL) ?? 'http://localhost:8080'
  );
  const [printers, setPrinters] = useState<SystemPrinterInfo[]>([]);
  const [selectedPrinter, setSelectedPrinter] = useState<string>(status.defaultPrinter ?? '');
  const [testingHealth, setTestingHealth] = useState(false);
  const [applying, setApplying] = useState(false);
  const [syncingPeers, setSyncingPeers] = useState(false);
  const [printingTest, setPrintingTest] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'success' | 'error'; text: string } | null>(null);

  const loadPrinters = async () => {
    const list = await fetchSystemPrinters();
    setPrinters(list);
  };

  useEffect(() => {
    if (unlocked) {
      void loadPrinters();
    }
  }, [unlocked]);

  const handleUnlock = async (e: React.FormEvent) => {
    e.preventDefault();
    setLockError(null);

    if (offlineBypassMode) {
      if (authSecret.trim() === OFFLINE_RECOVERY_PHRASE) {
        setUnlocked(true);
        setAuthSecret('');
        return;
      }
      setLockError('Incorrect offline recovery passphrase.');
      return;
    }

    setVerifyingLock(true);
    try {
      await pharmaApi.verifyCredentials({
        username: isAuthenticated ? undefined : authUsername.trim() || undefined,
        tenantSlug: isAuthenticated ? undefined : tenantSlug?.trim() || undefined,
        password: authMode === 'password' ? authSecret : undefined,
        pin: authMode === 'pin' ? authSecret.trim() : undefined,
      });
      setUnlocked(true);
      setAuthSecret('');
    } catch (err) {
      if (err instanceof ApiError) {
        setLockError(err.message);
      } else {
        setLockError('Server unreachable — switch to Offline Recovery Passphrase if you need to fix the LAN host URL.');
      }
    } finally {
      setVerifyingLock(false);
    }
  };

  const handleTestClient = async () => {
    setTestingHealth(true);
    setFeedback(null);
    try {
      const body = await probeServerHealth(clientUrl.trim());
      setFeedback({ kind: 'success', text: `Server reachable: ${body}` });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Unable to connect to remote server',
      });
    } finally {
      setTestingHealth(false);
    }
  };

  const handleSyncNow = async () => {
    setSyncingPeers(true);
    setFeedback(null);
    try {
      const drained = await drainOfflineOutbox({ includeAllTargets: true, silent: true });
      const peer = syncPeerUrl.trim().replace(/\/+$/, '');
      const current = status.serverUrl.replace(/\/+$/, '');
      if (peer && peer !== current) {
        storageAdapter.setItem(STORAGE_KEYS.LAST_LAN_PEER_URL, peer);
        const rec = await reconcileHostPeers({
          sourceBaseUrl: peer,
          targetBaseUrl: current,
          sourceLabel: peer,
          bidirectional: true,
        });
        setFeedback({ kind: 'success', text: rec.summaryText });
      } else {
        emitRealtimeTopics(
          ['RECONNECTED', 'CUSTOMERS', 'INVENTORY', 'SALES', 'POS', 'SHIFTS', 'SETTINGS'],
          'MANUAL_SYNC_NOW'
        );
        const count = drained?.syncedCount ?? 0;
        setFeedback({
          kind: 'success',
          text:
            count > 0
              ? `Synced ${count} offline record(s) and refreshed workspace data from host.`
              : 'Workspace refreshed from active host cleanly.',
        });
      }
    } catch (err) {
      setFeedback({
        kind: 'error',
        text:
          err instanceof Error
            ? `Sync note: ${err.message}. Verify the peer host URL is reachable and running the same pharmacy account.`
            : 'Failed reconciling with peer host',
      });
    } finally {
      setSyncingPeers(false);
    }
  };

  const handleApplyConnection = async () => {
    setApplying(true);
    setFeedback(null);
    try {
      const cleanClientUrl = clientUrl.trim().replace(/\/+$/, '');
      let syncNote = '';
      if (cleanClientUrl) {
        storageAdapter.setItem(STORAGE_KEYS.LAST_LAN_PEER_URL, cleanClientUrl);
      }

      // Bidirectional sync BEFORE shutting down embedded :18080 when moving Host -> LAN Client
      if (status.mode === 'STANDALONE' && selectedMode === 'CLIENT' && cleanClientUrl && cleanClientUrl !== status.serverUrl) {
        try {
          const rec = await reconcileHostPeers({
            sourceBaseUrl: status.serverUrl,
            targetBaseUrl: cleanClientUrl,
            sourceLabel: 'Host :18080',
            bidirectional: true,
          });
          syncNote = ` ${rec.summaryText}`;
        } catch {
          // Proceed with switch even if pre-switch peer reconcile isn't possible (e.g. offline)
        }
      } else if (status.mode === 'CLIENT' && selectedMode === 'STANDALONE') {
        storageAdapter.setItem(STORAGE_KEYS.PENDING_PEER_SYNC_URL, status.serverUrl);
      }

      const next = await switchDesktopConnectionMode(
        selectedMode,
        selectedMode === 'CLIENT' ? cleanClientUrl : undefined
      );
      const updatedPrinter = await saveDefaultDesktopPrinter(selectedPrinter || null);
      const finalStatus = updatedPrinter ?? next;
      if (finalStatus) {
        onStatusChanged(finalStatus);
      }
      setFeedback({
        kind: 'success',
        text:
          selectedMode === 'STANDALONE'
            ? 'Switched to Main Server Mode (Host :18080) — starting local PostgreSQL + reconciling data automatically.'
            : `Switched to LAN Client Mode (${cleanClientUrl}).${syncNote}`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Failed updating connection mode',
      });
    } finally {
      setApplying(false);
    }
  };

  const handleTestThermalPrint = async () => {
    setPrintingTest(true);
    setFeedback(null);
    try {
      await printRawEscPos(
        selectedPrinter || null,
        [
          'NEPALPHARMA THERMAL PRINT TEST',
          '--------------------------------',
          'macOS CUPS ESC/POS Raw Dispatch',
          'Width: 80MM · Status: OK',
          new Date().toISOString(),
        ].join('\n'),
        '80MM'
      );
      setFeedback({
        kind: 'success',
        text: `Sent ESC/POS test receipt to ${selectedPrinter || 'System Default Printer'}.`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Thermal print command failed',
      });
    } finally {
      setPrintingTest(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className={`bg-white border border-[#E2E8F0] rounded-lg w-full ${unlocked ? 'max-w-2xl' : 'max-w-md'} overflow-hidden`}>
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            {unlocked ? (
              <Server className="w-4 h-4 text-[#0F766E]" />
            ) : (
              <Lock className="w-4 h-4 text-[#B45309]" />
            )}
            <h3 className="text-sm font-semibold text-[#0F172A]">
              {unlocked
                ? 'NepalPharma Server & Thermal Printer Setup'
                : 'Protected Host & Server Configuration'}
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {!unlocked ? (
          <form onSubmit={handleUnlock} className="p-4 space-y-3 text-xs">
            <div className="p-2.5 rounded border border-amber-200 bg-amber-50 text-[#92400E] flex items-start gap-2">
              <ShieldCheck className="w-4 h-4 shrink-0 mt-0.5 text-[#B45309]" />
              <div>
                <div className="font-semibold">Authorization Required</div>
                <div className="text-[11px] mt-0.5">
                  {isAuthenticated
                    ? `Verify password or Quick PIN for active user @${currentUsername ?? 'user'} before editing Host / LAN settings.`
                    : 'Enter Pharmacy Admin password or Quick PIN to switch between Main Server Mode and LAN Client Mode.'}
                </div>
              </div>
            </div>

            {lockError && (
              <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
                {lockError}
              </div>
            )}

            {!isAuthenticated && !offlineBypassMode && (
              <div>
                <label className="block font-medium text-[#334155] mb-1">Admin Username or Email</label>
                <input
                  type="text"
                  value={authUsername}
                  onChange={(e) => setAuthUsername(e.target.value)}
                  placeholder="admin"
                  className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded font-mono-num"
                />
              </div>
            )}

            {!offlineBypassMode && (
              <div className="flex items-center justify-between">
                <label className="font-medium text-[#334155]">
                  {authMode === 'password' ? 'Verification Password *' : 'Verification Quick PIN *'}
                </label>
                <button
                  type="button"
                  onClick={() => {
                    setAuthMode(authMode === 'password' ? 'pin' : 'password');
                    setAuthSecret('');
                  }}
                  className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                >
                  Use {authMode === 'password' ? 'Quick PIN' : 'Password'}
                </button>
              </div>
            )}

            {offlineBypassMode && (
              <div className="text-[11px] text-[#475569]">
                Enter installation recovery passphrase (<code className="font-mono-num">PHARMAFLOW-RECOVERY</code>) when local/LAN host is offline.
              </div>
            )}

            <div className="relative">
              <KeyRound className="w-3.5 h-3.5 text-[#94A3B8] absolute left-2.5 top-2.5" />
              <input
                type="password"
                required
                autoFocus
                value={authSecret}
                onChange={(e) => setAuthSecret(e.target.value)}
                placeholder={offlineBypassMode ? 'PHARMAFLOW-RECOVERY' : authMode === 'pin' ? '4–6 digit PIN' : '••••••••'}
                className="w-full pl-8 pr-3 py-1.5 border border-[#CBD5E1] rounded font-mono-num"
              />
            </div>

            <div className="flex items-center justify-between pt-1">
              <button
                type="button"
                onClick={() => {
                  setOfflineBypassMode((v) => !v);
                  setAuthSecret('');
                  setLockError(null);
                }}
                className="text-[11px] text-[#64748B] hover:text-[#0F766E] cursor-pointer"
              >
                {offlineBypassMode ? 'Back to credential check' : 'Host unreachable? Use recovery key'}
              </button>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={onClose}
                  className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white text-[#475569] font-medium cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={verifyingLock}
                  className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
                >
                  <Lock className="w-3.5 h-3.5" />
                  <span>{verifyingLock ? 'Checking...' : 'Unlock Controls'}</span>
                </button>
              </div>
            </div>
          </form>
        ) : (
          <>
            <div className="p-4 space-y-4 text-xs">
              {feedback && (
                <div
                  className={`px-3 py-2 rounded border font-medium ${
                    feedback.kind === 'error'
                      ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                      : 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
                  }`}
                >
                  {feedback.text}
                </div>
              )}

              {/* Mode Selector */}
              <div className="space-y-2">
                <div className="text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
                  Database &amp; Server Operating Mode
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <button
                    type="button"
                    onClick={() => setSelectedMode('STANDALONE')}
                    className={`text-left p-3 rounded border cursor-pointer transition-colors ${
                      selectedMode === 'STANDALONE'
                        ? 'border-[#0F766E] bg-[#F0FDFA]'
                        : 'border-[#E2E8F0] bg-white hover:border-[#CBD5E1]'
                    }`}
                  >
                    <div className="flex items-center gap-2 font-semibold text-[#0F172A] mb-1">
                      <Server className="w-4 h-4 text-[#0F766E]" />
                      <span>Main Server Mode (Host :18080)</span>
                    </div>
                    <p className="text-[11px] text-[#475569] leading-relaxed">
                      Uses this Mac/PC&apos;s local PostgreSQL database and automatically syncs encrypted backups + outbox events to Tigris S3 / Cloud.
                    </p>
                  </button>

                  <button
                    type="button"
                    onClick={() => setSelectedMode('CLIENT')}
                    className={`text-left p-3 rounded border cursor-pointer transition-colors ${
                      selectedMode === 'CLIENT'
                        ? 'border-[#0F766E] bg-[#F0FDFA]'
                        : 'border-[#E2E8F0] bg-white hover:border-[#CBD5E1]'
                    }`}
                  >
                    <div className="flex items-center gap-2 font-semibold text-[#0F172A] mb-1">
                      <Wifi className="w-4 h-4 text-[#0F766E]" />
                      <span>LAN Client Mode</span>
                    </div>
                    <p className="text-[11px] text-[#475569] leading-relaxed">
                      Connects to another Main Server PC on the shop&apos;s LAN (http://&lt;main-server-ip&gt;:18080) without running a local database.
                    </p>
                  </button>
                </div>
              </div>

              {selectedMode === 'STANDALONE' ? (
                <div className="p-3 rounded border border-[#E2E8F0] bg-[#F8FAFC] space-y-1.5 font-mono-num text-[11px]">
                  <div className="flex justify-between gap-2">
                    <span className="text-[#64748B]">Local API URL:</span>
                    <span className="font-semibold text-[#0F172A]">{status.serverUrl}</span>
                  </div>
                  {status.localLanUrl && (
                    <div className="flex justify-between gap-2">
                      <span className="text-[#64748B]">LAN URL for Secondary Counters:</span>
                      <span className="font-semibold text-[#0F766E]">{status.localLanUrl}</span>
                    </div>
                  )}
                  <div className="flex justify-between gap-2">
                    <span className="text-[#64748B]">PG Data Dir:</span>
                    <span className="text-[#334155] truncate max-w-[380px]">{status.pgDataDir}</span>
                  </div>
                  <div className="flex justify-between gap-2">
                    <span className="text-[#64748B]">Runtime Status:</span>
                    <span className="font-semibold text-[#0F766E]">{status.state}</span>
                  </div>
                </div>
              ) : (
                <div className="p-3 rounded border border-[#E2E8F0] bg-[#F8FAFC] space-y-2">
                  <label className="block font-medium text-[#334155]">
                    Main Pharmacy Server URL (LAN IP + Port)
                  </label>
                  <div className="flex gap-2">
                    <div className="relative flex-1">
                      <Network className="w-3.5 h-3.5 text-[#94A3B8] absolute left-2.5 top-2.5" />
                      <input
                        type="url"
                        value={clientUrl}
                        onChange={(e) => setClientUrl(e.target.value)}
                        placeholder="http://192.168.1.10:18080"
                        className="w-full h-8 pl-8 pr-2.5 rounded border border-[#CBD5E1] bg-white font-mono-num text-xs"
                      />
                    </div>
                    <button
                      type="button"
                      disabled={testingHealth}
                      onClick={() => void handleTestClient()}
                      className="inline-flex items-center gap-1 px-3 h-8 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] font-medium cursor-pointer"
                    >
                      <RefreshCw className={`w-3.5 h-3.5 ${testingHealth ? 'animate-spin' : ''}`} />
                      <span>Test Health</span>
                    </button>
                  </div>
                </div>
              )}

              {/* Host-to-Host Bidirectional Workspace Reconciliation */}
              <div className="pt-2 border-t border-[#E2E8F0] space-y-2">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                    <ArrowLeftRight className="w-3.5 h-3.5 text-[#0F766E]" />
                    <span>Instant Offline Outbox &amp; Peer Host Reconciliation</span>
                  </div>
                </div>
                <p className="text-[11px] text-[#64748B]">
                  Automatically merges customers, medicines, Khata balances, and finalized invoices cleanly between Main Host and LAN server without duplicate invoice numbers.
                </p>
                <div className="flex flex-wrap gap-2">
                  <input
                    type="url"
                    value={syncPeerUrl}
                    onChange={(e) => setSyncPeerUrl(e.target.value)}
                    placeholder="Peer host URL e.g. http://localhost:8080 or http://192.168.1.10:18080"
                    className="flex-1 min-w-[240px] h-8 px-2.5 rounded border border-[#CBD5E1] bg-white font-mono-num text-xs"
                  />
                  <button
                    type="button"
                    disabled={syncingPeers}
                    onClick={() => void handleSyncNow()}
                    className="inline-flex items-center gap-1.5 px-3 h-8 rounded bg-[#F0FDFA] hover:bg-[#CCFBF1] border border-[#99F6E4] text-[#0F766E] font-semibold cursor-pointer disabled:opacity-50"
                  >
                    <RefreshCw className={`w-3.5 h-3.5 ${syncingPeers ? 'animate-spin' : ''}`} />
                    <span>{syncingPeers ? 'Syncing Hosts...' : 'Sync Now / Pull Latest from Main Host'}</span>
                  </button>
                </div>
              </div>

              {/* Direct Thermal Printer Setup */}
              <div className="pt-2 border-t border-[#E2E8F0] space-y-2">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                    <Printer className="w-3.5 h-3.5 text-[#0F766E]" />
                    <span>macOS Direct ESC/POS Thermal Printer (lp -o raw)</span>
                  </div>
                  <button
                    type="button"
                    onClick={() => void loadPrinters()}
                    className="text-[11px] text-[#0F766E] hover:underline cursor-pointer"
                  >
                    Refresh CUPS Printers
                  </button>
                </div>
                <div className="flex flex-wrap gap-2">
                  <select
                    value={selectedPrinter}
                    onChange={(e) => setSelectedPrinter(e.target.value)}
                    className="flex-1 min-w-[240px] h-8 px-2.5 rounded border border-[#CBD5E1] bg-white text-xs"
                  >
                    <option value="">Native macOS Print Sheet (@page 80mm / 58mm / A4)</option>
                    {printers.map((p) => (
                      <option key={p.name} value={p.name}>
                        {p.name} {p.isDefault ? '(Default)' : ''} · {p.status}
                      </option>
                    ))}
                  </select>
                  <button
                    type="button"
                    disabled={printingTest}
                    onClick={() => void handleTestThermalPrint()}
                    className="inline-flex items-center gap-1 px-3 h-8 rounded border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] font-medium cursor-pointer"
                  >
                    <Laptop className="w-3.5 h-3.5" />
                    <span>Test Raw Print</span>
                  </button>
                </div>
              </div>
            </div>

            <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={onClose}
                className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#475569] cursor-pointer"
              >
                Close
              </button>
              <button
                type="button"
                disabled={applying}
                onClick={() => void handleApplyConnection()}
                className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white text-xs font-medium cursor-pointer"
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                <span>{applying ? 'Applying...' : 'Apply & Save Configuration'}</span>
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
};
