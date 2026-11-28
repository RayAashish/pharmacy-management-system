import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  Check,
  CheckCircle2,
  Loader2,
  Mail,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import { CalendarMode, LoginResponse, PaperSize, UsernameCheckResponse } from '../types';
import { ClientUsernameBloomFilter, isValidUsernameFormat } from '../utils/usernameBloom';

interface RegistrationWizardProps {
  disabled?: boolean;
  onRegistered: (response: LoginResponse) => void;
  onError: (msg: string | null) => void;
}

const STEPS = [
  { id: 1, title: 'Account' },
  { id: 2, title: 'Email OTP' },
  { id: 3, title: 'Pharmacy & Legal' },
  { id: 4, title: 'Counter & Print' },
] as const;

export const RegistrationWizard: React.FC<RegistrationWizardProps> = ({
  disabled,
  onRegistered,
  onError,
}) => {
  const [step, setStep] = useState<1 | 2 | 3 | 4>(1);
  const [submitting, setSubmitting] = useState(false);

  // Step 1: Account & Credentials
  const [ownerName, setOwnerName] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [quickPin, setQuickPin] = useState('');
  const [confirmQuickPin, setConfirmQuickPin] = useState('');

  // Bloom Filter + Exact Check
  const [bloomFilter, setBloomFilter] = useState<ClientUsernameBloomFilter | null>(null);
  const [bloomHint, setBloomHint] = useState<'idle' | 'invalid' | 'bloom_available' | 'checking' | 'taken'>('idle');
  const [exactUsernameCheck, setExactUsernameCheck] = useState<UsernameCheckResponse | null>(null);

  // Step 2: Email OTP
  const [email, setEmail] = useState('');
  const [otpDigits, setOtpDigits] = useState<string[]>(['', '', '', '', '', '']);
  const otpRefs = useRef<Array<HTMLInputElement | null>>([]);
  const [otpSent, setOtpSent] = useState(false);
  const [sendingOtp, setSendingOtp] = useState(false);
  const [verifyingOtp, setVerifyingOtp] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const [otpMessage, setOtpMessage] = useState<string | null>(null);
  const [emailVerificationToken, setEmailVerificationToken] = useState<string | null>(null);
  const [verifiedEmail, setVerifiedEmail] = useState<string | null>(null);

  // Step 3: Pharmacy & Legal
  const [pharmacyName, setPharmacyName] = useState('');
  const [drugLicenseNo, setDrugLicenseNo] = useState('');
  const [confirmDrugLicenseNo, setConfirmDrugLicenseNo] = useState('');
  const [taxId, setTaxId] = useState('');
  const [confirmTaxId, setConfirmTaxId] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');

  // Step 4: Counter & Print
  const [initialCounterName, setInitialCounterName] = useState('Main Counter');
  const [currencySymbol, setCurrencySymbol] = useState('Rs');
  const [calendarMode, setCalendarMode] = useState<CalendarMode>('BS_AND_AD');
  const [receiptPaperSize, setReceiptPaperSize] = useState<PaperSize>('80MM');

  // Load Bloom Filter snapshot once on mount
  useEffect(() => {
    let active = true;
    void pharmaApi
      .getUsernameBloomSnapshot()
      .then((snap) => {
        if (active) {
          setBloomFilter(new ClientUsernameBloomFilter(snap));
        }
      })
      .catch(() => null);
    return () => {
      active = false;
    };
  }, []);

  // Resend cooldown ticker
  useEffect(() => {
    if (cooldown <= 0) return;
    const timer = window.setTimeout(() => setCooldown((c) => Math.max(0, c - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [cooldown]);

  // 0ms Bloom Filter check + 250ms debounced authoritative lookup
  useEffect(() => {
    const clean = username.trim().toLowerCase();
    setExactUsernameCheck(null);
    if (!clean) {
      setBloomHint('idle');
      return;
    }
    if (!isValidUsernameFormat(clean)) {
      setBloomHint('invalid');
      return;
    }

    const mightExist = bloomFilter ? bloomFilter.mightContain(clean) : true;
    if (!mightExist) {
      setBloomHint('bloom_available');
    } else {
      setBloomHint('checking');
    }

    const handle = window.setTimeout(() => {
      void pharmaApi
        .checkUsernameAvailability(clean)
        .then((res) => {
          setExactUsernameCheck(res);
          setBloomHint(res.available ? 'bloom_available' : 'taken');
        })
        .catch(() => {
          if (!mightExist) {
            setBloomHint('bloom_available');
          }
        });
    }, mightExist ? 250 : 280);

    return () => window.clearTimeout(handle);
  }, [username, bloomFilter]);

  const passwordStrength = useMemo(() => {
    if (!password) return { label: '', score: 0 };
    const hasLetter = /[a-zA-Z]/.test(password);
    const hasDigit = /\d/.test(password);
    const hasSpecial = /[^a-zA-Z0-9]/.test(password);
    if (password.length >= 10 && hasLetter && hasDigit && hasSpecial) {
      return { label: 'Strong', score: 3 };
    }
    if (password.length >= 8 && hasLetter && hasDigit) {
      return { label: 'Valid', score: 2 };
    }
    return { label: 'Min 8 chars + letter & number', score: 1 };
  }, [password]);

  const passwordValid = passwordStrength.score >= 2;
  const passwordMatch = password.length > 0 && password === confirmPassword;
  const pinValid = /^\d{4,6}$/.test(quickPin);
  const pinMatch = quickPin.length > 0 && quickPin === confirmQuickPin;
  const usernameVerifiedAvailable =
    isValidUsernameFormat(username) &&
    (exactUsernameCheck
      ? exactUsernameCheck.available
      : bloomHint === 'bloom_available');

  const step1Valid =
    ownerName.trim().length >= 2 &&
    usernameVerifiedAvailable &&
    passwordValid &&
    passwordMatch &&
    pinValid &&
    pinMatch;

  const isEmailVerified =
    Boolean(emailVerificationToken) &&
    verifiedEmail?.toLowerCase() === email.trim().toLowerCase();

  const licenseMatch =
    drugLicenseNo.trim().length > 0 &&
    drugLicenseNo.trim().toLowerCase() === confirmDrugLicenseNo.trim().toLowerCase();
  const taxMatch =
    taxId.trim().length > 0 &&
    taxId.trim().toLowerCase() === confirmTaxId.trim().toLowerCase();

  const step3Valid =
    pharmacyName.trim().length >= 2 &&
    licenseMatch &&
    taxMatch &&
    phone.trim().length >= 5 &&
    address.trim().length >= 4;

  const handleSendOtp = async () => {
    const cleanEmail = email.trim().toLowerCase();
    if (!cleanEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      onError('Enter a valid work email address.');
      return;
    }
    setSendingOtp(true);
    onError(null);
    setOtpMessage(null);
    try {
      const res = await pharmaApi.sendRegistrationOtp(cleanEmail);
      setOtpSent(true);
      setCooldown(res.cooldownSeconds);
      setOtpDigits(['', '', '', '', '', '']);
      setEmailVerificationToken(null);
      setVerifiedEmail(null);
      setOtpMessage(res.message);
      window.setTimeout(() => otpRefs.current[0]?.focus(), 50);
    } catch (err) {
      onError(err instanceof ApiError ? err.message : 'Failed to send verification code.');
    } finally {
      setSendingOtp(false);
    }
  };

  const handleOtpChange = (index: number, raw: string) => {
    const digit = raw.replace(/\D/g, '').slice(-1);
    const next = [...otpDigits];
    next[index] = digit;
    setOtpDigits(next);
    if (digit && index < 5) {
      otpRefs.current[index + 1]?.focus();
    }
  };

  const handleOtpKeyDown = (index: number, e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Backspace' && !otpDigits[index] && index > 0) {
      otpRefs.current[index - 1]?.focus();
    }
  };

  const handleOtpPaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, 6);
    if (pasted.length === 0) return;
    e.preventDefault();
    const next = ['', '', '', '', '', ''];
    for (let i = 0; i < pasted.length; i++) {
      next[i] = pasted[i];
    }
    setOtpDigits(next);
    const focusIdx = Math.min(5, pasted.length);
    otpRefs.current[focusIdx]?.focus();
  };

  const joinedOtp = otpDigits.join('');

  const handleVerifyOtp = async () => {
    if (joinedOtp.length !== 6) {
      onError('Enter the full 6-digit verification code.');
      return;
    }
    setVerifyingOtp(true);
    onError(null);
    try {
      const res = await pharmaApi.verifyRegistrationOtp(email.trim().toLowerCase(), joinedOtp);
      setEmailVerificationToken(res.emailVerificationToken);
      setVerifiedEmail(res.email);
      setOtpMessage('Email verified cleanly.');
    } catch (err) {
      onError(err instanceof ApiError ? err.message : 'Verification failed.');
    } finally {
      setVerifyingOtp(false);
    }
  };

  const handleFinalSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!emailVerificationToken) {
      onError('Complete Step 2 email verification before registering.');
      setStep(2);
      return;
    }
    setSubmitting(true);
    onError(null);
    try {
      const response = await pharmaApi.registerPharmacy({
        pharmacyName: pharmacyName.trim(),
        ownerName: ownerName.trim(),
        username: username.trim().toLowerCase(),
        email: email.trim().toLowerCase(),
        emailVerificationToken,
        password,
        confirmPassword,
        quickPin: quickPin.trim(),
        confirmQuickPin: confirmQuickPin.trim(),
        drugLicenseNo: drugLicenseNo.trim(),
        confirmDrugLicenseNo: confirmDrugLicenseNo.trim(),
        taxId: taxId.trim(),
        confirmTaxId: confirmTaxId.trim(),
        address: address.trim(),
        phone: phone.trim(),
        initialCounterName: initialCounterName.trim() || 'Main Counter',
        currencySymbol: currencySymbol.trim() || 'Rs',
        calendarMode,
        receiptPaperSize,
      });
      onRegistered(response);
    } catch (err) {
      onError(err instanceof ApiError ? err.message : 'Unable to provision pharmacy workspace.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-4 text-xs">
      {/* 4-Step Progress Bar */}
      <div className="grid grid-cols-4 gap-1.5">
        {STEPS.map((item) => {
          const done = step > item.id || (item.id === 2 && isEmailVerified);
          const current = step === item.id;
          return (
            <div
              key={item.id}
              className={`px-2 py-1.5 rounded border text-center transition-colors ${
                current
                  ? 'border-[#0F766E] bg-[#F0FDFA] text-[#0F766E] font-semibold'
                  : done
                    ? 'border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] font-medium'
                    : 'border-[#E2E8F0] bg-[#F8FAFC] text-[#64748B]'
              }`}
            >
              <div className="text-[10px] font-mono-num">
                {done && !current ? '✓ ' : `${item.id}. `}
                {item.title}
              </div>
            </div>
          );
        })}
      </div>

      {/* Step 1: Account & Credentials (2-step Confirmation) */}
      {step === 1 && (
        <div className="space-y-3">
          <div>
            <label className="block font-medium text-[#334155] mb-1">Owner Full Name *</label>
            <input
              type="text"
              value={ownerName}
              onChange={(e) => setOwnerName(e.target.value)}
              placeholder="Dr. Sita Sharma"
              className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <div>
            <div className="flex items-center justify-between mb-1">
              <label className="font-medium text-[#334155]">Admin Username *</label>
              {bloomHint === 'bloom_available' && (
                <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-[#047857] bg-[#ECFDF5] border border-[#A7F3D0] px-1.5 py-0.5 rounded">
                  <Check className="w-3 h-3" />
                  Available
                </span>
              )}
              {bloomHint === 'checking' && (
                <span className="inline-flex items-center gap-1 text-[10px] text-[#64748B]">
                  <Loader2 className="w-3 h-3 animate-spin" />
                  Checking...
                </span>
              )}
              {bloomHint === 'taken' && (
                <span className="text-[10px] font-semibold text-[#B91C1C]">Already taken</span>
              )}
              {bloomHint === 'invalid' && (
                <span className="text-[10px] text-[#B45309]">3–40 chars (a-z, 0-9, ., _, -)</span>
              )}
            </div>
            <input
              type="text"
              value={username}
              onChange={(e) => setUsername(e.target.value.toLowerCase().replace(/\s+/g, ''))}
              placeholder="sita_admin"
              className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
            />
            {exactUsernameCheck && !exactUsernameCheck.available && exactUsernameCheck.suggestions.length > 0 && (
              <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                <span className="text-[10px] text-[#64748B]">Suggestions:</span>
                {exactUsernameCheck.suggestions.map((sug) => (
                  <button
                    key={sug}
                    type="button"
                    onClick={() => setUsername(sug)}
                    className="px-2 py-0.5 rounded border border-[#99F6E4] bg-[#F0FDFA] hover:bg-[#CCFBF1] font-mono-num text-[11px] font-medium text-[#0F766E] cursor-pointer"
                  >
                    {sug}
                  </button>
                ))}
              </div>
            )}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Password *</label>
                {password && (
                  <span
                    className={`text-[10px] font-medium ${
                      passwordStrength.score >= 2 ? 'text-[#047857]' : 'text-[#B45309]'
                    }`}
                  >
                    {passwordStrength.label}
                  </span>
                )}
              </div>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Min 8 chars + letter & digit"
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Confirm Password *</label>
                {confirmPassword && (
                  <span
                    className={`text-[10px] font-medium ${
                      passwordMatch ? 'text-[#047857]' : 'text-[#B91C1C]'
                    }`}
                  >
                    {passwordMatch ? 'Matches' : 'Mismatch'}
                  </span>
                )}
              </div>
              <input
                type="password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="Re-enter password"
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Quick POS PIN (4–6 digits) *</label>
                {quickPin && !pinValid && (
                  <span className="text-[10px] text-[#B45309]">4–6 numeric digits</span>
                )}
              </div>
              <input
                type="password"
                inputMode="numeric"
                maxLength={6}
                value={quickPin}
                onChange={(e) => setQuickPin(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="e.g. 5566"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Confirm Quick PIN *</label>
                {confirmQuickPin && (
                  <span
                    className={`text-[10px] font-medium ${
                      pinMatch ? 'text-[#047857]' : 'text-[#B91C1C]'
                    }`}
                  >
                    {pinMatch ? 'Matches' : 'Mismatch'}
                  </span>
                )}
              </div>
              <input
                type="password"
                inputMode="numeric"
                maxLength={6}
                value={confirmQuickPin}
                onChange={(e) => setConfirmQuickPin(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="Re-enter PIN"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
          </div>

          <button
            type="button"
            disabled={!step1Valid || disabled}
            onClick={() => {
              onError(null);
              setStep(2);
            }}
            className="w-full py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-45 text-white text-sm font-medium rounded-md inline-flex items-center justify-center gap-1.5 cursor-pointer"
          >
            <span>Next: Verify Email</span>
            <ArrowRight className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Step 2: Email Verification (6-Digit OTP) */}
      {step === 2 && (
        <div className="space-y-4">
          <div>
            <div className="flex items-center justify-between mb-1">
              <label className="font-medium text-[#334155]">Work Email Address *</label>
              {isEmailVerified && (
                <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-[#047857] bg-[#ECFDF5] border border-[#A7F3D0] px-1.5 py-0.5 rounded">
                  <CheckCircle2 className="w-3 h-3" />
                  Email Verified
                </span>
              )}
            </div>
            <div className="flex gap-2">
              <div className="relative flex-1">
                <Mail className="w-4 h-4 text-[#94A3B8] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                <input
                  type="email"
                  value={email}
                  disabled={isEmailVerified}
                  onChange={(e) => {
                    setEmail(e.target.value);
                    setEmailVerificationToken(null);
                    setVerifiedEmail(null);
                  }}
                  placeholder="owner@pharmacy.com"
                  className="w-full pl-9 pr-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E] disabled:bg-[#F8FAFC]"
                />
              </div>
              {isEmailVerified ? (
                <button
                  type="button"
                  onClick={() => {
                    setEmailVerificationToken(null);
                    setVerifiedEmail(null);
                    setOtpSent(false);
                    setOtpDigits(['', '', '', '', '', '']);
                    setOtpMessage(null);
                  }}
                  className="px-3 py-2 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] font-medium text-[#475569] cursor-pointer"
                >
                  Change Email
                </button>
              ) : (
                <button
                  type="button"
                  disabled={sendingOtp || cooldown > 0 || !email.trim()}
                  onClick={() => void handleSendOtp()}
                  className="px-3.5 py-2 rounded-md bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-medium whitespace-nowrap cursor-pointer"
                >
                  {sendingOtp
                    ? 'Sending...'
                    : cooldown > 0
                      ? `Resend (${cooldown}s)`
                      : otpSent
                        ? 'Resend Code'
                        : 'Send 6-Digit Code'}
                </button>
              )}
            </div>
          </div>

          {otpMessage && (
            <div className="px-3 py-2 rounded border border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] text-[11px] font-medium">
              {otpMessage}
            </div>
          )}

          {otpSent && !isEmailVerified && (
            <div className="p-3.5 rounded-md border border-[#E2E8F0] bg-[#F8FAFC] space-y-3">
              <div className="text-[11px] text-[#475569] font-medium text-center">
                Enter the 6-digit code sent to <span className="font-mono-num text-[#0F172A]">{email.trim()}</span>
              </div>
              <div className="flex items-center justify-center gap-2">
                {otpDigits.map((digit, idx) => (
                  <input
                    key={idx}
                    ref={(el) => {
                      otpRefs.current[idx] = el;
                    }}
                    type="text"
                    inputMode="numeric"
                    maxLength={1}
                    value={digit}
                    onChange={(e) => handleOtpChange(idx, e.target.value)}
                    onKeyDown={(e) => handleOtpKeyDown(idx, e)}
                    onPaste={idx === 0 ? handleOtpPaste : undefined}
                    className="w-10 h-11 text-center text-base font-mono-num font-bold bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
                  />
                ))}
              </div>
              <button
                type="button"
                disabled={verifyingOtp || joinedOtp.length !== 6}
                onClick={() => void handleVerifyOtp()}
                className="w-full py-2 px-4 rounded-md bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-medium cursor-pointer"
              >
                {verifyingOtp ? 'Verifying...' : 'Verify Code'}
              </button>
            </div>
          )}

          <div className="flex items-center gap-2 pt-1">
            <button
              type="button"
              onClick={() => {
                onError(null);
                setStep(1);
              }}
              className="px-3.5 py-2.5 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] font-medium inline-flex items-center gap-1 cursor-pointer"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Back</span>
            </button>
            <button
              type="button"
              disabled={!isEmailVerified}
              onClick={() => {
                onError(null);
                setStep(3);
              }}
              className="flex-1 py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-45 text-white text-sm font-medium rounded-md inline-flex items-center justify-center gap-1.5 cursor-pointer"
            >
              <span>Next: Pharmacy & Legal</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* Step 3: Pharmacy & Regulatory Details (2-step Confirmation) */}
      {step === 3 && (
        <div className="space-y-3">
          <div>
            <label className="block font-medium text-[#334155] mb-1">Pharmacy Name *</label>
            <input
              type="text"
              value={pharmacyName}
              onChange={(e) => setPharmacyName(e.target.value)}
              placeholder="Himalayan Meds Pvt. Ltd."
              className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Drug License Number *</label>
              <input
                type="text"
                value={drugLicenseNo}
                onChange={(e) => setDrugLicenseNo(e.target.value)}
                placeholder="DDA-98412"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Confirm Drug License *</label>
                {confirmDrugLicenseNo && (
                  <span
                    className={`text-[10px] font-medium ${
                      licenseMatch ? 'text-[#047857]' : 'text-[#B91C1C]'
                    }`}
                  >
                    {licenseMatch ? 'Matches' : 'Mismatch'}
                  </span>
                )}
              </div>
              <input
                type="text"
                value={confirmDrugLicenseNo}
                onChange={(e) => setConfirmDrugLicenseNo(e.target.value)}
                placeholder="Re-enter Drug License"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">Tax / VAT / PAN ID *</label>
              <input
                type="text"
                value={taxId}
                onChange={(e) => setTaxId(e.target.value)}
                placeholder="PAN-30192831"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <div>
              <div className="flex items-center justify-between mb-1">
                <label className="font-medium text-[#334155]">Confirm Tax / VAT ID *</label>
                {confirmTaxId && (
                  <span
                    className={`text-[10px] font-medium ${
                      taxMatch ? 'text-[#047857]' : 'text-[#B91C1C]'
                    }`}
                  >
                    {taxMatch ? 'Matches' : 'Mismatch'}
                  </span>
                )}
              </div>
              <input
                type="text"
                value={confirmTaxId}
                onChange={(e) => setConfirmTaxId(e.target.value)}
                placeholder="Re-enter Tax ID"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Phone Number *</label>
              <input
                type="text"
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                placeholder="+977 9800000000"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Store Address *</label>
              <input
                type="text"
                value={address}
                onChange={(e) => setAddress(e.target.value)}
                placeholder="Street, City"
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
          </div>

          <div className="flex items-center gap-2 pt-1">
            <button
              type="button"
              onClick={() => {
                onError(null);
                setStep(2);
              }}
              className="px-3.5 py-2.5 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] font-medium inline-flex items-center gap-1 cursor-pointer"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Back</span>
            </button>
            <button
              type="button"
              disabled={!step3Valid}
              onClick={() => {
                onError(null);
                setStep(4);
              }}
              className="flex-1 py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-45 text-white text-sm font-medium rounded-md inline-flex items-center justify-center gap-1.5 cursor-pointer"
            >
              <span>Next: Counter & Print</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* Step 4: Counter & Print Preferences + Final Review */}
      {step === 4 && (
        <form onSubmit={handleFinalSubmit} className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Initial Counter Name</label>
              <input
                type="text"
                value={initialCounterName}
                onChange={(e) => setInitialCounterName(e.target.value)}
                placeholder="Main Counter"
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Currency Symbol *</label>
              <input
                type="text"
                required
                maxLength={12}
                value={currencySymbol}
                onChange={(e) => setCurrencySymbol(e.target.value)}
                placeholder="Rs"
                className="w-full px-3 py-2 font-mono-num bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              />
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Calendar Mode *</label>
              <select
                value={calendarMode}
                onChange={(e) => setCalendarMode(e.target.value as CalendarMode)}
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              >
                <option value="BS_AND_AD">BS + AD Dual Calendar</option>
                <option value="AD_ONLY">AD Only (Gregorian)</option>
              </select>
            </div>
            <div>
              <label className="block font-medium text-[#334155] mb-1">Receipt Paper Size *</label>
              <select
                value={receiptPaperSize}
                onChange={(e) => setReceiptPaperSize(e.target.value as PaperSize)}
                className="w-full px-3 py-2 bg-white border border-[#CBD5E1] rounded-md focus:outline-none focus:border-[#0F766E]"
              >
                <option value="80MM">80mm Thermal</option>
                <option value="58MM">58mm Thermal</option>
                <option value="A4">A4 Full Invoice</option>
              </select>
            </div>
          </div>

          {/* Read-only Review Summary */}
          <div className="p-3 rounded-md border border-[#E2E8F0] bg-[#F8FAFC] space-y-1.5 text-[11px]">
            <div className="flex items-center gap-1.5 font-semibold text-[#0F172A] mb-1">
              <ShieldCheck className="w-3.5 h-3.5 text-[#0F766E]" />
              <span>Workspace Provisioning Summary</span>
            </div>
            <div className="grid grid-cols-2 gap-x-3 gap-y-1">
              <div className="text-[#64748B]">Pharmacy:</div>
              <div className="font-medium text-[#0F172A] truncate">{pharmacyName}</div>
              <div className="text-[#64748B]">Owner / User:</div>
              <div className="font-mono-num text-[#0F172A] truncate">
                {ownerName} (@{username.trim().toLowerCase()})
              </div>
              <div className="text-[#64748B]">Verified Email:</div>
              <div className="font-mono-num text-[#047857] truncate">{email}</div>
              <div className="text-[#64748B]">License / Tax:</div>
              <div className="font-mono-num text-[#0F172A] truncate">
                {drugLicenseNo} · {taxId}
              </div>
              <div className="text-[#64748B]">Initial Counter:</div>
              <div className="font-medium text-[#0F172A] truncate">
                {initialCounterName.trim() || 'Main Counter'} ({receiptPaperSize})
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 pt-1">
            <button
              type="button"
              onClick={() => {
                onError(null);
                setStep(3);
              }}
              className="px-3.5 py-2.5 rounded-md border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] font-medium inline-flex items-center gap-1 cursor-pointer"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Back</span>
            </button>
            <button
              type="submit"
              disabled={submitting || disabled}
              className="flex-1 py-2.5 px-4 bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-55 text-white text-sm font-medium rounded-md inline-flex items-center justify-center gap-1.5 cursor-pointer"
            >
              <Sparkles className="w-4 h-4" />
              <span>
                {submitting ? 'Provisioning Workspace...' : 'Complete Registration & Launch POS'}
              </span>
            </button>
          </div>
        </form>
      )}
    </div>
  );
};
