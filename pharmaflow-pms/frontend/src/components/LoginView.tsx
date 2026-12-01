import React, { useCallback, useEffect, useState } from 'react';
import {
  Building2,
  ChevronDown,
  KeyRound,
  Lock,
  Monitor,
  Network,
  Server,
  Sparkles,
  Unlink,
  User,
  UserPlus,
} from 'lucide-react';
import { SHOW_DEMO_SHORTCUTS } from '../config/appTarget';
import { ApiError } from '../platform/apiClient';
import { DesktopRuntimeStatus } from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import type {
  LoginResponse,
  PublicTerminalOptionDto,
  WorkspaceBrandingDto,
} from '../types';
import {
  bindWorkspaceFromBranding,
  bindWorkspaceFromLogin,
  clearBoundWorkspace,
  getBoundWorkspace,
  type BoundWorkspaceConfig,
} from '../utils/workspaceBinding';
import { DesktopConnectionModal } from './DesktopConnectionModal';
import { ForgotAdminPasswordModal } from './ForgotAdminPasswordModal';
import { LanBindCounterModal } from './LanBindCounterModal';
import { RegistrationWizard } from './RegistrationWizard';
import { StoreLogo } from './StoreLogo';
import { SwitchWorkspaceGateModal } from './SwitchWorkspaceGateModal';

interface LoginViewProps {
  onLoggedIn: (response: LoginResponse) => void;
  desktopStatus?: DesktopRuntimeStatus | null;
  onDesktopStatusChanged?: (next: DesktopRuntimeStatus) => void;
}

const PHARMACY_DEMO_OPERATORS = [
  {
    tenantSlug: 'kenish-medico',
    username: 'admin',
    password: 'admin123',
    pin: '1111',
    role: 'Admin',
    defaultTerminal: 'Counter-1',
  },
  {
    tenantSlug: 'kenish-medico',
    username: 'pharmacist',
    password: 'pharma123',
    pin: '2222',
    role: 'Pharmacist',
    defaultTerminal: 'Data-Entry-1',
  },
  {
    tenantSlug: 'kenish-medico',
    username: 'cashier',
    password: 'cash123',
    pin: '3333',
    role: 'Cashier',
    defaultTerminal: 'Counter-2',
  },
];

