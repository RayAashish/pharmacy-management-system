import React, { useCallback, useEffect, useState } from 'react';
import { Building2, KeyRound, Lock, Monitor, Server, User, UserPlus } from 'lucide-react';
import { BrandLogo } from './BrandLogo';
import { DesktopConnectionModal } from './DesktopConnectionModal';
import { pharmaApi } from '../services/pharmaApi';
import {
  CalendarMode,
  LoginResponse,
  PaperSize,
  PublicStoreProfileDto,
  TerminalDto,
} from '../types';
import { ApiError } from '../platform/apiClient';
import { DesktopRuntimeStatus } from '../platform/tauriBridge';

interface LoginViewProps {
  onLoggedIn: (response: LoginResponse) => void;
  desktopStatus?: DesktopRuntimeStatus | null;
  onDesktopStatusChanged?: (next: DesktopRuntimeStatus) => void;
}

const DEMO_ACCOUNTS = [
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

const SAAS_DEMO_ACCOUNTS = [
  {
    tenantSlug: 'everest-care',
    username: 'everest_admin',
    password: 'admin123',
    pin: '4444',
    label: 'Everest Care Admin',
    sublabel: '@everest-care · PIN 4444',
    defaultTerminal: 'Counter-1',
  },
  {
    tenantSlug: 'pharmaflow-platform',
    username: 'superadmin@pharmaflow.io',
    password: 'Super@123',
    pin: '',
    label: 'Platform Super Admin',
    sublabel: '@pharmaflow-platform · SaaS Control',
    defaultTerminal: 'Platform-Console',
  },
];

export const LoginView: React.FC<LoginViewProps> = ({
  onLoggedIn,
  desktopStatus,
  onDesktopStatusChanged,
}) => {
  const [entryMode, setEntryMode] = useState<'signin' | 'register'>('signin');
  const [showDesktopModal, setShowDesktopModal] = useState(false);
  const [profile, setProfile] = useState<PublicStoreProfileDto | null>(null);
  const [terminals, setTerminals] = useState<TerminalDto[]>([]);
  const [tenantSlug, setTenantSlug] = useState('kenish-medico');
  const [username, setUsername] = useState('admin');
  const [authMode, setAuthMode] = useState<'password' | 'pin'>('password');
  const [password, setPassword] = useState('admin123');
  const [pin, setPin] = useState('');
  const [terminalCode, setTerminalCode] = useState('Counter-1');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  // Self-serve pharmacy onboarding state
  const [regForm, setRegForm] = useState({
    pharmacyName: '',
    ownerName: '',
    username: '',
    email: '',
    password: '',
    quickPin: '',
    drugLicenseNo: '',
    taxId: '',
    address: '',
    phone: '',
    currencySymbol: 'Rs',
    calendarMode: 'AD_ONLY' as CalendarMode,
    receiptPaperSize: '80MM' as PaperSize,
  });

  const isPlatformSlug = (slug: string) => {
    const clean = slug.trim().toLowerCase();
    return clean === 'platform' || clean === 'pharmaflow-platform';
  };

  const loadWorkspaceContext = useCallback(async (slug: string) => {
    const cleanSlug = slug.trim();
    if (!cleanSlug || isPlatformSlug(cleanSlug)) {
      setProfile(null);
      setTerminals([]);
      return;
    }
    const [prof, terms] = await Promise.all([
      pharmaApi.getPublicProfile(cleanSlug).catch(() => null),
      pharmaApi.getPublicTerminals(cleanSlug).catch(() => []),
    ]);
    setProfile(prof);
    setTerminals(terms);
    if (terms.length > 0 && !terms.some((t) => t.code === terminalCode)) {
      setTerminalCode(terms[0].code);
    }
  }, [terminalCode]);

  useEffect(() => {
    void loadWorkspaceContext(tenantSlug);
  }, [desktopStatus?.state, desktopStatus?.serverUrl]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const response = await pharmaApi.login({
        username: username.trim(),
        password: authMode === 'password' ? password : undefined,
        pin: authMode === 'pin' ? pin.trim() : undefined,
        terminalCode: isPlatformSlug(tenantSlug) ? undefined : terminalCode,
        tenantSlug: tenantSlug.trim() || undefined,
      });
      onLoggedIn(response);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Unable to reach PharmaFlow server.');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleRegisterSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const response = await pharmaApi.registerPharmacy({
        ...regForm,
        pharmacyName: regForm.pharmacyName.trim(),
        ownerName: regForm.ownerName.trim(),
        username: regForm.username.trim(),
        email: regForm.email.trim(),
        quickPin: regForm.quickPin.trim() ? regForm.quickPin.trim() : null,
        drugLicenseNo: regForm.drugLicenseNo.trim(),
        taxId: regForm.taxId.trim(),
        address: regForm.address.trim(),
        phone: regForm.phone.trim(),
        currencySymbol: regForm.currencySymbol.trim() || 'Rs',
      });
      onLoggedIn(response);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Unable to register pharmacy workspace.');
      }
    } finally {
      setLoading(false);
    }
  };

  const applyPreset = (preset: {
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
    if (!preset.pin && authMode === 'pin') {
      setAuthMode('password');
    }
    setTerminalCode(preset.defaultTerminal);
    setError(null);
    void loadWorkspaceContext(preset.tenantSlug);
  };

  const isPlatformMode = isPlatformSlug(tenantSlug);

  return (
    <div className="min-h-screen bg-[#F8FAFC] flex items-center justify-center p-4">
      <div
        className={`w-full ${
          entryMode === 'register' ? 'max-w-[560px]' : 'max-w-[460px]'
        } bg-white border border-[#E2E8F0] rounded-lg p-6 sm:p-7`}
      >
        <div className="flex flex-col items-center text-center mb-5">
          <BrandLogo size={76} className="mb-3" />
          <h1 className="text-xl font-semibold text-[#0F172A] tracking-tight">
            {entryMode === 'register'
              ? 'Onboard Your Pharmacy'
              : isPlatformMode
                ? 'PharmaFlow Platform Control'
                : (profile?.storeName ?? 'PharmaFlow')}
          </h1>
          <p className="text-xs text-[#64748B] mt-1">
            {entryMode === 'register'
              ? 'Instant isolated workspace provisioning · Auto Counter-1 terminal'
              : isPlatformMode
                ? 'Multi-Tenant SaaS Control Plane · Zero-Trust Tenant Directory'
                : (profile?.tagline || 'Clinical Pharmacy Point-of-Sale & Inventory')}
          </p>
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
              className="shrink-0 px-2 py-0.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] text-[#0F172A] font-sans font-medium cursor-pointer"
            >
              Mode / LAN
            </button>
          </div>
        )}

        {/* Mode Switcher */}
        <div className="grid grid-cols-2 gap-1 p-1 rounded-md bg-[#F1F5F9] border border-[#E2E8F0] mb-5 text-xs font-medium">
          <button
            type="button"
            onClick={() => {
              setEntryMode('signin');
              setError(null);
            }}
            className={`py-1.5 px-3 rounded transition-colors cursor-pointer inline-flex items-center justify-center gap-1.5 ${
              entryMode === 'signin'
                ? 'bg-white text-[#0F172A] border border-[#E2E8F0]'
                : 'text-[#64748B] hover:text-[#0F172A]'
            }`}
          >
            <Monitor className="w-3.5 h-3.5 text-[#0F766E]" />
            <span>Sign In</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setEntryMode('register');
              setError(null);
            }}
            className={`py-1.5 px-3 rounded transition-colors cursor-pointer inline-flex items-center justify-center gap-1.5 ${
              entryMode === 'register'
                ? 'bg-white text-[#0F172A] border border-[#E2E8F0]'
                : 'text-[#64748B] hover:text-[#0F172A]'
            }`}
          >
            <UserPlus className="w-3.5 h-3.5 text-[#0F766E]" />
            <span>Register New Pharmacy</span>
          </button>
        </div>

        {error && (
          <div className="mb-4 px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-xs font-medium text-[#B91C1C]">
            {error}
          </div>
        )}

        {entryMode === 'register' ? (
          <form onSubmit={handleRegisterSubmit} className="space-y-3 text-xs">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block font-medium text-[#334155] mb-1">Pharmacy Name *</label>
                <input
                  type="text"
                  required
                  value={regForm.pharmacyName}
                  onChange={(e) => setRegForm({ ...regForm, pharmacyName: e.target.value })}
                  placeholder="Himalayan Meds"
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Owner Full Name *</label>
                <input
                  type="text"
                  required
                  value={regForm.ownerName}
                  onChange={(e) => setRegForm({ ...regForm, ownerName: e.target.value })}
                  placeholder="Dr. Sita Sharma"
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Admin Username *</label>
                <input
                  type="text"
                  required
                  minLength={3}
                  value={regForm.username}
                  onChange={(e) => setRegForm({ ...regForm, username: e.target.value })}
                  placeholder="sita_admin"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Work Email *</label>
                <input
                  type="email"
                  required
                  value={regForm.email}
                  onChange={(e) => setRegForm({ ...regForm, email: e.target.value })}
                  placeholder="owner@pharmacy.com"
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Password *</label>
                <input
                  type="password"
                  required
                  minLength={4}
                  value={regForm.password}
                  onChange={(e) => setRegForm({ ...regForm, password: e.target.value })}
                  placeholder="Min 4 chars"
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Quick POS PIN (Optional)</label>
                <input
                  type="text"
                  inputMode="numeric"
                  maxLength={10}
                  value={regForm.quickPin}
                  onChange={(e) => setRegForm({ ...regForm, quickPin: e.target.value })}
                  placeholder="e.g. 5566"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Drug License No *</label>
                <input
                  type="text"
                  required
                  value={regForm.drugLicenseNo}
                  onChange={(e) => setRegForm({ ...regForm, drugLicenseNo: e.target.value })}
                  placeholder="DDA-98412"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Tax / VAT / PAN ID *</label>
                <input
                  type="text"
                  required
                  value={regForm.taxId}
                  onChange={(e) => setRegForm({ ...regForm, taxId: e.target.value })}
                  placeholder="PAN-30192831"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Phone Number *</label>
                <input
                  type="text"
                  required
                  value={regForm.phone}
                  onChange={(e) => setRegForm({ ...regForm, phone: e.target.value })}
                  placeholder="+977 9800000000"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Currency Symbol *</label>
                <input
                  type="text"
                  required
                  maxLength={12}
                  value={regForm.currencySymbol}
                  onChange={(e) => setRegForm({ ...regForm, currencySymbol: e.target.value })}
                  placeholder="Rs / $ / ₹"
                  className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div className="sm:col-span-2">
                <label className="block font-medium text-[#334155] mb-1">Store Address *</label>
                <input
                  type="text"
                  required
                  value={regForm.address}
                  onChange={(e) => setRegForm({ ...regForm, address: e.target.value })}
                  placeholder="Street, City, Postal Code"
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Calendar Mode *</label>
                <select
                  value={regForm.calendarMode}
                  onChange={(e) =>
                    setRegForm({ ...regForm, calendarMode: e.target.value as CalendarMode })
                  }
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                >
                  <option value="AD_ONLY">AD Only (Gregorian)</option>
                  <option value="BS_AND_AD">BS + AD Dual Calendar</option>
                </select>
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Receipt Paper *</label>
                <select
                  value={regForm.receiptPaperSize}
                  onChange={(e) =>
                    setRegForm({ ...regForm, receiptPaperSize: e.target.value as PaperSize })
                  }
                  className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                >
                  <option value="80MM">80mm Thermal</option>
                  <option value="58MM">58mm Compact</option>
                  <option value="A4">A4 Full Invoice</option>
                </select>
              </div>
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full mt-2 py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-sm font-medium rounded-md transition-colors cursor-pointer"
            >
              {loading ? 'Provisioning Workspace...' : 'Create Pharmacy & Launch POS'}
            </button>
          </form>
        ) : (
          <>
            <form onSubmit={handleSubmit} className="space-y-4">
              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="block text-xs font-medium text-[#334155]">
                    Workspace Slug (Optional)
                  </label>
                  <span className="text-[10px] font-mono-num text-[#64748B]">
                    e.g. kenish-medico, everest-care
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
                    placeholder="kenish-medico"
                  />
                </div>
              </div>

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
                    placeholder="Enter username or email"
                  />
                </div>
              </div>

              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="text-xs font-medium text-[#334155]">
                    {authMode === 'password' ? 'Password' : 'Quick PIN'}
                  </label>
                  <button
                    type="button"
                    onClick={() => setAuthMode(authMode === 'password' ? 'pin' : 'password')}
                    className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                  >
                    Use {authMode === 'password' ? '4-Digit Quick PIN' : 'Password'}
                  </button>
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

              {!isPlatformMode && (
                <div>
                  <label className="block text-xs font-medium text-[#334155] mb-1">
                    Active Terminal
                  </label>
                  <div className="relative">
                    <Monitor className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
                    <select
                      value={terminalCode}
                      onChange={(e) => setTerminalCode(e.target.value)}
                      className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                    >
                      {terminals.length > 0 ? (
                        terminals.map((t) => (
                          <option key={t.code} value={t.code}>
                            {t.displayName || t.name} ({t.code})
                          </option>
                        ))
                      ) : (
                        <>
                          <option value="Counter-1">Counter-1 — Front POS Counter 1</option>
                          <option value="Counter-2">Counter-2 — Express POS Counter 2</option>
                          <option value="Data-Entry-1">Data-Entry-1 — Backoffice Stock Desk 1</option>
                        </>
                      )}
                    </select>
                  </div>
                </div>
              )}

              <button
                type="submit"
                disabled={loading || desktopStatus?.state === 'STARTING'}
                className="w-full py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-sm font-medium rounded-md transition-colors cursor-pointer"
              >
                {desktopStatus?.state === 'STARTING'
                  ? 'Booting Local Server...'
                  : loading
                    ? 'Signing in...'
                    : isPlatformMode
                      ? 'Open SaaS Control Plane'
                      : 'Sign In to Terminal'}
              </button>
            </form>

            {/* Quick Demo Credential Selector */}
            <div className="mt-5 pt-4 border-t border-[#E2E8F0] space-y-3">
              <div>
                <div className="text-[11px] font-medium text-[#64748B] uppercase tracking-wider mb-2">
                  Kenish Medico Demo Operators
                </div>
                <div className="grid grid-cols-3 gap-2">
                  {DEMO_ACCOUNTS.map((demo) => (
                    <button
                      key={demo.username}
                      type="button"
                      onClick={() => applyPreset(demo)}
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

              <div>
                <div className="text-[11px] font-medium text-[#64748B] uppercase tracking-wider mb-1.5">
                  Multi-Tenant SaaS & Control Plane
                </div>
                <div className="grid grid-cols-2 gap-2">
                  {SAAS_DEMO_ACCOUNTS.map((preset) => (
                    <button
                      key={preset.username}
                      type="button"
                      onClick={() => applyPreset(preset)}
                      className={`text-left px-2.5 py-2 rounded border text-xs transition-colors cursor-pointer ${
                        username === preset.username
                          ? 'border-[#0F766E] bg-[#F0FDFA]'
                          : 'border-[#E2E8F0] bg-[#F8FAFC] hover:border-[#CBD5E1]'
                      }`}
                    >
                      <div className="font-semibold text-[#0F172A]">{preset.label}</div>
                      <div className="font-mono-num text-[10px] text-[#475569] truncate">
                        {preset.sublabel}
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </>
        )}
      </div>

      {showDesktopModal && desktopStatus && (
        <DesktopConnectionModal
          status={desktopStatus}
          onStatusChanged={(next) => {
            onDesktopStatusChanged?.(next);
          }}
          onClose={() => setShowDesktopModal(false)}
        />
      )}
    </div>
  );
};
