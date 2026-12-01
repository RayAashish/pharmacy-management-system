import React, { useState } from 'react';
import { Printer, X } from 'lucide-react';
import { StoreLogo } from './StoreLogo';
import { printerAdapter } from '../platform/printer';
import { PaperSize, SalesReturnDto } from '../types';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney } from '../utils/formatters';

interface ReturnReceiptModalProps {
  salesReturn: SalesReturnDto;
  onClose: () => void;
}

export const ReturnReceiptModal: React.FC<ReturnReceiptModalProps> = ({
  salesReturn,
  onClose,
}) => {
  const settings = salesReturn.storeSettings;
  const [paperSize, setPaperSize] = useState<PaperSize>(settings.receiptPaperSize);
  const currency = settings.currencySymbol || 'Rs';
  const dt = formatDualDate(salesReturn.createdAt, settings.calendarMode);
  const isA4 = paperSize === 'A4';
  const containerWidth =
    paperSize === '58MM' ? 'w-[248px]' : paperSize === '80MM' ? 'w-[340px]' : 'w-full max-w-[740px]';

  const handlePrint = async () => {
    await printerAdapter.printActiveReceipt({
      paperSize,
      documentTitle: salesReturn.returnNumber,
    });
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-3 sm:p-5">
      <div className="bg-white border border-[#E2E8F0] rounded-lg max-h-[92vh] w-full max-w-[820px] flex flex-col overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-3">
            <span className="text-sm font-semibold text-[#0F172A]">
              Sales Return & Credit Slip · {salesReturn.returnNumber}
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
            <div
              className={`${
                isA4
                  ? 'flex items-start justify-between border-b border-[#CBD5E1] pb-4 mb-4'
                  : 'text-center border-b border-dashed border-[#94A3B8] pb-3 mb-3'
              }`}
            >
              <div className={isA4 ? 'flex items-center gap-3' : 'flex flex-col items-center'}>
                <StoreLogo
                  logoUrl={settings.logoUrl}
                  storeName={settings.storeName}
                  size={isA4 ? 64 : 48}
                  monochrome={!isA4}
                  className={isA4 ? '' : 'mb-1'}
                />
                <div>
                  <div className={`${isA4 ? 'text-lg' : 'text-sm'} font-bold uppercase`}>
                    {settings.storeName}
                  </div>
                  <div className="text-[10px] text-[#475569]">{settings.legalName}</div>
                  <div className="text-[10px] text-[#475569]">{settings.address}</div>
                  <div className="text-[10px] text-[#475569]">Tel: {settings.phone}</div>
                </div>
              </div>
              <div className={isA4 ? 'text-right text-[11px] space-y-0.5' : 'mt-1.5 text-[10px]'}>
                <div className="inline-block px-2 py-0.5 border border-[#0F766E] text-[#0F766E] font-bold uppercase text-[10px]">
                  SALES RETURN / CREDIT NOTE
                </div>
                <div className="font-mono-num">Lic: {settings.licenseNumber}</div>
                <div className="font-mono-num">Tax ID: {settings.taxRegistrationNo}</div>
              </div>
            </div>

            <div
              className={`${
                isA4
                  ? 'grid grid-cols-2 gap-4 mb-4 p-3 bg-[#F8FAFC] border border-[#E2E8F0]'
                  : 'space-y-0.5 border-b border-dashed border-[#94A3B8] pb-2 mb-2'
              }`}
            >
              <div>
                <div>
                  <span className="text-[#475569]">Return #: </span>
                  <span className="font-mono-num font-semibold">{salesReturn.returnNumber}</span>
                </div>
                <div>
                  <span className="text-[#475569]">Original Invoice: </span>
                  <span className="font-mono-num">
                    {salesReturn.originalInvoiceNumber ?? 'Walk-in / Unbilled Exchange'}
                  </span>
                </div>
                <div>
                  <span className="text-[#475569]">Date (AD): </span>
                  <span className="font-mono-num">{dt.primary}</span>
                </div>
                {dt.bs && (
                  <div>
                    <span className="text-[#475569]">Date (BS): </span>
                    <span className="font-mono-num">{dt.bs}</span>
                  </div>
                )}
              </div>
              <div className={isA4 ? 'text-right' : ''}>
                <div>
                  <span className="text-[#475569]">Customer: </span>
                  <span className="font-medium">{salesReturn.customerName}</span>
                  {salesReturn.customerPhone ? ` (${salesReturn.customerPhone})` : ''}
                </div>
                <div>
                  <span className="text-[#475569]">Counter / Staff: </span>
                  <span className="font-mono-num">
                    {salesReturn.terminalDisplayName} · {salesReturn.processedByUsername}
                  </span>
                </div>
                <div>
                  <span className="text-[#475569]">Reason: </span>
                  <span className="font-mono-num">{salesReturn.returnReason}</span>
                </div>
                {salesReturn.supervisorApprovedBy && (
                  <div className="text-[10px] text-[#047857]">
                    Controlled Appr: {salesReturn.supervisorApprovedBy}
                  </div>
                )}
              </div>
            </div>

            <div className="border-b border-dashed border-[#94A3B8] pb-2 mb-2 space-y-1.5">
              {salesReturn.items.map((line, idx) => (
                <div key={line.id}>
                  <div className="flex justify-between font-medium">
                    <span>
                      {idx + 1}. {line.brandName} ({line.unitsDisplay})
                    </span>
                    <span className="font-mono-num font-semibold">
                      {formatMoney(line.lineRefundAmount, currency)}
                    </span>
                  </div>
                  <div className="flex justify-between text-[10px] text-[#475569] font-mono-num">
                    <span>
                      Batch {line.batchNumber} · {line.stockDisposition.replace(/_/g, ' ')}
                    </span>
                    <span>
                      Disc -{formatMoney(line.discountReversed, currency)} · Tax{' '}
                      {formatMoney(line.taxRefund, currency)}
                    </span>
                  </div>
                </div>
              ))}
            </div>

            <div className="space-y-0.5 font-mono-num">
              <div className="flex justify-between">
                <span className="text-[#475569]">Gross Return Value</span>
                <span>{formatMoney(salesReturn.subtotalRefund, currency)}</span>
              </div>
              {salesReturn.discountReversed > 0 && (
                <div className="flex justify-between">
                  <span className="text-[#475569]">Discount Reversed</span>
                  <span>-{formatMoney(salesReturn.discountReversed, currency)}</span>
                </div>
              )}
              <div className="flex justify-between">
                <span className="text-[#475569]">Tax Refund</span>
                <span>{formatMoney(salesReturn.taxRefund, currency)}</span>
              </div>
              <div className="flex justify-between pt-1 border-t border-[#0F172A] text-sm font-bold">
                <span>NET REFUND ({salesReturn.refundMode.replace(/_/g, ' ')})</span>
                <span>{formatMoney(salesReturn.netRefundAmount, currency)}</span>
              </div>
            </div>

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
