import React, { useEffect, useMemo, useState } from 'react';
import { RotateCcw, Search, ShieldAlert, X } from 'lucide-react';
import { ApiError } from '../platform/apiClient';
import { pharmaApi } from '../services/pharmaApi';
import {
  InventoryItemSummaryDto,
  RefundMode,
  ReturnReason,
  SalesBillDto,
  SalesBillItemDto,
  SalesReturnDto,
  StockDisposition,
  StoreSettingsDto,
} from '../types';
import { formatMoney, round2 } from '../utils/formatters';

interface SalesReturnModalProps {
  bill: SalesBillDto | null; // null = Walk-in / unbilled return
  storeSettings: StoreSettingsDto;
  onClose: () => void;
  onCreated: (created: SalesReturnDto) => void;
}

interface InvoiceLineReturnState {
  billItem: SalesBillItemDto;
  returnBaseUnits: number;
  disposition: StockDisposition;
}

interface WalkInLineDraft {
  rowId: string;
  itemId: number | '';
  batchId: number | '';
  returnBaseUnits: number;
  disposition: StockDisposition;
}

const REASONS: Array<{ value: ReturnReason; label: string }> = [
  { value: 'WRONG_MEDICINE', label: 'Wrong Medicine Dispensed' },
  { value: 'DOCTOR_CHANGED_RX', label: 'Doctor Changed Prescription' },
  { value: 'EXCESS_QUANTITY', label: 'Excess Quantity Returned' },
  { value: 'ADVERSE_REACTION', label: 'Adverse Reaction / Allergy' },
  { value: 'DAMAGED_DEFECTIVE', label: 'Damaged / Broken Strip / Cold-Chain' },
  { value: 'NEAR_EXPIRY_COMPLAINT', label: 'Near-Expiry Complaint' },
  { value: 'OTHER', label: 'Other Reason' },
];

