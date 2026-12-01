import React, { useCallback, useEffect, useState } from 'react';
import { Printer, X } from 'lucide-react';
import { StoreLogo } from './StoreLogo';
import { printerAdapter } from '../platform/printer';
import { PaperSize, SalesBillDto } from '../types';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney, formatUnitLabel } from '../utils/formatters';

interface ReceiptPreviewModalProps {
  bill: SalesBillDto;
  onClose: () => void;
}

export const ReceiptPreviewModal: React.FC<ReceiptPreviewModalProps> = ({ bill, onClose }) => {
  const settings = bill.storeSettings;
  const [paperSize, setPaperSize] = useState<PaperSize>(settings.receiptPaperSize);
  const currency = settings.currencySymbol || 'Rs';
  const dateDisplay = formatDualDate(bill.finalizedAt ?? bill.createdAt, settings.calendarMode);

  const handlePrint = useCallback(async () => {
    await printerAdapter.printActiveReceipt({
      paperSize,
      documentTitle: bill.invoiceNumber ?? `Bill-${bill.id}`,
    });
  }, [paperSize, bill.invoiceNumber, bill.id]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'p') {
        e.preventDefault();
        void handlePrint();
      } else if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [handlePrint, onClose]);

  const isA4 = paperSize === 'A4';
  const containerWidth =
    paperSize === '58MM' ? 'w-[248px]' : paperSize === '80MM' ? 'w-[340px]' : 'w-full max-w-[740px]';

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-3 sm:p-5">
      <div className="bg-white border border-[#E2E8F0] rounded-lg max-h-[92vh] w-full max-w-[820px] flex flex-col overflow-hidden">
        {/* Toolbar */}
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-3">
            <span className="text-sm font-semibold text-[#0F172A]">
              Invoice Preview · {bill.invoiceNumber ?? `HELD #${bill.id}`}
            </span>
            <div className="inline-flex rounded border border-[#CBD5E1] bg-white overflow-hidden text-xs">
              {(['80MM', '58MM', 'A4'] as PaperSize[]).map((sz) => (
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
              onClick={handlePrint}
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

        {/* Scrollable Preview Surface */}
        <div className="flex-1 overflow-auto bg-[#F1F5F9] p-4 sm:p-6 flex justify-center">
          <div
            id="pharmaflow-printable-receipt"
            className={`${containerWidth} bg-white border border-[#CBD5E1] text-[#0F172A] ${
              isA4 ? 'p-8 text-xs' : 'p-4 text-[11px]'
            } leading-snug`}
          >
            {/* Header */}
            <div className={`${isA4 ? 'flex items-start justify-between border-b border-[#CBD5E1] pb-4 mb-4' : 'text-center border-b border-dashed border-[#94A3B8] pb-3 mb-3'}`}>
              <div className={isA4 ? 'flex items-center gap-3' : 'flex flex-col items-center'}>
                <StoreLogo
                  logoUrl={settings.logoUrl}
                  storeName={settings.storeName}
                  size={isA4 ? 72 : 56}
                  monochrome={!isA4}
                  className={isA4 ? '' : 'mb-1.5'}
                />
                <div>
                  <div className={`${isA4 ? 'text-lg' : 'text-sm'} font-bold tracking-tight uppercase`}>
                    {settings.storeName}
                  </div>
                  <div className="text-[10px] text-[#475569]">{settings.legalName}</div>
                  <div className="text-[10px] text-[#475569]">{settings.address}</div>
                  <div className="text-[10px] text-[#475569]">Tel: {settings.phone}</div>
                </div>
              </div>

              <div className={isA4 ? 'text-right text-[11px] space-y-0.5' : 'mt-1.5 text-[10px] space-y-0.5'}>
                <div className="font-mono-num">Lic: {settings.licenseNumber}</div>
                <div className="font-mono-num">Tax ID: {settings.taxRegistrationNo}</div>
                {bill.status === 'VOIDED' && (
                  <div className="inline-block px-2 py-0.5 border border-[#B91C1C] text-[#B91C1C] font-bold uppercase mt-1">
                    VOIDED INVOICE
                  </div>
                )}
              </div>
            </div>

            {/* Metadata */}
            <div className={`${isA4 ? 'grid grid-cols-2 gap-4 mb-4 p-3 bg-[#F8FAFC] border border-[#E2E8F0]' : 'space-y-0.5 border-b border-dashed border-[#94A3B8] pb-2 mb-2'}`}>
              <div>
                <div>
                  <span className="text-[#475569]">Invoice: </span>
                  <span className="font-mono-num font-semibold">{bill.invoiceNumber ?? `HELD-${bill.id}`}</span>
                </div>
                <div>
                  <span className="text-[#475569]">Date (AD): </span>
                  <span className="font-mono-num">{dateDisplay.primary}</span>
                </div>
                {dateDisplay.bs && (
                  <div>
                    <span className="text-[#475569]">Date (BS): </span>
                    <span className="font-mono-num">{dateDisplay.bs}</span>
                  </div>
                )}
              </div>
              <div className={isA4 ? 'text-right' : ''}>
                <div>
                  <span className="text-[#475569]">Patient: </span>
                  <span className="font-medium">{bill.customerName}</span>
                  {bill.customerPhone ? ` (${bill.customerPhone})` : ''}
                </div>
                <div>
                  <span className="text-[#475569]">Counter / Staff: </span>
                  <span className="font-mono-num">
                    {bill.terminalDisplayName || bill.terminalCode} · {bill.cashierUsername}
                  </span>
                </div>
                {bill.controlledPatientDetails && (
                  <div className="text-[10px] text-[#334155]">
                    Rx: {bill.controlledPatientDetails.prescriberName} ({bill.controlledPatientDetails.prescriberRegNo})
                  </div>
                )}
              </div>
            </div>

            {/* Items */}
            {isA4 ? (
              <table className="w-full border-collapse mb-4">
                <thead>
                  <tr className="border-y border-[#0F172A] text-[11px] text-left">
                    <th className="py-1.5">#</th>
                    <th className="py-1.5">Medicine / Batch / Exp</th>
                    <th className="py-1.5 text-right">Qty</th>
                    <th className="py-1.5 text-right">Rate</th>
                    <th className="py-1.5 text-right">Disc</th>
                    <th className="py-1.5 text-right">Tax</th>
                    <th className="py-1.5 text-right">Amount</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E2E8F0]">
                  {bill.items.map((line, idx) => (
                    <tr key={line.id}>
                      <td className="py-1.5 font-mono-num">{idx + 1}</td>
                      <td className="py-1.5">
                        <div className="font-semibold">{line.itemBrandName}</div>
                        <div className="text-[10px] text-[#475569]">
                          {line.itemGenericSalt} · Batch{' '}
                          <span className="font-mono-num">{line.batchNumber ?? '-'}</span> · Exp{' '}
                          <span className="font-mono-num">{line.expiryDate ?? '-'}</span>
                        </div>
                      </td>
                      <td className="py-1.5 text-right font-mono-num">
                        {line.quantity} {formatUnitLabel(line.unitType, line.dosageForm, line.sellUnitMode, line.quantity)}
                      </td>
                      <td className="py-1.5 text-right font-mono-num">
                        {formatMoney(
                          line.sellUnitMode === 'PACK'
                            ? line.unitMrpPerPack
                            : line.unitMrpPerPack / line.unitsPerPack,
                          currency
                        )}
                      </td>
                      <td className="py-1.5 text-right font-mono-num">
                        {formatMoney(line.discountAmount, currency)}
                      </td>
                      <td className="py-1.5 text-right font-mono-num">
                        {line.taxRatePercent > 0 ? `${line.taxRatePercent}%` : '0%'}
                      </td>
                      <td className="py-1.5 text-right font-mono-num font-semibold">
                        {formatMoney(line.lineTotal, currency)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ) : (
              <div className="border-b border-dashed border-[#94A3B8] pb-2 mb-2 space-y-1.5">
                {bill.items.map((line, idx) => (
                  <div key={line.id}>
                    <div className="flex justify-between font-medium">
                      <span>
                        {idx + 1}. {line.itemBrandName}
                      </span>
                      <span className="font-mono-num font-semibold">{formatMoney(line.lineTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between text-[10px] text-[#475569] font-mono-num">
                      <span>
                        B:{line.batchNumber ?? '-'} Exp:{line.expiryDate ?? '-'}
                      </span>
                      <span>
                        {line.quantity} {formatUnitLabel(line.unitType, line.dosageForm, line.sellUnitMode, line.quantity)}
                        {line.taxRatePercent > 0 ? ` · T${line.taxRatePercent}%` : ''}
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            )}

            {/* Totals & Payments */}
            <div className={`${isA4 ? 'flex justify-between items-start gap-6' : 'space-y-1'}`}>
              <div className={`${isA4 ? 'w-1/2 space-y-1 text-[11px]' : 'border-b border-dashed border-[#94A3B8] pb-2 mb-2 text-[10px]'}`}>
                <div className="font-semibold uppercase text-[10px] text-[#475569]">Payment Tender</div>
                {bill.payments.map((p) => (
                  <div key={p.id} className="font-mono-num">
                    <div className="flex justify-between">
                      <span>
                        {p.paymentMode.replace('_', ' ')}
                        {p.referenceNo ? ` (${p.referenceNo})` : ''}
                      </span>
                      <span>{formatMoney(p.amount, currency)}</span>
                    </div>
                    {p.tenderCurrency && p.tenderCurrency !== 'NPR' && p.tenderAmount != null && (
                      <div className="text-[9px] text-[#0F766E]">
                        Paid: {p.tenderCurrency} {p.tenderAmount.toFixed(2)} @ {(p.exchangeRateApplied ?? 1.6).toFixed(4)} = NPR {p.amount.toFixed(2)}
                      </div>
                    )}
                  </div>
                ))}
                {bill.changeAmount > 0 && (
                  <div className="flex justify-between font-mono-num font-semibold">
                    <span>Change Returned</span>
                    <span>
                      {bill.changeGivenCurrency === 'INR' && bill.changeGivenAmount != null
                        ? `INR ${bill.changeGivenAmount.toFixed(2)} (eq. ${formatMoney(bill.changeAmount, currency)})`
                        : formatMoney(bill.changeAmount, currency)}
                    </span>
                  </div>
                )}
              </div>

              <div className={`${isA4 ? 'w-1/2 space-y-1' : 'space-y-0.5'} font-mono-num`}>
                <div className="flex justify-between">
                  <span className="text-[#475569]">Gross Subtotal</span>
                  <span>{formatMoney(bill.subtotalAmount, currency)}</span>
                </div>
                {(bill.lineDiscountTotal > 0 || bill.billDiscountAmount > 0) && (
                  <div className="flex justify-between">
                    <span className="text-[#475569]">Discounts</span>
                    <span>-{formatMoney(bill.lineDiscountTotal + bill.billDiscountAmount, currency)}</span>
                  </div>
                )}
                <div className="flex justify-between">
                  <span className="text-[#475569]">Taxable Amount</span>
                  <span>{formatMoney(bill.taxableAmount, currency)}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#475569]">Tax Total</span>
                  <span>{formatMoney(bill.taxAmount, currency)}</span>
                </div>
                <div className="flex justify-between pt-1 border-t border-[#0F172A] text-sm font-bold">
                  <span>GRAND TOTAL</span>
                  <span>{formatMoney(bill.grandTotal, currency)}</span>
                </div>
              </div>
            </div>

            {bill.voidReason && (
              <div className="mt-3 p-2 border border-[#B91C1C] text-[10px] text-[#B91C1C]">
                VOIDED BY {bill.voidedBy}: {bill.voidReason}
              </div>
            )}

            {/* Footer */}
            <div className="mt-4 pt-2 border-t border-dashed border-[#94A3B8] text-center text-[10px] text-[#475569] space-y-0.5">
              <div>{settings.receiptFooter}</div>
              <div className="text-[9px] text-[#64748B] font-medium">Powered by NepalPharma</div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
