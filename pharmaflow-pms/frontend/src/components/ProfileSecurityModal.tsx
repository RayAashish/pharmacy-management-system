import React, { useEffect, useState } from 'react';
import { KeyRound, Lock, Mail, ShieldAlert, ShieldCheck, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { LoginResponse, UserAccountDto } from '../types';

interface ProfileSecurityModalProps {
  user: UserAccountDto;
  onSessionUpdated: (res: LoginResponse) => void;
  onClose: () => void;
}

export const ProfileSecurityModal: React.FC<ProfileSecurityModalProps> = ({
  user,
  onSessionUpdated,
  onClose,
}) => {
  const requiresOtp = user.role === 'ADMIN' || user.role === 'SUPER_ADMIN';

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmNewPassword, setConfirmNewPassword] = useState('');
  const [newPin, setNewPin] = useState('');
  const [confirmNewPin, setConfirmNewPin] = useState('');

  const [securityOtp, setSecurityOtp] = useState('');
  const [otpSentMsg, setOtpSentMsg] = useState<string | null>(null);
  const [cooldown, setCooldown] = useState(0);
  const [sendingOtp, setSendingOtp] = useState(false);

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (cooldown <= 0) return;
    const t = window.setTimeout(() => setCooldown((c) => Math.max(0, c - 1)), 1000);
    return () => window.clearTimeout(t);
  }, [cooldown]);

  const handleSendOtp = async () => {
    setSendingOtp(true);
    setError(null);
    try {
      const res = await pharmaApi.sendSecurityOtp();
      setCooldown(res.cooldownSeconds);
      setOtpSentMsg(`${res.message} (${res.maskedEmail})`);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to dispatch security OTP email.');
    } finally {
      setSendingOtp(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    if (!newPassword && !newPin) {
      setError('Enter a new password or a new Quick PIN to update.');
      return;
    }
    if (newPassword && newPassword !== confirmNewPassword) {
      setError('New Password and Confirm Password do not match.');
      return;
    }
    if (newPin && newPin !== confirmNewPin) {
      setError('New Quick PIN and Confirm PIN do not match.');
      return;
    }
    if (requiresOtp && securityOtp.trim().length !== 6) {
      setError('Admins must verify the 6-digit email OTP before saving credential changes.');
      return;
    }

    setSaving(true);
    try {
      const refreshed = await pharmaApi.changeMyCredentials({
        currentPassword,
        newPassword: newPassword || null,
        confirmNewPassword: confirmNewPassword || null,
        newPin: newPin.trim() || null,
        confirmNewPin: confirmNewPin.trim() || null,
        securityOtp: requiresOtp ? securityOtp.trim() : null,
      });
      onSessionUpdated(refreshed);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmNewPassword('');
      setNewPin('');
      setConfirmNewPin('');
      setSecurityOtp('');
      setSuccess(
        'Credentials updated cleanly. Other active sessions were invalidated and your current session token refreshed.'
      );
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to change credentials.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-lg overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h3 className="text-sm font-semibold text-[#0F172A]">My Profile &amp; Credential Security</h3>
              <p className="text-[10px] font-mono-num text-[#64748B]">
                @{user.username} · {user.role} · Workspace @{user.tenantSlug}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded border border-[#CBD5E1] bg-white text-[#475569] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-4 space-y-3 text-xs">
          {error && (
            <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
              {error}
            </div>
          )}
          {success && (
            <div className="px-3 py-2 rounded border border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] font-medium">
              {success}
            </div>
          )}

          <div>
            <label className="block font-medium text-[#334155] mb-1">Current Password *</label>
            <div className="relative">
              <Lock className="w-3.5 h-3.5 text-[#94A3B8] absolute left-2.5 top-2.5" />
              <input
                type="password"
                required
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                placeholder="••••••••"
                className="w-full pl-8 pr-3 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
            <div>
              <label className="block font-medium text-[#334155] mb-1">New Password (8+ chars, letter &amp; digit)</label>
              <input
                type="password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                placeholder="••••••••"
                className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Confirm New Password</label>
              <input
                type="password"
                value={confirmNewPassword}
                onChange={(e) => setConfirmNewPassword(e.target.value)}
                placeholder="••••••••"
                className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">New Quick PIN (4–6 digits)</label>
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

          {requiresOtp && (
            <div className="p-3 rounded border border-amber-200 bg-amber-50/70 space-y-2">
              <div className="flex items-start justify-between gap-2">
                <div className="flex items-center gap-1.5 font-semibold text-[#92400E]">
                  <ShieldAlert className="w-3.5 h-3.5 shrink-0" />
                  <span>Admin 6-Digit Email OTP Required</span>
                </div>
                <button
                  type="button"
                  disabled={sendingOtp || cooldown > 0}
                  onClick={() => void handleSendOtp()}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-medium cursor-pointer"
                >
                  <Mail className="w-3 h-3" />
                  <span>{cooldown > 0 ? `Resend (${cooldown}s)` : sendingOtp ? 'Sending...' : 'Send Security OTP'}</span>
                </button>
              </div>
              {otpSentMsg && <div className="text-[11px] text-[#047857] font-medium">{otpSentMsg}</div>}
              <input
                type="text"
                inputMode="numeric"
                maxLength={6}
                value={securityOtp}
                onChange={(e) => setSecurityOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="Enter 6-digit email OTP"
                className="w-full px-3 py-1.5 font-mono-num tracking-widest border border-[#CBD5E1] rounded bg-white"
              />
            </div>
          )}

          <div className="pt-2 border-t border-[#E2E8F0] flex items-center justify-end gap-2">
            <button
              type="button"
              onClick={onClose}
              className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white text-[#475569] font-medium cursor-pointer"
            >
              Close
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
            >
              <KeyRound className="w-3.5 h-3.5" />
              <span>{saving ? 'Updating...' : 'Save New Credentials'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
