import React, { useEffect, useState } from 'react';
import {
  ArrowLeft,
  KeyRound,
  Lock,
  Mail,
  ShieldCheck,
  Smartphone,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { isTauriRuntime } from '../platform/tauriBridge';
import { pharmaApi } from '../services/pharmaApi';
import type { LoginResponse, PlatformLoginStep1Response } from '../types';
import { PlatformEndpointPopover } from './PlatformEndpointPopover';
import { StoreLogo } from './StoreLogo';

interface PlatformLoginViewProps {
  onLoggedIn: (response: LoginResponse) => void;
}

export const PlatformLoginView: React.FC<PlatformLoginViewProps> = ({ onLoggedIn }) => {
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [challenge, setChallenge] = useState<PlatformLoginStep1Response | null>(null);
  const [otp, setOtp] = useState('');
  const [cooldown, setCooldown] = useState(0);
  const [expiryLeft, setExpiryLeft] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [endpointHint, setEndpointHint] = useState('');

  useEffect(() => {
    if (!challenge) return;
    const timer = window.setInterval(() => {
      setCooldown((c) => Math.max(0, c - 1));
      setExpiryLeft((e) => Math.max(0, e - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [challenge]);

  const requestStep1Challenge = async () => {
    setError(null);
    setLoading(true);
    try {
      const res = await pharmaApi.platformLoginStep1(identifier.trim(), password);
      setChallenge(res);
      setOtp('');
      setCooldown(res.cooldownSeconds || 60);
      setExpiryLeft(res.expiresInSeconds || 300);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Unable to reach central NepalPharma Control API. Check Endpoint URL.');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleStep1Submit = (e: React.FormEvent) => {
    e.preventDefault();
    void requestStep1Challenge();
  };

  const handleStep2Submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!challenge) return;
    setError(null);
    setLoading(true);
    try {
      const session = await pharmaApi.platformLoginStep2(challenge.challengeId, otp.trim());
      onLoggedIn(session);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Unable to verify 2FA security code against server.');
      }
    } finally {
      setLoading(false);
    }
  };

  const formatTimer = (secs: number) => {
    const mins = Math.floor(secs / 60);
    const rem = secs % 60;
    return `${mins}:${String(rem).padStart(2, '0')}`;
  };

  return (
    <div className="min-h-screen bg-[#020617] text-slate-100 flex flex-col justify-between p-4 sm:p-6">
      {/* Top Utility Bar */}
      <div className="max-w-5xl w-full mx-auto flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2 text-xs text-emerald-400 font-medium">
          <ShieldCheck className="w-4 h-4" />
          <span>NepalPharma Enterprise SaaS Control Plane</span>
        </div>
        <PlatformEndpointPopover
          variant="dark"
          onEndpointChanged={(next) => {
            setEndpointHint(next);
            setError(null);
          }}
        />
      </div>

      {/* Executive 2FA Card */}
      <div className="my-auto py-6 flex justify-center">
        <div className="w-full max-w-[440px] rounded-xl border border-slate-800 bg-[#0F172A] shadow-2xl p-6 sm:p-7 space-y-5">
          <div className="flex flex-col items-center text-center">
            <StoreLogo logoUrl="/logo.svg" storeName="NepalPharma Control" size={64} className="mb-3" />
            <div className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/30 text-emerald-300 text-[10px] font-semibold uppercase tracking-wider mb-2">
              <Lock className="w-3 h-3" />
              <span>Founder Hardware-Grade 2FA Access</span>
            </div>
            <h1 className="text-xl font-bold text-white tracking-tight">
              NepalPharma Control
            </h1>
            <p className="text-xs text-slate-400 mt-1">
              {challenge
                ? `Step 2 of 2 · Enter 6-digit Gmail OTP sent to ${challenge.maskedEmail}`
                : 'Step 1 of 2 · Super-Admin credential & Gmail OTP verification'}
            </p>
          </div>

          {endpointHint && (
            <div className="px-3 py-1.5 rounded border border-emerald-500/30 bg-emerald-950/40 text-[11px] font-mono-num text-emerald-300 text-center">
              Target API: {endpointHint}
            </div>
          )}

          {error && (
            <div className="px-3 py-2 rounded-md border border-red-500/40 bg-red-950/60 text-xs font-medium text-red-200">
              {error}
            </div>
          )}

          {!challenge ? (
            <form onSubmit={handleStep1Submit} className="space-y-4">
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">
                  Super-Admin Email or Username
                </label>
                <div className="relative">
                  <Mail className="w-4 h-4 text-slate-500 absolute left-3 top-2.5" />
                  <input
                    type="text"
                    required
                    autoFocus
                    value={identifier}
                    onChange={(e) => setIdentifier(e.target.value)}
                    placeholder="superadmin@pharmaflow.io"
                    className="w-full pl-9 pr-3 py-2 text-sm bg-slate-900 border border-slate-700 text-white rounded-md focus:outline-none focus:border-emerald-500"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">
                  Master Password
                </label>
                <div className="relative">
                  <Lock className="w-4 h-4 text-slate-500 absolute left-3 top-2.5" />
                  <input
                    type="password"
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="Enter Super-Admin password"
                    className="w-full pl-9 pr-3 py-2 text-sm bg-slate-900 border border-slate-700 text-white rounded-md focus:outline-none focus:border-emerald-500"
                  />
                </div>
              </div>

              <button
                type="submit"
                disabled={loading}
                className="w-full py-2.5 px-4 rounded-md bg-emerald-600 hover:bg-emerald-500 disabled:opacity-60 text-white text-sm font-semibold transition-colors cursor-pointer"
              >
                {loading ? 'Verifying & Sending Gmail OTP...' : 'Continue & Send Security Code'}
              </button>
            </form>
          ) : (
            <form onSubmit={handleStep2Submit} className="space-y-4">
              <div className="p-3 rounded-lg border border-emerald-500/25 bg-emerald-950/30 text-xs text-emerald-200 flex items-center justify-between gap-2">
                <span>Code expires in</span>
                <span className="font-mono-num font-bold text-emerald-300">
                  {formatTimer(expiryLeft)}
                </span>
              </div>

              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1">
                  6-Digit Gmail Security Code
                </label>
                <div className="relative">
                  <KeyRound className="w-4 h-4 text-slate-500 absolute left-3 top-3" />
                  <input
                    type="text"
                    inputMode="numeric"
                    required
                    autoFocus
                    maxLength={6}
                    minLength={6}
                    value={otp}
                    onChange={(e) => setOtp(e.target.value.replace(/\D+/g, '').slice(0, 6))}
                    placeholder="000000"
                    className="w-full pl-9 pr-3 py-2.5 text-center tracking-[0.4em] text-lg font-mono-num bg-slate-900 border border-slate-700 text-white rounded-md focus:outline-none focus:border-emerald-500"
                  />
                </div>
              </div>

              <button
                type="submit"
                disabled={loading || otp.length !== 6}
                className="w-full py-2.5 px-4 rounded-md bg-emerald-600 hover:bg-emerald-500 disabled:opacity-55 text-white text-sm font-semibold transition-colors cursor-pointer"
              >
                {loading ? 'Authenticating Session...' : 'Verify 2FA & Open Control Plane'}
              </button>

              <div className="flex items-center justify-between text-xs pt-1">
                <button
                  type="button"
                  onClick={() => {
                    setChallenge(null);
                    setOtp('');
                    setError(null);
                  }}
                  className="inline-flex items-center gap-1 text-slate-400 hover:text-white cursor-pointer"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  <span>Change Account</span>
                </button>

                <button
                  type="button"
                  disabled={cooldown > 0 || loading}
                  onClick={() => void requestStep1Challenge()}
                  className="font-medium text-emerald-400 hover:underline disabled:text-slate-500 disabled:no-underline cursor-pointer"
                >
                  {cooldown > 0 ? `Resend Code (${cooldown}s)` : 'Resend Security Code'}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>

      {/* Footer / PWA Tip */}
      <div className="max-w-5xl w-full mx-auto text-center text-[11px] text-slate-500 flex flex-wrap items-center justify-center gap-2">
        {!isTauriRuntime() && (
          <span className="inline-flex items-center gap-1.5 text-slate-400">
            <Smartphone className="w-3.5 h-3.5 text-emerald-500" />
            <span>
              Installable PWA: Open browser menu → Add to Home Screen for full-screen mobile control.
            </span>
          </span>
        )}
      </div>
    </div>
  );
};
