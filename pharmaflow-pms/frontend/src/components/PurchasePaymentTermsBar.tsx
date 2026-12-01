import React from 'react';
import { formatMoney } from '../utils/formatters';

export type PurchasePaymentModeOption = 'CREDIT' | 'CASH' | 'BANK_TRANSFER' | 'UPI_ONLINE' | 'CHEQUE';

export interface PurchasePaymentTermsState {
  paymentMode: PurchasePaymentModeOption;
  amountPaid: string;
  creditDays: number;
  dueDate: string;
  paymentReference: string;
}

export function addDaysIso(baseDate: string, days: number): string {
  const safeDate = baseDate || new Date().toISOString().slice(0, 10);
  const dt = new Date(`${safeDate}T00:00:00Z`);
  if (Number.isNaN(dt.getTime())) return safeDate;
  dt.setUTCDate(dt.getUTCDate() + Math.max(0, days));
  return dt.toISOString().slice(0, 10);
}

interface PurchasePaymentTermsBarProps {
  value: PurchasePaymentTermsState;
  onChange: React.Dispatch<React.SetStateAction<PurchasePaymentTermsState>>;
  invoiceDate: string;
  grandTotal: number;
  currency: string;
}

export const PurchasePaymentTermsBar: React.FC<PurchasePaymentTermsBarProps> = ({
  value,
  onChange,
  invoiceDate,
  grandTotal,
  currency,
}) => {
  const parsedPaid = Math.max(0, Math.min(grandTotal, Number.parseFloat(value.amountPaid) || 0));
  const balanceAdded = Math.max(0, Math.round((grandTotal - parsedPaid) * 100) / 100);
  const statusLabel =
    grandTotal <= 0
      ? 'DRAFT'
      : balanceAdded === 0
        ? 'PAID'
        : parsedPaid > 0
          ? 'PARTIAL CREDIT'
          : 'ON CREDIT';

  const handleModeChange = (mode: PurchasePaymentModeOption) => {
    onChange((prev) => ({
      ...prev,
      paymentMode: mode,
      amountPaid: mode === 'CREDIT' ? '0.00' : grandTotal.toFixed(2),
    }));
  };

  const handleCreditDaysChange = (daysRaw: string) => {
    const days = Math.max(0, Number.parseInt(daysRaw, 10) || 0);
    onChange((prev) => ({
      ...prev,
      creditDays: days,
      dueDate: addDaysIso(invoiceDate, days),
    }));
  };

  return (
    <div className="px-4 py-3 bg-[#F8FAFC] border-t border-[#E2E8F0] space-y-2.5 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-[11px] font-semibold uppercase tracking-wider text-[#334155]">
          Distributor Payment &amp; Credit Terms
        </span>
        <span
          className={`px-2 py-0.5 rounded-full text-[11px] font-semibold font-mono-num border ${
            balanceAdded === 0
              ? 'bg-[#DCFCE7] text-[#15803D] border-[#86EFAC]'
              : 'bg-[#FEF3C7] text-[#B45309] border-[#FCD34D]'
          }`}
        >
          {statusLabel} · Added to Supplier Payable: {formatMoney(balanceAdded, currency)}
        </span>
      </div>

      <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5 items-end">
        <div>
          <label className="block text-[11px] font-medium text-[#475569] mb-1">Payment Mode</label>
          <select
            value={value.paymentMode}
            onChange={(e) => handleModeChange(e.target.value as PurchasePaymentModeOption)}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
          >
            <option value="CREDIT">On Credit / Ledger</option>
            <option value="CASH">Cash Paid Now</option>
            <option value="BANK_TRANSFER">Bank Transfer (NEFT/RTGS)</option>
            <option value="UPI_ONLINE">UPI / Online Transfer</option>
            <option value="CHEQUE">Cheque</option>
          </select>
        </div>

        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="text-[11px] font-medium text-[#475569]">
              Amount Paid ({currency})
            </label>
            <button
              type="button"
              onClick={() =>
                onChange((p) => ({
                  ...p,
                  amountPaid: grandTotal.toFixed(2),
                  paymentMode: p.paymentMode === 'CREDIT' ? 'BANK_TRANSFER' : p.paymentMode,
                }))
              }
              className="text-[10px] font-semibold text-[#0F766E] hover:underline cursor-pointer"
            >
              Full
            </button>
          </div>
          <input
            type="number"
            min={0}
            step="0.01"
            value={value.amountPaid}
            onChange={(e) => onChange((p) => ({ ...p, amountPaid: e.target.value }))}
            placeholder="0.00"
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
          />
        </div>

        <div>
          <label className="block text-[11px] font-medium text-[#475569] mb-1">Credit Days</label>
          <input
            type="number"
            min={0}
            value={value.creditDays}
            onChange={(e) => handleCreditDaysChange(e.target.value)}
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
          />
        </div>

        <div>
          <label className="block text-[11px] font-medium text-[#475569] mb-1">Due Date</label>
          <input
            type="date"
            value={value.dueDate}
            onChange={(e) => onChange((p) => ({ ...p, dueDate: e.target.value }))}
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
          />
        </div>

        <div>
          <label className="block text-[11px] font-medium text-[#475569] mb-1">Payment Ref #</label>
          <input
            type="text"
            value={value.paymentReference}
            onChange={(e) => onChange((p) => ({ ...p, paymentReference: e.target.value }))}
            placeholder="Cheque / UTR / UPI ref"
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
          />
        </div>
      </div>
    </div>
  );
};
