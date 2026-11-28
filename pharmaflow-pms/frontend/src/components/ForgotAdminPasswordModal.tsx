import React, { useEffect, useState } from 'react';
import { CheckCircle2, KeyRound, Mail, ShieldCheck, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';

interface ForgotAdminPasswordModalProps {
  defaultTenantSlug?: string;
  onClose: () => void;
  onRecovered: (message: string) => void;
}

export const ForgotAdminPasswordModal: React.FC<ForgotAdminPasswordModalProps> = ({
  defaultTenantSlug,
  onClose,
  onRecovered,
}) => {
  const [step, setStep] = useState<'identify' | 'otp' | 'reset'>('identify');
  const [tenantSlug, setTenantSlug] = useState(defaultTenantSlug ?? '');
  const [identifier, setIdentifier] = useState('');
  const [maskedEmail, setMaskedEmail] = useState('');
  const [otp, setOtp] = useState('');
  const [cooldown, setCooldown] = useState(0);
  const [recoveryToken, setRecoveryToken] = useState('');

  const [newPassword, setNewPassword] = useState('');
  const [confirmNewPassword, setConfirmNewPassword] = useState('');
  const [newPin, setNewPin] = useState('');
  const [confirmNewPin, setConfirmNewPin] = useState('');

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  useEffect(() => {
    if (cooldown <= 0) return;
    const t = window.setTimeout(() => setCooldown((c) => Math.max(0, c - 1)), 1000);
    return () => window.clearTimeout(t);
  }, [cooldown]);

  const handleSendOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await pharmaApi.sendForgotAdminOtp(identifier.trim(), tenantSlug.trim() || undefined);
      setMaskedEmail(res.maskedEmail);
      setCooldown(res.cooldownSeconds);
      setInfo(res.message);
      setStep('otp');
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to dispatch recovery OTP.');
    } finally {
      setBusy(false);
    }
  };

  const handleVerifyOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await pharmaApi.verifyForgotAdminOtp(
        identifier.trim(),
        otp.trim(),
        tenantSlug.trim() || undefined
      );
      setRecoveryToken(res.recoveryToken);
      setInfo(`Verified ${res.maskedEmail}. Enter strong new credentials.`);
      setStep('reset');
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Invalid or expired OTP.');
    } finally {
      setBusy(false);
    }
  };

  const handleReset = async (e: React.FormEvent) => {
    e.preventDefault();
    if (newPassword !== confirmNewPassword) {
      setError('New Password and Confirm Password do not match.');
      return;
    }
    if (newPin && newPin !== confirmNewPin) {
      setError('New Quick PIN and Confirm PIN do not match.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await pharmaApi.resetForgotAdminCredentials({
        identifier: identifier.trim(),
        tenantSlug: tenantSlug.trim() || undefined,
        recoveryToken,
        newPassword,
        confirmNewPassword,
        newPin: newPin.trim() || null,
        confirmNewPin: confirmNewPin.trim() || null,
      });
      onRecovered('Admin password & PIN reset cleanly. Prior sessions revoked — sign in with your new credentials.');
      onClose();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to reset Admin credentials.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-md overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-[#0F766E]" />
            <h3 className="text-sm font-semibold text-[#0F172A]">
              Admin Credential Recovery (Email OTP)
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded border border-[#CBD5E1] bg-white text-[#475569] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-4 space-y-3 text-xs">
          {error && (
            <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
              {error}
            </div>
          )}
          {info && (
            <div className="px-3 py-2 rounded border border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] font-medium">
              {info}
            </div>
          )}

          {step === 'identify' && (
            <form onSubmit={handleSendOtp} className="space-y-3">
              <p className="text-[#475569] leading-relaxed">
                Enter your registered pharmacy email or Admin username to receive a 6-digit Gmail SMTP recovery code.
              </p>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Workspace Slug (Optional)</label>
                <input
                  type="text"
                  value={tenantSlug}
                  onChange={(e) => setTenantSlug(e.target.value)}
                  placeholder="e.g. kenish-medico"
                  className="w-full px-3 py-2 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>
              <div>
                <label className="block font-medium text-[#334155] mb-1">Registered Email or Admin Username *</label>
                <input
                  type="text"
                  required
                  value={identifier}
                  onChange={(e) => setIdentifier(e.target.value)}
                  placeholder="owner@pharmacy.com or admin"
                  className="w-full px-3 py-2 border border-[#CBD5E1] rounded"
                />
              </div>
              <button
                type="submit"
                disabled={busy || !identifier.trim()}
                className="w-full py-2 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white rounded font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <Mail className="w-3.5 h-3.5" />
                <span>{busy ? 'Sending Code...' : 'Send 6-Digit Recovery OTP'}</span>
              </button>
            </form>
          )}

          {step === 'otp' && (
            <form onSubmit={handleVerifyOtp} className="space-y-3">
              <p className="text-[#475569]">
                Enter the 6-digit recovery OTP sent to <strong className="text-[#0F172A]">{maskedEmail}</strong>.
              </p>
              <input
                type="text"
                required
                maxLength={6}
                inputMode="numeric"
                value={otp}
                onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="123456"
                className="w-full px-3 py-2.5 text-center text-lg tracking-[0.4em] font-mono-num font-bold border border-[#CBD5E1] rounded"
              />
              <div className="flex items-center justify-between gap-2">
                <button
                  type="button"
                  disabled={cooldown > 0 || busy}
                  onClick={(e) => void handleSendOtp(e)}
                  className="text-[11px] font-medium text-[#0F766E] disabled:text-[#94A3B8] cursor-pointer"
                >
                  {cooldown > 0 ? `Resend in ${cooldown}s` : 'Resend Recovery OTP'}
                </button>
                <button
                  type="submit"
                  disabled={busy || otp.length !== 6}
                  className="px-4 py-2 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white rounded font-semibold cursor-pointer"
                >
                  {busy ? 'Verifying...' : 'Verify OTP'}
                </button>
              </div>
            </form>
          )}

          {step === 'reset' && (
            <form onSubmit={handleReset} className="space-y-3">
              <div className="grid grid-cols-1 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">
                    New Admin Password * (min 8 chars + letter & number)
                  </label>
                  <input
                    type="password"
                    required
                    minLength={8}
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    placeholder="••••••••"
                    className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Confirm New Password *</label>
                  <input
                    type="password"
                    required
                    minLength={8}
                    value={confirmNewPassword}
                    onChange={(e) => setConfirmNewPassword(e.target.value)}
                    placeholder="••••••••"
                    className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-medium text-[#334155] mb-1">New Quick PIN (4-6 digits)</label>
                  <input
                    type="password"
                    inputMode="numeric"
                    maxLength={6}
                    value={newPin}
                    onChange={(e) => setNewPin(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    placeholder="Optional"
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
                <div>
                  <label className="block font-medium text-[#334155] mb-1">Confirm Quick PIN</label>
                  <input
                    type="password"
                    inputMode="numeric"
                    maxLength={6}
                    value={confirmNewPin}
                    onChange={(e) => setConfirmNewPin(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    placeholder="Optional"
                    className="w-full px-3 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              </div>
              <button
                type="submit"
                disabled={busy}
                className="w-full py-2 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white rounded font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <KeyRound className="w-3.5 h-3.5" />
                <span>{busy ? 'Resetting...' : 'Save New Credentials & Sign In'}</span>
                <CheckCircle2 className="w-3.5 h-3.5" />
              </button>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};