export const LoginView: React.FC<LoginViewProps> = ({
  onLoggedIn,
  desktopStatus,
  onDesktopStatusChanged,
}) => {
  const [boundWorkspace, setBoundWorkspace] = useState<BoundWorkspaceConfig | null>(() =>
    getBoundWorkspace()
  );
  const [entryMode, setEntryMode] = useState<'signin' | 'register'>('signin');
  const [showDesktopModal, setShowDesktopModal] = useState(false);
  const [showLanBindModal, setShowLanBindModal] = useState(false);
  const [showUnbindGate, setShowUnbindGate] = useState(false);
  const [showForgotModal, setShowForgotModal] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const [branding, setBranding] = useState<WorkspaceBrandingDto | null>(null);
  const [tenantSlug, setTenantSlug] = useState(() => boundWorkspace?.tenantSlug ?? '');
  const [username, setUsername] = useState('');
  const [authMode, setAuthMode] = useState<'password' | 'pin'>('password');
  const [password, setPassword] = useState('');
  const [pin, setPin] = useState('');
  const [terminalCode, setTerminalCode] = useState(
    () => boundWorkspace?.defaultTerminalCode ?? 'Counter-1'
  );
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const loadWorkspaceContext = useCallback(
    async (slug: string, currentTerminal?: string) => {
      const cleanSlug = slug.trim().toLowerCase();
      if (!cleanSlug || cleanSlug === 'platform' || cleanSlug === 'pharmaflow-platform') {
        setBranding(null);
        return;
      }
      try {
        const fetched = await pharmaApi.getWorkspaceBranding(cleanSlug);
        setBranding(fetched);
        if (fetched.activeTerminals.length > 0) {
          const target = currentTerminal || terminalCode;
          if (!fetched.activeTerminals.some((t) => t.code === target)) {
            setTerminalCode(fetched.defaultTerminalCode || fetched.activeTerminals[0].code);
          }
        }
        if (getBoundWorkspace()?.tenantSlug === fetched.tenantSlug) {
          const updated = bindWorkspaceFromBranding(fetched, {
            terminalCode: currentTerminal || getBoundWorkspace()?.defaultTerminalCode,
            connectionMode: getBoundWorkspace()?.connectionMode,
            serverUrl: getBoundWorkspace()?.serverUrl,
          });
          setBoundWorkspace(updated);
        }
      } catch {
        setBranding(null);
      }
    },
    [terminalCode]
  );

  useEffect(() => {
    const slugToFetch = boundWorkspace?.tenantSlug || tenantSlug;
    if (slugToFetch) {
      void loadWorkspaceContext(slugToFetch, boundWorkspace?.defaultTerminalCode);
    }
  }, [boundWorkspace?.tenantSlug, desktopStatus?.state, desktopStatus?.serverUrl]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const effectiveSlug = boundWorkspace?.tenantSlug || tenantSlug.trim() || undefined;
      const response = await pharmaApi.login({
        username: username.trim(),
        password: authMode === 'password' ? password : undefined,
        pin: authMode === 'pin' ? pin.trim() : undefined,
        terminalCode,
        tenantSlug: effectiveSlug,
      });

      if (response.user.role === 'SUPER_ADMIN') {
        setError(
          'Super-Admin accounts must sign in using the dedicated NepalPharma Control app.'
        );
        return;
      }

      const bound = bindWorkspaceFromLogin(response, {
        connectionMode: desktopStatus?.mode,
        serverUrl: desktopStatus?.serverUrl,
      });
      if (bound) {
        setBoundWorkspace(bound);
      }
      onLoggedIn(response);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Unable to reach NepalPharma server.');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleRegisteredWorkspace = (res: LoginResponse) => {
    const bound = bindWorkspaceFromLogin(res, {
      connectionMode: desktopStatus?.mode ?? 'STANDALONE',
      serverUrl: desktopStatus?.serverUrl,
    });
    if (bound) {
      setBoundWorkspace(bound);
    }
    onLoggedIn(res);
  };

  const handleUnbindConfirmed = () => {
    clearBoundWorkspace();
    setBoundWorkspace(null);
    setBranding(null);
    setTenantSlug('');
    setUsername('');
    setPassword('');
    setPin('');
    setTerminalCode('Counter-1');
    setNotice('Workspace unbound from this workstation. Register or link a pharmacy below.');
  };

  const applyDemoPreset = (preset: {
    tenantSlug: string;
    username: string;
    password: string;
    pin: string;
    defaultTerminal: string;
  }) => {
    setEntryMode('signin');
    setTenantSlug(preset.tenantSlug);
    setUsername(preset.username);
    setPassword(preset.password);
    setPin(preset.pin);
    setTerminalCode(preset.defaultTerminal);
    setError(null);
    void loadWorkspaceContext(preset.tenantSlug, preset.defaultTerminal);
  };

  const displayName =
    branding?.pharmacyDisplayName || boundWorkspace?.pharmacyDisplayName || 'NepalPharma';
  const displayTagline =
    branding?.tagline || boundWorkspace?.tagline || 'Clinical Pharmacy Point-of-Sale & Inventory';
  const displayLogo =
    entryMode === 'register'
      ? '/logo.svg'
      : branding?.logoUrl || boundWorkspace?.logoUrl || '/logo.svg';
  const terminalOptions: PublicTerminalOptionDto[] = branding?.activeTerminals ?? [];

  return (
    <div className="min-h-screen overflow-y-auto py-8 px-4 bg-[#F8FAFC] flex flex-col items-center justify-start sm:justify-center">
      <div
        className={`my-auto w-full shrink-0 ${
          entryMode === 'register' ? 'max-w-[600px]' : 'max-w-[480px]'
        } bg-white border border-[#E2E8F0] rounded-lg p-6 sm:p-7`}
      >
        <div className="flex flex-col items-center text-center mb-5">
          <StoreLogo
            logoUrl={displayLogo}
            storeName={displayName}
            size={76}
            className="mb-3"
          />
          <h1 className="text-xl font-semibold text-[#0F172A] tracking-tight">
            {entryMode === 'register'
              ? 'Onboard Your Pharmacy'
              : boundWorkspace
                ? displayName
                : 'Welcome to NepalPharma'}
          </h1>
          <p className="text-xs text-[#64748B] mt-1">
            {entryMode === 'register'
              ? 'Instant isolated workspace provisioning · Auto Counter-1 terminal'
              : boundWorkspace
                ? displayTagline
                : 'Provision this counter workstation or sign in to an existing pharmacy workspace'}
          </p>
          {boundWorkspace && entryMode === 'signin' && (
            <span className="mt-1.5 inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-[#F0FDFA] border border-[#99F6E4] text-[11px] font-mono-num font-semibold text-[#0F766E]">
              @{boundWorkspace.tenantSlug}
            </span>
          )}
        </div>

        {/* Desktop Runtime Connection Bar (macOS App Only) */}
        {desktopStatus && (
          <div
            className={`mb-4 px-3 py-2 rounded-md border text-[11px] flex items-center justify-between gap-2 ${
              desktopStatus.state === 'ERROR'
                ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                : desktopStatus.state === 'STARTING'
                  ? 'bg-[#FFFBEB] border-[#FDE68A] text-[#B45309]'
                  : 'bg-[#F8FAFC] border-[#E2E8F0] text-[#334155]'
            }`}
          >
            <div className="flex items-center gap-2 min-w-0">
              <Server className="w-3.5 h-3.5 shrink-0 text-[#0F766E]" />
              <div className="truncate font-mono-num">
                {desktopStatus.mode === 'STANDALONE'
                  ? desktopStatus.state === 'READY'
                    ? `Host :${desktopStatus.backendPort ?? 18080} · PG Ready`
                    : desktopStatus.message
                  : `LAN Client -> ${desktopStatus.serverUrl}`}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setShowDesktopModal(true)}
              className="shrink-0 inline-flex items-center gap-1 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[#0F172A] font-sans font-medium cursor-pointer"
            >
              <Lock className="w-2.5 h-2.5 text-[#0F766E]" />
              <span>Mode / LAN</span>
            </button>
          </div>
        )}

        {/* First-Time Unprovisioned Launch State: Workspace Setup Choice */}
        {!boundWorkspace && entryMode === 'signin' && (
          <div className="mb-5 space-y-2">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-[#475569]">
              First-Time Counter Setup
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              <button
                type="button"
                onClick={() => {
                  setEntryMode('register');
                  setError(null);
                }}
                className="text-left p-3 rounded-lg border border-[#99F6E4] bg-[#F0FDFA] hover:bg-[#CCFBF1] transition-colors cursor-pointer space-y-1"
              >
                <div className="flex items-center gap-1.5 text-xs font-semibold text-[#0F766E]">
                  <Sparkles className="w-3.5 h-3.5 shrink-0" />
                  <span>Register New Pharmacy</span>
                </div>
                <div className="text-[11px] text-[#475569]">
                  Set up as Main Counter Server &amp; bind this pharmacy
                </div>
              </button>

              <button
                type="button"
                onClick={() => {
                  setError(null);
                  setShowLanBindModal(true);
                }}
                className="text-left p-3 rounded-lg border border-[#CBD5E1] bg-[#F8FAFC] hover:border-[#0F766E] hover:bg-white transition-colors cursor-pointer space-y-1"
              >
                <div className="flex items-center gap-1.5 text-xs font-semibold text-[#0F172A]">
                  <Network className="w-3.5 h-3.5 text-[#0F766E] shrink-0" />
                  <span>Connect LAN Counter</span>
                </div>
                <div className="text-[11px] text-[#475569]">
                  Link to Main Counter IP, sync branding &amp; bind terminal
                </div>
              </button>
            </div>
          </div>
        )}

        {/* Mode Switcher when in Register mode */}
        {entryMode === 'register' && (
          <div className="grid grid-cols-2 gap-1 p-1 rounded-md bg-[#F1F5F9] border border-[#E2E8F0] mb-5 text-xs font-medium">
            <button
              type="button"
              onClick={() => {
                setEntryMode('signin');
                setError(null);
              }}
              className="py-1.5 px-3 rounded text-[#64748B] hover:text-[#0F172A] transition-colors cursor-pointer inline-flex items-center justify-center gap-1.5"
            >
              <Monitor className="w-3.5 h-3.5 text-[#0F766E]" />
              <span>Back to Sign In</span>
            </button>
            <div className="py-1.5 px-3 rounded bg-white text-[#0F172A] border border-[#E2E8F0] inline-flex items-center justify-center gap-1.5">
              <UserPlus className="w-3.5 h-3.5 text-[#0F766E]" />
              <span>4-Step Registration</span>
            </div>
          </div>
        )}

        {notice && (
          <div className="mb-4 px-3 py-2 rounded border border-[#A7F3D0] bg-[#ECFDF5] text-xs font-medium text-[#047857]">
            {notice}
          </div>
        )}

        {error && (
          <div className="mb-4 px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-xs font-medium text-[#B91C1C]">
            {error}
          </div>
        )}

        {entryMode === 'register' ? (
          <RegistrationWizard
            disabled={desktopStatus?.state === 'STARTING'}
            onRegistered={handleRegisteredWorkspace}
            onError={setError}
          />
        ) : (
          <>
            <form onSubmit={handleSubmit} className="space-y-4">
              {!boundWorkspace && (
                <div>
                  <div className="flex items-center justify-between mb-1">
                    <label className="block text-xs font-medium text-[#334155]">
                      Pharmacy Workspace Slug
                    </label>
                    <span className="text-[10px] font-mono-num text-[#64748B]">
                      Optional if username is unique
                    </span>
                  </div>
                  <div className="relative">
                    <Building2 className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
                    <input
                      type="text"
                      value={tenantSlug}
                      onChange={(e) => setTenantSlug(e.target.value)}
                      onBlur={(e) => void loadWorkspaceContext(e.target.value)}
                      className="w-full pl-9 pr-3 py-2 text-sm font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                      placeholder="your-pharmacy-slug"
                    />
                  </div>
                </div>
              )}

              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">
                  Username or Email
                </label>
                <div className="relative">
                  <User className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
                  <input
                    type="text"
                    value={username}
                    onChange={(e) => setUsername(e.target.value)}
                    required
                    autoFocus
                    className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                    placeholder="Enter operator username or email"
                  />
                </div>
              </div>

              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="text-xs font-medium text-[#334155]">
                    {authMode === 'password' ? 'Password' : 'Quick PIN'}
                  </label>
                  <div className="flex items-center gap-3">
                    <button
                      type="button"
                      onClick={() => setShowForgotModal(true)}
                      className="text-[11px] font-medium text-[#64748B] hover:text-[#0F766E] hover:underline cursor-pointer"
                    >
                      Forgot Admin Password / PIN?
                    </button>
                    <button
                      type="button"
                      onClick={() => setAuthMode(authMode === 'password' ? 'pin' : 'password')}
                      className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                    >
                      Use {authMode === 'password' ? '4-Digit Quick PIN' : 'Password'}
                    </button>
                  </div>
                </div>
                {authMode === 'password' ? (
                  <div className="relative">
                    <Lock className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
                    <input
                      type="password"
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      required
                      className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                      placeholder="Enter password"
                    />
                  </div>
                ) : (
                  <div className="relative">
                    <KeyRound className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
                    <input
                      type="password"
                      inputMode="numeric"
                      value={pin}
                      onChange={(e) => setPin(e.target.value)}
                      required
                      maxLength={10}
                      className="w-full pl-9 pr-3 py-2 text-sm font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                      placeholder="Enter 4-digit PIN"
                    />
                  </div>
                )}
              </div>

              <div>
                <label className="block text-xs font-medium text-[#334155] mb-1">
                  Active Counter Terminal
                </label>
                <div className="relative">
                  <Monitor className="w-4 h-4 text-[#94A3B8] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <select
                    value={terminalCode}
                    onChange={(e) => setTerminalCode(e.target.value)}
                    className="w-full appearance-none pl-10 pr-9 py-2 text-sm bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                  >
                    {terminalOptions.length > 0 ? (
                      terminalOptions.map((t) => (
                        <option key={t.code} value={t.code}>
                          {t.displayName || t.name} ({t.code})
                        </option>
                      ))
                    ) : (
                      <>
                        <option value="Counter-1">Counter-1 — Main POS Counter</option>
                        <option value="Counter-2">Counter-2 — Express POS Counter</option>
                        <option value="Data-Entry-1">Data-Entry-1 — Backoffice Stock Desk</option>
                      </>
                    )}
                  </select>
                  <ChevronDown className="w-4 h-4 text-[#94A3B8] absolute right-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                </div>
              </div>

              <button
                type="submit"
                disabled={loading || desktopStatus?.state === 'STARTING'}
                className="w-full py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-sm font-medium rounded-md transition-colors cursor-pointer"
              >
                {desktopStatus?.state === 'STARTING'
                  ? 'Booting Local Server...'
                  : loading
                    ? 'Signing in...'
                    : 'Sign In to Terminal'}
              </button>
            </form>

            {boundWorkspace && (
              <div className="mt-4 pt-3 border-t border-[#E2E8F0] flex items-center justify-center">
                <button
                  type="button"
                  onClick={() => setShowUnbindGate(true)}
                  className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#64748B] hover:text-[#B91C1C] hover:underline cursor-pointer"
                >
                  <Unlink className="w-3 h-3" />
                  <span>Switch / Unbind Pharmacy Workspace</span>
                </button>
              </div>
            )}

            {/* Strictly Local Dev Demo Shortcuts (excluded in default production builds) */}
            {SHOW_DEMO_SHORTCUTS && (
              <div className="mt-5 pt-4 border-t border-[#E2E8F0] space-y-2">
                <div className="text-[11px] font-medium text-[#64748B] uppercase tracking-wider">
                  Local Dev Operators (Kenish Medico)
                </div>
                <div className="grid grid-cols-3 gap-2">
                  {PHARMACY_DEMO_OPERATORS.map((demo) => (
                    <button
                      key={demo.username}
                      type="button"
                      onClick={() => applyDemoPreset(demo)}
                      className={`text-left px-2.5 py-2 rounded border text-xs transition-colors cursor-pointer ${
                        username === demo.username && tenantSlug === demo.tenantSlug
                          ? 'border-[#0F766E] bg-[#F0FDFA]'
                          : 'border-[#E2E8F0] bg-[#F8FAFC] hover:border-[#CBD5E1]'
                      }`}
                    >
                      <div className="font-semibold text-[#0F172A]">{demo.role}</div>
                      <div className="font-mono-num text-[11px] text-[#475569]">{demo.username}</div>
                      <div className="font-mono-num text-[10px] text-[#64748B]">PIN {demo.pin}</div>
                    </button>
                  ))}
                </div>
              </div>
            )}
          </>
        )}
      </div>

      {showDesktopModal && desktopStatus && (
        <DesktopConnectionModal
          status={desktopStatus}
          isAuthenticated={false}
          tenantSlug={boundWorkspace?.tenantSlug || tenantSlug}
          onStatusChanged={(next) => {
            onDesktopStatusChanged?.(next);
          }}
          onClose={() => setShowDesktopModal(false)}
        />
      )}

      {showLanBindModal && (
        <LanBindCounterModal
          onBound={(bound, fetchedBranding, nextStatus) => {
            setBoundWorkspace(bound);
            setBranding(fetchedBranding);
            setTenantSlug(bound.tenantSlug);
            setTerminalCode(bound.defaultTerminalCode);
            setNotice(`Bound counter ${bound.defaultTerminalCode} to ${bound.pharmacyDisplayName}.`);
            if (nextStatus) {
              onDesktopStatusChanged?.(nextStatus);
            }
          }}
          onClose={() => setShowLanBindModal(false)}
        />
      )}

      {showUnbindGate && boundWorkspace && (
        <SwitchWorkspaceGateModal
          tenantSlug={boundWorkspace.tenantSlug}
          pharmacyName={displayName}
          onUnlockedUnbind={handleUnbindConfirmed}
          onClose={() => setShowUnbindGate(false)}
        />
      )}

      {showForgotModal && (
        <ForgotAdminPasswordModal
          defaultTenantSlug={boundWorkspace?.tenantSlug || tenantSlug}
          onClose={() => setShowForgotModal(false)}
          onRecovered={(msg) => {
            setError(null);
            setNotice(msg);
          }}
        />
      )}
    </div>
  );
};
