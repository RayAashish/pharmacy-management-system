import React, { useState } from 'react';
import { Printer, X } from 'lucide-react';
import { StoreLogo } from './StoreLogo';
import { printerAdapter } from '../platform/printer';
import { PaperSize, SupplierReturnDto } from '../types';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney } from '../utils/formatters';

interface SupplierDebitNoteModalProps {
  supplierReturn: SupplierReturnDto;
  onClose: () => void;
}

export const SupplierDebitNoteModal: React.FC<SupplierDebitNoteModalProps> = ({
  supplierReturn,
  onClose,
}) => {
  const settings = supplierReturn.storeSettings;
  const [paperSize, setPaperSize] = useState<PaperSize>('A4');
  const currency = settings.currencySymbol || 'Rs';
  const dt = formatDualDate(supplierReturn.createdAt, settings.calendarMode);
  const isA4 = paperSize === 'A4';
  const containerWidth = paperSize === '80MM' ? 'w-[340px]' : 'w-full max-w-[740px]';

  const handlePrint = async () => {
    await printerAdapter.printActiveReceipt({
      paperSize,
      documentTitle: supplierReturn.debitNoteNumber,
    });
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-3 sm:p-5">
      <div className="bg-white border border-[#E2E8F0] rounded-lg max-h-[92vh] w-full max-w-[820px] flex flex-col overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
          <div className="flex items-center gap-3">
            <span className="text-sm font-semibold text-[#0F172A]">
              Supplier Debit Note · {supplierReturn.debitNoteNumber}
            </span>
            <div className="inline-flex rounded border border-[#CBD5E1] bg-white overflow-hidden text-xs">
              {(['A4', '80MM'] as PaperSize[]).map((sz) => (
                <button
                  key={sz}
                  type="button"
                  onClick={() => setPaperSize(sz)}
                  className={`px-2.5 py-1 font-medium cursor-pointer ${
                    paperSize === sz ? 'bg-[#0F766E] text-white' : 'text-[#475569] hover:bg-[#F8FAFC]'
                  }`}
                >
                  {sz}
                </button>
              ))}
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => void handlePrint()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white text-xs font-medium cursor-pointer"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>Print {paperSize}</span>
            </button>
            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-auto bg-[#F1F5F9] p-4 sm:p-6 flex justify-center">
          <div
            id="pharmaflow-printable-receipt"
            className={`${containerWidth} bg-white border border-[#CBD5E1] text-[#0F172A] ${
              isA4 ? 'p-8 text-xs' : 'p-4 text-[11px]'
            } leading-snug`}
          >
            <div className="flex items-start justify-between border-b border-[#CBD5E1] pb-4 mb-4">
              <div className="flex items-center gap-3">
                <StoreLogo logoUrl={settings.logoUrl} storeName={settings.storeName} size={56} />
                <div>
                  <div className="text-base font-bold uppercase">{settings.storeName}</div>
                  <div className="text-[10px] text-[#475569]">{settings.legalName}</div>
                  <div className="text-[10px] text-[#475569]">{settings.address}</div>
                </div>
              </div>
              <div className="text-right text-[11px] space-y-0.5">
                <div className="inline-block px-2 py-0.5 border border-[#B45309] text-[#B45309] font-bold uppercase text-[10px]">
                  PURCHASE RETURN DEBIT NOTE
                </div>
                <div className="font-mono-num font-bold">{supplierReturn.debitNoteNumber}</div>
                <div className="font-mono-num text-[#64748B]">Date: {supplierReturn.returnDate}</div>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-4 mb-4 p-3 bg-[#F8FAFC] border border-[#E2E8F0]">
              <div>
                <div className="text-[10px] uppercase text-[#64748B] font-semibold">Supplier</div>
                <div className="font-semibold">{supplierReturn.supplierName}</div>
                <div className="font-mono-num text-[11px] text-[#475569]">
                  Tax ID: {supplierReturn.supplierTaxId || '—'} · Tel: {supplierReturn.supplierPhone || '—'}
                </div>
              </div>
              <div className="text-right">
                <div className="text-[10px] uppercase text-[#64748B] font-semibold">Processed By</div>
                <div className="font-mono-num">
                  {supplierReturn.terminalDisplayName} · {supplierReturn.createdBy}
                </div>
                <div className="font-mono-num text-[10px] text-[#64748B]">{dt.primary}</div>
              </div>
            </div>

            <table className="w-full border-collapse mb-4 text-xs">
              <thead>
                <tr className="border-y border-[#0F172A] text-[11px] text-left">
                  <th className="py-1.5">#</th>
                  <th className="py-1.5">Medicine / Batch / Exp</th>
                  <th className="py-1.5">Reason</th>
                  <th className="py-1.5 text-right">Returned Qty</th>
                  <th className="py-1.5 text-right">Rate/Pack</th>
                  <th className="py-1.5 text-right">Credit Amt</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {supplierReturn.items.map((line, idx) => (
                  <tr key={line.id}>
                    <td className="py-1.5 font-mono-num">{idx + 1}</td>
                    <td className="py-1.5">
                      <div className="font-semibold">{line.itemBrandName}</div>
                      <div className="font-mono-num text-[10px] text-[#64748B]">
                        Batch {line.batchNumber} · Exp {line.expiryDate}
                      </div>
                    </td>
                    <td className="py-1.5 text-[11px] text-[#475569]">{line.reason}</td>
                    <td className="py-1.5 text-right font-mono-num">{line.unitsDisplay}</td>
                    <td className="py-1.5 text-right font-mono-num">
                      {formatMoney(line.purchaseRatePerPack, currency)}
                    </td>
                    <td className="py-1.5 text-right font-mono-num font-semibold">
                      {formatMoney(line.lineTotal, currency)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>

            <div className="flex justify-end">
              <div className="w-64 space-y-1 font-mono-num text-xs">
                <div className="flex justify-between">
                  <span className="text-[#475569]">Subtotal Debit</span>
                  <span>{formatMoney(supplierReturn.subtotal, currency)}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#475569]">Tax Reversal</span>
                  <span>{formatMoney(supplierReturn.taxAmount, currency)}</span>
                </div>
                <div className="flex justify-between pt-1 border-t border-[#0F172A] text-sm font-bold">
                  <span>TOTAL DEBIT NOTE</span>
                  <span>{formatMoney(supplierReturn.totalAmount, currency)}</span>
                </div>
              </div>
            </div>

            <div className="mt-4 pt-2 border-t border-dashed border-[#94A3B8] text-center text-[10px] text-[#64748B] font-medium">
              Powered by NepalPharma
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
