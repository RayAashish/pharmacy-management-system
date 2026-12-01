import React, { useMemo } from 'react';
import { Calendar, Plus, Trash2 } from 'lucide-react';
import { PurchasePaymentSplitInput } from '../types';
import { formatMoney, round2 } from '../utils/formatters';

export interface SplitPaymentDraftRow {
  id: string;
  paymentMode: string;
  amount: string;
  referenceNumber: string;
  chequeDate: string;
  notes: string;
}

export const PURCHASE_AND_SETTLEMENT_MODES: Array<{ value: string; label: string }> = [
  { value: 'CASH', label: 'Cash' },
  { value: 'BANK_TRANSFER', label: 'Bank Transfer / NEFT / IPS' },
  { value: 'CHEQUE', label: 'Cheque' },
  { value: 'UPI_ONLINE', label: 'UPI / ConnectIPS' },
  { value: 'FONEPAY_QR', label: 'Fonepay / QR' },
  { value: 'CARD', label: 'Card / POS' },
];

export const KHATA_SPLIT_MODES: Array<{ value: string; label: string }> = [
  { value: 'CASH', label: 'Cash' },
  { value: 'QR_DIGITAL', label: 'Fonepay / QR Digital' },
  { value: 'BANK_TRANSFER', label: 'Bank Transfer / ConnectIPS' },
  { value: 'CHEQUE', label: 'Cheque' },
  { value: 'UPI_ONLINE', label: 'UPI Online' },
  { value: 'CARD', label: 'Card / POS' },
];

