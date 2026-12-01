import React, { useState } from 'react';
import { KeyRound, Lock, ShieldAlert, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';

interface SwitchWorkspaceGateModalProps {
  tenantSlug: string;
  pharmacyName: string;
  onUnlockedUnbind: () => void;
  onClose: () => void;
}

const OFFLINE_RECOVERY_PHRASE = 'PHARMAFLOW-RECOVERY';

export const SwitchWorkspaceGateModal: React.FC<SwitchWorkspaceGateModalProps> = ({
  tenantSlug,
  pharmacyName,
  onUnlockedUnbind,
  onClose,
}) => {
  const [authMode, setAuthMode] = useState<'password' | 'pin'>('password');
  const [username, setUsername] = useState('admin');
  const [secret, setSecret] = useState('');
  const [offlineRecovery, setOfflineRecovery] = useState(false);
  const [verifying, setVerifying] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (offlineRecovery) {
      if (secret.trim() === OFFLINE_RECOVERY_PHRASE) {
        onUnlockedUnbind();
        onClose();
        return;
      }
      setError('Invalid Offline Recovery Passphrase.');
      return;
    }

    setVerifying(true);
    try {
      await pharmaApi.verifyCredentials({
        username: username.trim() || undefined,
        tenantSlug: tenantSlug.trim(),
        password: authMode === 'password' ? secret : undefined,
        pin: authMode === 'pin' ? secret.trim() : undefined,
      });
      onUnlockedUnbind();
      onClose();
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Host server unreachable — switch to Offline Recovery Passphrase to unbind locally.');
      }
    } finally {
      setVerifying(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-xl shadow-xl w-full max-w-sm p-5 space-y-4">
        <div className="flex items-start justify-between gap-2">
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-lg bg-[#FFFBEB] border border-[#FDE68A] flex items-center justify-center">
              <ShieldAlert className="w-4 h-4 text-[#B45309]" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-[#0F172A]">
                Switch / Unbind Pharmacy
              </h3>
              <p className="text-[11px] text-[#64748B]">
                Verify Admin credentials to unbind {pharmacyName}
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

        <form onSubmit={handleSubmit} className="space-y-3 text-xs">
          {!offlineRecovery && (
            <div>
              <label className="block font-medium text-[#334155] mb-1">Admin Username</label>
              <input
                type="text"
                required
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                className="w-full px-3 py-2 border border-[#CBD5E1] rounded-md"
              />
            </div>
          )}

          <div>
            <div className="flex items-center justify-between mb-1">
              <label className="font-medium text-[#334155]">
                {offlineRecovery
                  ? 'Offline Recovery Passphrase'
                  : authMode === 'password'
                    ? 'Admin Password'
                    : 'Admin Quick PIN'}
              </label>
              {!offlineRecovery && (
                <button
                  type="button"
                  onClick={() => setAuthMode(authMode === 'password' ? 'pin' : 'password')}
                  className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                >
                  Use {authMode === 'password' ? 'Quick PIN' : 'Password'}
                </button>
              )}
            </div>
            <div className="relative">
              {offlineRecovery || authMode === 'pin' ? (
                <KeyRound className="w-3.5 h-3.5 text-[#94A3B8] absolute left-3 top-2.5" />
              ) : (
                <Lock className="w-3.5 h-3.5 text-[#94A3B8] absolute left-3 top-2.5" />
              )}
              <input
                type={offlineRecovery ? 'text' : 'password'}
                required
                autoFocus
                value={secret}
                onChange={(e) => setSecret(e.target.value)}
                placeholder={
                  offlineRecovery
                    ? 'Enter recovery passphrase'
                    : authMode === 'password'
                      ? 'Enter Admin password'
                      : 'Enter 4-6 digit PIN'
                }
                className="w-full pl-8 pr-3 py-2 border border-[#CBD5E1] rounded-md font-mono-num"
              />
            </div>
          </div>

          <div className="flex items-center justify-between pt-1">
            <button
              type="button"
              onClick={() => {
                setOfflineRecovery((v) => !v);
                setSecret('');
                setError(null);
              }}
              className="text-[11px] text-[#64748B] hover:text-[#0F766E] hover:underline cursor-pointer"
            >
              {offlineRecovery ? 'Use Admin Password' : 'Server unreachable? Recovery key'}
            </button>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onClose}
                className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={verifying}
                className="px-3 py-1.5 rounded bg-[#B91C1C] hover:bg-[#991B1B] disabled:opacity-55 text-white font-semibold cursor-pointer"
              >
                {verifying ? 'Verifying...' : 'Unbind Machine'}
              </button>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
};
