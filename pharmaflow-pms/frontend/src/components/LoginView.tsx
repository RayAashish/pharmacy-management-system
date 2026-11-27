import React, { useEffect, useState } from 'react';
import { KeyRound, Lock, Monitor, User } from 'lucide-react';
import { BrandLogo } from './BrandLogo';
import { pharmaApi } from '../services/pharmaApi';
import { LoginResponse, PublicStoreProfileDto, TerminalDto } from '../types';
import { ApiError } from '../platform/apiClient';

interface LoginViewProps {
  onLoggedIn: (response: LoginResponse) => void;
}

const DEMO_ACCOUNTS = [
  { username: 'admin', password: 'admin123', pin: '1111', role: 'Admin', defaultTerminal: 'Counter-1' },
  { username: 'pharmacist', password: 'pharma123', pin: '2222', role: 'Pharmacist', defaultTerminal: 'Data-Entry-1' },
  { username: 'cashier', password: 'cash123', pin: '3333', role: 'Cashier', defaultTerminal: 'Counter-2' },
];

export const LoginView: React.FC<LoginViewProps> = ({ onLoggedIn }) => {
  const [profile, setProfile] = useState<PublicStoreProfileDto | null>(null);
  const [terminals, setTerminals] = useState<TerminalDto[]>([]);
  const [username, setUsername] = useState('admin');
  const [authMode, setAuthMode] = useState<'password' | 'pin'>('password');
  const [password, setPassword] = useState('admin123');
  const [pin, setPin] = useState('');
  const [terminalCode, setTerminalCode] = useState('Counter-1');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    void Promise.all([
      pharmaApi.getPublicProfile().then(setProfile).catch(() => null),
      pharmaApi
        .getPublicTerminals()
        .then((list) => {
          setTerminals(list);
          if (list.length > 0 && !list.some((t) => t.code === terminalCode)) {
            setTerminalCode(list[0].code);
          }
        })
        .catch(() => null),
    ]);
  }, []);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const response = await pharmaApi.login({
        username: username.trim(),
        password: authMode === 'password' ? password : undefined,
        pin: authMode === 'pin' ? pin.trim() : undefined,
        terminalCode,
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

  const applyDemo = (demo: (typeof DEMO_ACCOUNTS)[number]) => {
    setUsername(demo.username);
    setPassword(demo.password);
    setPin(demo.pin);
    setTerminalCode(demo.defaultTerminal);
    setError(null);
  };

  return (
    <div className="min-h-screen bg-[#F8FAFC] flex items-center justify-center p-4">
      <div className="w-full max-w-[440px] bg-white border border-[#E2E8F0] rounded-lg p-6 sm:p-8">
        <div className="flex flex-col items-center text-center mb-6">
          <BrandLogo size={96} className="mb-4" />
          <h1 className="text-xl font-semibold text-[#0F172A] tracking-tight">
            {profile?.storeName ?? 'PharmaFlow'}
          </h1>
          <p className="text-xs text-[#64748B] mt-1">
            {profile?.tagline || 'Clinical Pharmacy Point-of-Sale & Inventory'}
          </p>
        </div>

        {error && (
          <div className="mb-4 px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-xs font-medium text-[#B91C1C]">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Username</label>
            <div className="relative">
              <User className="w-4 h-4 text-[#94A3B8] absolute left-3 top-2.5" />
              <input
                type="text"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                required
                autoFocus
                className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                placeholder="Enter username"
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

          <div>
            <label className="block text-xs font-medium text-[#334155] mb-1">Active Terminal</label>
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
                      {t.code} — {t.name}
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

          <button
            type="submit"
            disabled={loading}
            className="w-full py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-60 text-white text-sm font-medium rounded-md transition-colors cursor-pointer"
          >
            {loading ? 'Signing in...' : 'Sign In to Terminal'}
          </button>
        </form>

        {/* Quick Demo Credential Selector */}
        <div className="mt-6 pt-5 border-t border-[#E2E8F0]">
          <div className="text-[11px] font-medium text-[#64748B] uppercase tracking-wider mb-2">
            Demo Operator Presets
          </div>
          <div className="grid grid-cols-3 gap-2">
            {DEMO_ACCOUNTS.map((demo) => (
              <button
                key={demo.username}
                type="button"
                onClick={() => applyDemo(demo)}
                className={`text-left px-2.5 py-2 rounded border text-xs transition-colors cursor-pointer ${
                  username === demo.username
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
      </div>
    </div>
  );
};