export function createEmptySplitRow(defaultMode = 'CASH', amount = ''): SplitPaymentDraftRow {
  return {
    id: `split-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
    paymentMode: defaultMode,
    amount,
    referenceNumber: '',
    chequeDate: '',
    notes: '',
  };
}

export function serializeSplitRows(rows: SplitPaymentDraftRow[]): PurchasePaymentSplitInput[] {
  return rows
    .map((r) => ({
      paymentMode: r.paymentMode,
      amount: round2(Number(r.amount || 0)),
      referenceNumber: r.referenceNumber.trim() || null,
      chequeDate: r.paymentMode === 'CHEQUE' && r.chequeDate.trim() ? r.chequeDate.trim() : null,
      notes: r.notes.trim() || null,
    }))
    .filter((r) => Number.isFinite(r.amount) && r.amount > 0);
}

interface PurchaseSplitPaymentPanelProps {
  title?: string;
  totalAmount: number;
  currency?: string;
  splits: SplitPaymentDraftRow[];
  onSplitsChange: (next: SplitPaymentDraftRow[]) => void;
  allowCreditPresets?: boolean;
  creditDays?: number;
  onCreditDaysChange?: (days: number) => void;
  invoiceDate?: string;
  modeOptions?: Array<{ value: string; label: string }>;
  remainingLabel?: string;
  maxAmountLabel?: string;
  onQuickSubmit?: () => void;
}

export const PurchaseSplitPaymentPanel: React.FC<PurchaseSplitPaymentPanelProps> = ({
  title = 'Multi-Split Payment & Credit Settlement',
  totalAmount,
  currency = 'Rs',
  splits,
  onSplitsChange,
  allowCreditPresets = false,
  creditDays = 30,
  onCreditDaysChange,
  invoiceDate,
  modeOptions = PURCHASE_AND_SETTLEMENT_MODES,
  remainingLabel = allowCreditPresets ? 'Added to Payable (Credit)' : 'Remaining Balance',
  maxAmountLabel = allowCreditPresets ? 'Invoice Total' : 'Payable Balance',
}) => {
  const paidTotal = useMemo(
    () =>
      round2(
        splits.reduce((sum, s) => {
          const val = Number(s.amount || 0);
          return sum + (Number.isFinite(val) && val > 0 ? val : 0);
        }, 0)
      ),
    [splits]
  );

  const exceedsTotal = totalAmount > 0 && paidTotal > totalAmount + 0.01;
  const remaining = Math.max(0, round2(totalAmount - paidTotal));

  const calculatedDueDate = useMemo(() => {
    if (!invoiceDate) return '';
    const d = new Date(`${invoiceDate}T00:00:00Z`);
    if (Number.isNaN(d.getTime())) return '';
    d.setUTCDate(d.getUTCDate() + Math.max(0, creditDays || 0));
    return d.toISOString().slice(0, 10);
  }, [invoiceDate, creditDays]);

  const apply100PercentCredit = () => {
    onSplitsChange([]);
  };

  const applyFullPaid = () => {
    if (totalAmount <= 0) return;
    const primaryMode = splits[0]?.paymentMode || modeOptions[0]?.value || 'BANK_TRANSFER';
    onSplitsChange([
      {
        ...createEmptySplitRow(primaryMode, totalAmount.toFixed(2)),
        referenceNumber: splits[0]?.referenceNumber || '',
      },
    ]);
  };

  const applyPartialSplitPreset = () => {
    if (splits.length > 0) return;
    const suggested = totalAmount > 0 ? round2(totalAmount / 2).toFixed(2) : '';
    onSplitsChange([createEmptySplitRow(modeOptions[0]?.value || 'CASH', suggested)]);
  };

  const addSplitRow = () => {
    const defaultMode =
      splits.length === 0
        ? modeOptions[0]?.value || 'CASH'
        : splits[splits.length - 1].paymentMode === 'CASH'
          ? 'BANK_TRANSFER'
          : 'CHEQUE';
    const nextAmt = remaining > 0 ? remaining.toFixed(2) : '';
    onSplitsChange([...splits, createEmptySplitRow(defaultMode, nextAmt)]);
  };

  const updateRow = (id: string, patch: Partial<SplitPaymentDraftRow>) => {
    onSplitsChange(splits.map((r) => (r.id === id ? { ...r, ...patch } : r)));
  };

  const removeRow = (id: string) => {
    onSplitsChange(splits.filter((r) => r.id !== id));
  };

  const fillRemainingIntoRow = (id: string) => {
    const otherPaid = round2(
      splits.reduce((sum, s) => {
        if (s.id === id) return sum;
        const val = Number(s.amount || 0);
        return sum + (Number.isFinite(val) && val > 0 ? val : 0);
      }, 0)
    );
    const fillAmt = Math.max(0, round2(totalAmount - otherPaid));
    updateRow(id, { amount: fillAmt.toFixed(2) });
  };

  return (
    <div className="rounded-lg border border-[#CBD5E1] bg-[#F8FAFC] p-3 space-y-2.5 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="font-semibold text-[#0F172A]">{title}</span>
        <div className="flex flex-wrap items-center gap-1.5">
          {allowCreditPresets && (
            <>
              <button
                type="button"
                onClick={apply100PercentCredit}
                className={`px-2 py-1 rounded border font-medium cursor-pointer ${
                  splits.length === 0
                    ? 'bg-[#FFFBEB] border-[#F59E0B] text-[#B45309]'
                    : 'bg-white border-[#CBD5E1] text-[#334155] hover:bg-[#F1F5F9]'
                }`}
              >
                100% Credit ({currency} 0 Paid Now)
              </button>
              <button
                type="button"
                onClick={applyPartialSplitPreset}
                className={`px-2 py-1 rounded border font-medium cursor-pointer ${
                  splits.length > 0 && remaining > 0.01
                    ? 'bg-[#F0FDFA] border-[#0F766E] text-[#0F766E]'
                    : 'bg-white border-[#CBD5E1] text-[#334155] hover:bg-[#F1F5F9]'
                }`}
              >
                Partial / Split Payment
              </button>
              <button
                type="button"
                onClick={applyFullPaid}
                className={`px-2 py-1 rounded border font-medium cursor-pointer ${
                  totalAmount > 0 && remaining <= 0.01 && splits.length > 0
                    ? 'bg-[#ECFDF5] border-[#059669] text-[#047857]'
                    : 'bg-white border-[#CBD5E1] text-[#334155] hover:bg-[#F1F5F9]'
                }`}
              >
                Paid in Full
              </button>
            </>
          )}
          <button
            type="button"
            onClick={addSplitRow}
            className="inline-flex items-center gap-1 px-2 py-1 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold cursor-pointer"
          >
            <Plus className="w-3 h-3" />
            <span>Add Payment Split</span>
          </button>
        </div>
      </div>

      {splits.length === 0 ? (
        <div className="px-3 py-2 rounded border border-dashed border-[#CBD5E1] bg-white text-[11px] text-[#64748B] flex flex-wrap items-center justify-between gap-2">
          <span>
            {allowCreditPresets
              ? 'Full invoice will be posted on Wholesale Credit (Accounts Payable). Click "+ Add Payment Split" to pay upfront by Cash, Bank Transfer, Cheque, or QR.'
              : 'No payment split rows added yet. Click "+ Add Payment Split" to record one or multiple payment methods.'}
          </span>
        </div>
      ) : (
        <div className="space-y-2">
          {splits.map((row, idx) => (
            <div
              key={row.id}
              className="grid grid-cols-12 gap-2 items-end bg-white border border-[#E2E8F0] rounded p-2"
            >
              <div className="col-span-12 sm:col-span-3">
                <label className="block text-[10px] font-medium text-[#64748B] mb-0.5">
                  Split #{idx + 1} Mode *
                </label>
                <select
                  value={row.paymentMode}
                  onChange={(e) => updateRow(row.id, { paymentMode: e.target.value })}
                  className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white text-xs"
                >
                  {modeOptions.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="col-span-6 sm:col-span-2">
                <div className="flex items-center justify-between mb-0.5">
                  <label className="text-[10px] font-medium text-[#64748B]">Amount ({currency}) *</label>
                  {totalAmount > 0 && (
                    <button
                      type="button"
                      onClick={() => fillRemainingIntoRow(row.id)}
                      className="text-[10px] text-[#0F766E] hover:underline font-medium cursor-pointer"
                    >
                      Fill Rem
                    </button>
                  )}
                </div>
                <input
                  type="number"
                  min={0.01}
                  step="0.01"
                  value={row.amount}
                  onChange={(e) => updateRow(row.id, { amount: e.target.value })}
                  placeholder="0.00"
                  className="w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>

              <div className={row.paymentMode === 'CHEQUE' ? 'col-span-6 sm:col-span-2' : 'col-span-12 sm:col-span-3'}>
                <label className="block text-[10px] font-medium text-[#64748B] mb-0.5">
                  {row.paymentMode === 'CHEQUE' ? 'Cheque # / Bank' : 'Ref / Txn #'}
                </label>
                <input
                  type="text"
                  value={row.referenceNumber}
                  onChange={(e) => updateRow(row.id, { referenceNumber: e.target.value })}
                  placeholder={row.paymentMode === 'CHEQUE' ? 'CHQ-10421' : 'Optional ref'}
                  className="w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded"
                />
              </div>

              {row.paymentMode === 'CHEQUE' && (
                <div className="col-span-6 sm:col-span-2">
                  <label className="block text-[10px] font-medium text-[#64748B] mb-0.5">Cheque Date</label>
                  <input
                    type="date"
                    value={row.chequeDate}
                    onChange={(e) => updateRow(row.id, { chequeDate: e.target.value })}
                    className="w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded"
                  />
                </div>
              )}

              <div className={row.paymentMode === 'CHEQUE' ? 'col-span-10 sm:col-span-2' : 'col-span-10 sm:col-span-3'}>
                <label className="block text-[10px] font-medium text-[#64748B] mb-0.5">Note</label>
                <input
                  type="text"
                  value={row.notes}
                  onChange={(e) => updateRow(row.id, { notes: e.target.value })}
                  placeholder="Optional note"
                  className="w-full px-2 py-1 border border-[#CBD5E1] rounded"
                />
              </div>

              <div className="col-span-2 sm:col-span-1 flex justify-end">
                <button
                  type="button"
                  onClick={() => removeRow(row.id)}
                  title="Remove split row"
                  className="p-1.5 rounded border border-[#E2E8F0] hover:bg-[#FEF2F2] text-[#64748B] hover:text-[#B91C1C] cursor-pointer"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {exceedsTotal && (
        <div className="px-2.5 py-1.5 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
          Payment splits ({formatMoney(paidTotal, currency)}) cannot exceed {maxAmountLabel} ({formatMoney(totalAmount, currency)}).
        </div>
      )}

      <div className="pt-1 flex flex-wrap items-center justify-between gap-3 border-t border-[#E2E8F0] text-[11px]">
        <div className="flex flex-wrap items-center gap-4 font-mono-num">
          <span>
            {maxAmountLabel}: <strong className="text-[#0F172A]">{formatMoney(totalAmount, currency)}</strong>
          </span>
          <span>
            Paid Now: <strong className="text-[#047857]">{formatMoney(paidTotal, currency)}</strong>
          </span>
          <span>
            {remainingLabel}:{' '}
            <strong className={remaining > 0 ? 'text-[#B45309]' : 'text-[#047857]'}>
              {formatMoney(remaining, currency)}
            </strong>
          </span>
        </div>

        {allowCreditPresets && onCreditDaysChange && (
          <div className="flex items-center gap-2">
            <Calendar className="w-3.5 h-3.5 text-[#64748B]" />
            <span className="text-[#64748B]">Credit Days:</span>
            <input
              type="number"
              min={0}
              max={365}
              value={creditDays}
              onChange={(e) => onCreditDaysChange(Math.max(0, Number(e.target.value || 0)))}
              className="w-14 px-1.5 py-0.5 font-mono-num border border-[#CBD5E1] rounded bg-white text-center"
            />
            {calculatedDueDate && (
              <span className="font-mono-num text-[#475569]">Due {calculatedDueDate}</span>
            )}
          </div>
        )}
      </div>
    </div>
  );
};