export const SalesReturnModal: React.FC<SalesReturnModalProps> = ({
  bill,
  storeSettings,
  onClose,
  onCreated,
}) => {
  const currency = storeSettings.currencySymbol || 'Rs';

  const [returnReason, setReturnReason] = useState<ReturnReason>('EXCESS_QUANTITY');
  const [refundMode, setRefundMode] = useState<RefundMode>('CASH');
  const [customerName, setCustomerName] = useState(bill?.customerName ?? 'Walk-in Customer');
  const [customerPhone, setCustomerPhone] = useState(bill?.customerPhone ?? '');
  const [supervisorPin, setSupervisorPin] = useState('');
  const [notes, setNotes] = useState('');

  // Invoice-linked line states
  const [invoiceLines, setInvoiceLines] = useState<InvoiceLineReturnState[]>(() =>
    bill
      ? bill.items.map((bi) => ({
          billItem: bi,
          returnBaseUnits: 0,
          disposition: 'RESELLABLE_TO_BATCH',
        }))
      : []
  );

  // Walk-in return states
  const [inventoryCatalog, setInventoryCatalog] = useState<InventoryItemSummaryDto[]>([]);
  const [walkInQuery, setWalkInQuery] = useState('');
  const [walkInLines, setWalkInLines] = useState<WalkInLineDraft[]>([
    {
      rowId: 'wr-1',
      itemId: '',
      batchId: '',
      returnBaseUnits: 1,
      disposition: 'RESELLABLE_TO_BATCH',
    },
  ]);

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!bill) {
      void pharmaApi.listInventory().then(setInventoryCatalog).catch(() => null);
    }
  }, [bill]);

  const inventoryMap = useMemo(() => {
    const m = new Map<number, InventoryItemSummaryDto>();
    inventoryCatalog.forEach((entry) => m.set(entry.item.id, entry));
    return m;
  }, [inventoryCatalog]);

  const requiresSupervisorPin = useMemo(() => {
    if (bill) {
      return invoiceLines.some(
        (l) => l.returnBaseUnits > 0 && l.billItem.drugSchedule !== 'GENERAL'
      );
    }
    return walkInLines.some((w) => {
      if (w.itemId === '' || w.returnBaseUnits <= 0) return false;
      const item = inventoryMap.get(Number(w.itemId))?.item;
      return item != null && item.drugSchedule !== 'GENERAL';
    });
  }, [bill, invoiceLines, walkInLines, inventoryMap]);

  const previewTotals = useMemo(() => {
    let gross = 0;
    let discount = 0;
    let tax = 0;
    let net = 0;

    if (bill) {
      for (const l of invoiceLines) {
        if (l.returnBaseUnits <= 0 || l.billItem.baseUnitsDeducted <= 0) continue;
        const billed = l.billItem.baseUnitsDeducted;
        const oldR = l.billItem.returnedBaseUnits;
        const newR = Math.min(billed, oldR + l.returnBaseUnits);
        const prorate = (amt: number, u: number) => round2((amt * u) / billed);

        const g = round2(prorate(l.billItem.lineGrossAmount, newR) - prorate(l.billItem.lineGrossAmount, oldR));
        const tNet = round2(prorate(l.billItem.taxableAmount, newR) - prorate(l.billItem.taxableAmount, oldR));
        const tTax = round2(prorate(l.billItem.taxAmount, newR) - prorate(l.billItem.taxAmount, oldR));
        const d = Math.max(0, round2(g - tNet));

        gross = round2(gross + g);
        discount = round2(discount + d);
        tax = round2(tax + tTax);
        net = round2(net + tNet + tTax);
      }
    } else {
      for (const w of walkInLines) {
        if (w.itemId === '' || w.batchId === '' || w.returnBaseUnits <= 0) continue;
        const summary = inventoryMap.get(Number(w.itemId));
        const batch = summary?.batches.find((b) => b.id === Number(w.batchId));
        if (!summary || !batch) continue;
        const g = round2((batch.mrpPerPack * w.returnBaseUnits) / summary.item.unitsPerPack);
        const tx = round2((g * summary.item.taxRatePercent) / 100);
        gross = round2(gross + g);
        tax = round2(tax + tx);
        net = round2(net + g + tx);
      }
    }

    return { gross, discount, tax, net };
  }, [bill, invoiceLines, walkInLines, inventoryMap]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    let itemsPayload: Array<{
      originalBillItemId?: number | null;
      itemId: number;
      batchId: number;
      returnedBaseUnits: number;
      stockDisposition: StockDisposition;
    }> = [];

    if (bill) {
      itemsPayload = invoiceLines
        .filter((l) => l.returnBaseUnits > 0 && l.billItem.batchId != null)
        .map((l) => ({
          originalBillItemId: l.billItem.id,
          itemId: l.billItem.itemId,
          batchId: l.billItem.batchId as number,
          returnedBaseUnits: l.returnBaseUnits,
          stockDisposition: l.disposition,
        }));
    } else {
      itemsPayload = walkInLines
        .filter((w) => w.itemId !== '' && w.batchId !== '' && w.returnBaseUnits > 0)
        .map((w) => ({
          originalBillItemId: null,
          itemId: Number(w.itemId),
          batchId: Number(w.batchId),
          returnedBaseUnits: w.returnBaseUnits,
          stockDisposition: w.disposition,
        }));
    }

    if (itemsPayload.length === 0) {
      setError('Specify a positive return quantity for at least one medicine item.');
      return;
    }

    if (requiresSupervisorPin && !supervisorPin.trim()) {
      setError('Controlled / narcotic drug return requires an Admin or Pharmacist Supervisor PIN.');
      return;
    }

    setSubmitting(true);
    try {
      const created = await pharmaApi.createSalesReturn({
        originalBillId: bill?.id ?? null,
        customerId: bill?.customerId ?? null,
        customerName: customerName.trim() || 'Walk-in Customer',
        customerPhone: customerPhone.trim(),
        returnReason,
        refundMode,
        supervisorPin: requiresSupervisorPin ? supervisorPin.trim() : null,
        notes: notes.trim(),
        items: itemsPayload,
      });
      onCreated(created);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to process sales return');
    } finally {
      setSubmitting(false);
    }
  };

  const filteredCatalog = useMemo(() => {
    const q = walkInQuery.trim().toLowerCase();
    if (!q) return inventoryCatalog.slice(0, 40);
    return inventoryCatalog
      .filter(
        (e) =>
          e.item.brandName.toLowerCase().includes(q) ||
          e.item.genericSalt.toLowerCase().includes(q)
      )
      .slice(0, 40);
  }, [inventoryCatalog, walkInQuery]);

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-3 sm:p-5">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-[940px] max-h-[92vh] flex flex-col overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            <RotateCcw className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h2 className="text-sm font-semibold text-[#0F172A]">
                {bill
                  ? `Sales Return Against ${bill.invoiceNumber}`
                  : 'Walk-In / Unbilled Exchange Sales Return'}
              </h2>
              <p className="text-[11px] text-[#64748B]">
                Supports partial loose base-unit returns, multi-stage returns, and resellable vs. quarantine stock routing.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex-1 overflow-auto p-4 space-y-4 text-xs">
          {error && (
            <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
              {error}
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Return Reason *</label>
              <select
                value={returnReason}
                onChange={(e) => setReturnReason(e.target.value as ReturnReason)}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
              >
                {REASONS.map((r) => (
                  <option key={r.value} value={r.value}>
                    {r.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">Refund Mode *</label>
              <select
                value={refundMode}
                onChange={(e) => setRefundMode(e.target.value as RefundMode)}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white"
              >
                <option value="CASH">Cash Refund</option>
                <option value="QR_DIGITAL">QR / Digital Transfer</option>
                <option value="CUSTOMER_CREDIT_NOTE">Customer Credit Note (Khata)</option>
              </select>
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">Customer / Patient</label>
              <input
                type="text"
                value={customerName}
                onChange={(e) => setCustomerName(e.target.value)}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">
                Phone {refundMode === 'CUSTOMER_CREDIT_NOTE' && !bill?.customerId ? '*' : ''}
              </label>
              <input
                type="text"
                value={customerPhone}
                onChange={(e) => setCustomerPhone(e.target.value)}
                placeholder="Required for Credit Note"
                className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
              />
            </div>
          </div>

          {bill ? (
            <div className="border border-[#E2E8F0] rounded-lg overflow-hidden">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="bg-[#F8FAFC] border-b border-[#E2E8F0] text-[11px] uppercase text-[#64748B]">
                    <th className="py-2 px-3">Medicine & Batch</th>
                    <th className="py-2 px-2 text-right">Billed (Base)</th>
                    <th className="py-2 px-2 text-right">Already Ret.</th>
                    <th className="py-2 px-2 text-right">Remaining</th>
                    <th className="py-2 px-2 text-right">Return Qty (Base Units)</th>
                    <th className="py-2 px-3">Stock Disposition</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E2E8F0]">
                  {invoiceLines.map((row, idx) => {
                    const bi = row.billItem;
                    const rem = bi.remainingReturnableBaseUnits;
                    return (
                      <tr key={bi.id} className={rem === 0 ? 'opacity-50' : ''}>
                        <td className="py-2.5 px-3">
                          <div className="font-semibold text-[#0F172A]">
                            {bi.itemBrandName}
                            {bi.drugSchedule !== 'GENERAL' && (
                              <span className="ml-1.5 px-1 py-0.5 text-[9px] rounded border border-red-200 bg-red-50 text-[#B91C1C]">
                                CONTROLLED
                              </span>
                            )}
                          </div>
                          <div className="font-mono-num text-[10px] text-[#64748B]">
                            Batch {bi.batchNumber ?? '-'} · {bi.unitsPerPack} base/pack ·MRP{' '}
                            {formatMoney(bi.unitMrpPerPack, currency)}
                          </div>
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num">
                          {bi.baseUnitsDeducted}
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num text-[#B45309]">
                          {bi.returnedBaseUnits}
                        </td>
                        <td className="py-2.5 px-2 text-right font-mono-num font-semibold text-[#047857]">
                          {rem}
                        </td>
                        <td className="py-2.5 px-2 text-right">
                          <div className="inline-flex items-center gap-1">
                            <input
                              type="number"
                              min={0}
                              max={rem}
                              disabled={rem <= 0}
                              value={row.returnBaseUnits}
                              onChange={(e) => {
                                const v = Math.min(
                                  rem,
                                  Math.max(0, Number.parseInt(e.target.value, 10) || 0)
                                );
                                setInvoiceLines((prev) =>
                                  prev.map((l, i) =>
                                    i === idx ? { ...l, returnBaseUnits: v } : l
                                  )
                                );
                              }}
                              className="w-20 px-2 py-1 text-right font-mono-num border border-[#CBD5E1] rounded"
                            />
                            {rem > 0 && (
                              <button
                                type="button"
                                onClick={() =>
                                  setInvoiceLines((prev) =>
                                    prev.map((l, i) =>
                                      i === idx ? { ...l, returnBaseUnits: rem } : l
                                    )
                                  )
                                }
                                className="px-1.5 py-1 text-[10px] border border-[#CBD5E1] rounded hover:bg-[#F8FAFC] cursor-pointer"
                              >
                                All
                              </button>
                            )}
                          </div>
                        </td>
                        <td className="py-2.5 px-3">
                          <select
                            value={row.disposition}
                            disabled={rem <= 0}
                            onChange={(e) => {
                              const d = e.target.value as StockDisposition;
                              setInvoiceLines((prev) =>
                                prev.map((l, i) =>
                                  i === idx ? { ...l, disposition: d } : l
                                )
                              );
                            }}
                            className="w-full px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                          >
                            <option value="RESELLABLE_TO_BATCH">Resellable → Restore to Batch</option>
                            <option value="QUARANTINE_DAMAGED">Damaged / Cold-Chain → Quarantine</option>
                            <option value="QUARANTINE_EXPIRED">Expired → Quarantine</option>
                          </select>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="space-y-2 border border-[#E2E8F0] rounded-lg p-3">
              <div className="relative max-w-sm">
                <Search className="w-3.5 h-3.5 text-[#64748B] absolute left-2.5 top-2" />
                <input
                  type="text"
                  value={walkInQuery}
                  onChange={(e) => setWalkInQuery(e.target.value)}
                  placeholder="Filter medicine list..."
                  className="w-full pl-8 pr-3 py-1 border border-[#CBD5E1] rounded"
                />
              </div>

              {walkInLines.map((w, idx) => {
                const selectedSummary = w.itemId !== '' ? inventoryMap.get(Number(w.itemId)) : undefined;
                return (
                  <div key={w.rowId} className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center">
                    <select
                      value={w.itemId}
                      onChange={(e) => {
                        const id = e.target.value ? Number(e.target.value) : '';
                        const summary = id !== '' ? inventoryMap.get(id) : undefined;
                        setWalkInLines((prev) =>
                          prev.map((row, i) =>
                            i === idx
                              ? {
                                  ...row,
                                  itemId: id,
                                  batchId: summary?.batches[0]?.id ?? '',
                                }
                              : row
                          )
                        );
                      }}
                      className="sm:col-span-4 px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                    >
                      <option value="">Select medicine...</option>
                      {filteredCatalog.map((c) => (
                        <option key={c.item.id} value={c.item.id}>
                          {c.item.brandName} ({c.item.unitsPerPack}/pack)
                        </option>
                      ))}
                    </select>

                    <select
                      value={w.batchId}
                      onChange={(e) => {
                        const bid = e.target.value ? Number(e.target.value) : '';
                        setWalkInLines((prev) =>
                          prev.map((row, i) => (i === idx ? { ...row, batchId: bid } : row))
                        );
                      }}
                      className="sm:col-span-3 px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded bg-white"
                    >
                      <option value="">Select batch...</option>
                      {selectedSummary?.batches.map((b) => (
                        <option key={b.id} value={b.id}>
                          {b.batchNumber} (Exp {b.expiryDate})
                        </option>
                      ))}
                    </select>

                    <input
                      type="number"
                      min={1}
                      value={w.returnBaseUnits}
                      onChange={(e) => {
                        const qty = Math.max(1, Number.parseInt(e.target.value, 10) || 1);
                        setWalkInLines((prev) =>
                          prev.map((row, i) => (i === idx ? { ...row, returnBaseUnits: qty } : row))
                        );
                      }}
                      className="sm:col-span-2 px-2 py-1.5 text-right font-mono-num border border-[#CBD5E1] rounded"
                      placeholder="Units"
                    />

                    <select
                      value={w.disposition}
                      onChange={(e) => {
                        const d = e.target.value as StockDisposition;
                        setWalkInLines((prev) =>
                          prev.map((row, i) => (i === idx ? { ...row, disposition: d } : row))
                        );
                      }}
                      className="sm:col-span-3 px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
                    >
                      <option value="RESELLABLE_TO_BATCH">Resellable</option>
                      <option value="QUARANTINE_DAMAGED">Quarantine Damaged</option>
                      <option value="QUARANTINE_EXPIRED">Quarantine Expired</option>
                    </select>
                  </div>
                );
              })}
            </div>
          )}

          {requiresSupervisorPin && (
            <div className="p-3 rounded-lg border border-[#FECACA] bg-[#FEF2F2] flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2 text-[#B91C1C]">
                <ShieldAlert className="w-4 h-4 shrink-0" />
                <div>
                  <div className="font-semibold">Controlled Substance Supervisor PIN Required</div>
                  <div className="text-[11px]">
                    Enter Admin or Pharmacist quick PIN to authorize reverse entry in the Controlled Drug Register.
                  </div>
                </div>
              </div>
              <input
                type="password"
                inputMode="numeric"
                required
                value={supervisorPin}
                onChange={(e) => setSupervisorPin(e.target.value)}
                placeholder="Supervisor PIN (e.g. 1111 / 2222)"
                className="w-48 px-3 py-1.5 font-mono-num bg-white border border-[#FECACA] rounded"
              />
            </div>
          )}

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 items-end pt-1">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Return Notes</label>
              <input
                type="text"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Optional clinical or packaging observation"
                className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded"
              />
            </div>

            <div className="p-3 rounded border border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
              <div className="space-y-0.5 font-mono-num text-[11px] text-[#475569]">
                <div>Gross: {formatMoney(previewTotals.gross, currency)} · Disc Reversed: -{formatMoney(previewTotals.discount, currency)}</div>
                <div>Tax Refund: {formatMoney(previewTotals.tax, currency)}</div>
              </div>
              <div className="text-right">
                <div className="text-[10px] uppercase font-semibold text-[#64748B]">Net Refund</div>
                <div className="font-mono-num text-lg font-bold text-[#0F766E]">
                  {formatMoney(previewTotals.net, currency)}
                </div>
              </div>
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2 border-t border-[#E2E8F0]">
            <button
              type="button"
              onClick={onClose}
              className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white font-semibold cursor-pointer"
            >
              {submitting ? 'Processing Return...' : 'Complete Return & Open Slip'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
