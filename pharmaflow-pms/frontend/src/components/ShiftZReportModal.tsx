import React, { useCallback, useEffect, useState } from 'react';
import { Banknote, CheckCircle2, Lock, Printer, X } from 'lucide-react';
import { BrandLogo } from './BrandLogo';
import { ApiError } from '../platform/apiClient';
import { printerAdapter } from '../platform/printer';
import { pharmaApi } from '../services/pharmaApi';
import { ActiveShiftStatusDto, CounterShiftDto, PaperSize } from '../types';
import { formatDualDate } from '../utils/dateCalendar';
import { formatMoney, round2 } from '../utils/formatters';

interface ShiftZReportModalProps {
  onClose: () => void;
  onShiftChanged: () => void;
}

export const ShiftZReportModal: React.FC<ShiftZReportModalProps> = ({
  onClose,
  onShiftChanged,
}) => {
  const [status, setStatus] = useState<ActiveShiftStatusDto | null>(null);
  const [shifts, setShifts] = useState<CounterShiftDto[]>([]);
  const [selectedReport, setSelectedReport] = useState<CounterShiftDto | null>(null);
  const [paperSize, setPaperSize] = useState<PaperSize>('80MM');

  const [openingFloat, setOpeningFloat] = useState('1000.00');
  const [openingInrFloat, setOpeningInrFloat] = useState('0.00');
  const [openNotes, setOpenNotes] = useState('');
  const [countedCash, setCountedCash] = useState('');
  const [countedInrCash, setCountedInrCash] = useState('');
  const [closeNotes, setCloseNotes] = useState('');

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadData = useCallback(async () => {
    try {
      const [active, history] = await Promise.all([
        pharmaApi.getActiveShiftStatus(),
        pharmaApi.listShifts(),
      ]);
      setStatus(active);
      setShifts(history);
      if (active.activeShift) {
        setCountedCash(active.activeShift.expectedCash.toFixed(2));
        setCountedInrCash((active.activeShift.expectedInrCash ?? 0).toFixed(2));
      }
      setPaperSize(active.storeSettings.receiptPaperSize);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load counter shifts');
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleOpenShift = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await pharmaApi.openShift(
        Number.parseFloat(openingFloat) || 0,
        openNotes.trim(),
        Number.parseFloat(openingInrFloat) || 0
      );
      setOpenNotes('');
      await loadData();
      onShiftChanged();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to open shift');
    } finally {
      setBusy(false);
    }
  };

  const handleCloseShift = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!status?.activeShift) return;
    setBusy(true);
    setError(null);
    try {
      const closed = await pharmaApi.closeShift(
        status.activeShift.id,
        Number.parseFloat(countedCash) || 0,
        closeNotes.trim(),
        Number.parseFloat(countedInrCash) || 0
      );
      setSelectedReport(closed);
      setCloseNotes('');
      await loadData();
      onShiftChanged();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to close shift');
    } finally {
      setBusy(false);
    }
  };

  const handlePrintZReport = async () => {
    if (!selectedReport) return;
    await printerAdapter.printActiveReceipt({
      paperSize,
      documentTitle: selectedReport.shiftNumber,
    });
  };

  const currency = status?.storeSettings.currencySymbol || 'Rs';
  const secondaryCurrencyEnabled = status?.storeSettings.secondaryCurrencyEnabled !== false;
  const activeShift = status?.activeShift;
  const previewVariance = activeShift
    ? round2((Number.parseFloat(countedCash) || 0) - activeShift.expectedCash)
    : 0;
  const previewInrVariance = activeShift
    ? round2((Number.parseFloat(countedInrCash) || 0) - (activeShift.expectedInrCash ?? 0))
    : 0;

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-3 sm:p-5">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-[920px] max-h-[92vh] flex flex-col overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Banknote className="w-4 h-4 text-[#0F766E]" />
            <div>
              <h2 className="text-sm font-semibold text-[#0F172A]">
                Counter Cash Drawer Shift & Z-Report
              </h2>
              {status && (
                <p className="text-[11px] text-[#64748B]">
                  Active Counter: <strong className="text-[#0F172A]">{status.currentTerminal.displayName}</strong>{' '}
                  <span className="font-mono-num">({status.currentTerminal.code})</span>
                </p>
              )}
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

        <div className="flex-1 overflow-auto p-4 space-y-4 text-xs">
          {error && (
            <div className="px-3 py-2 rounded border border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] font-medium">
              {error}
            </div>
          )}

          {selectedReport ? (
            <div className="space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => setSelectedReport(null)}
                  className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] font-medium cursor-pointer"
                >
                  Back to Shift Console
                </button>
                <div className="flex items-center gap-2">
                  <div className="inline-flex rounded border border-[#CBD5E1] bg-white overflow-hidden">
                    {(['80MM', 'A4'] as PaperSize[]).map((sz) => (
                      <button
                        key={sz}
                        type="button"
                        onClick={() => setPaperSize(sz)}
                        className={`px-2.5 py-1 font-medium cursor-pointer ${
                          paperSize === sz ? 'bg-[#0F766E] text-white' : 'text-[#475569]'
                        }`}
                      >
                        {sz}
                      </button>
                    ))}
                  </div>
                  <button
                    type="button"
                    onClick={() => void handlePrintZReport()}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold cursor-pointer"
                  >
                    <Printer className="w-3.5 h-3.5" />
                    <span>Print Z-Report</span>
                  </button>
                </div>
              </div>

              <div className="bg-[#F1F5F9] p-4 rounded flex justify-center">
                <div
                  id="pharmaflow-printable-receipt"
                  className={`${
                    paperSize === 'A4' ? 'w-full max-w-[680px] p-6' : 'w-[340px] p-4'
                  } bg-white border border-[#CBD5E1] text-[#0F172A] space-y-3`}
                >
                  <div className="text-center border-b border-dashed border-[#94A3B8] pb-3">
                    <BrandLogo size={42} monochrome className="mx-auto mb-1" />
                    <div className="font-bold text-sm uppercase">{selectedReport.storeSettings.storeName}</div>
                    <div className="font-bold text-xs tracking-wider mt-1">END-OF-SHIFT Z-REPORT</div>
                    <div className="font-mono-num text-[11px]">{selectedReport.shiftNumber}</div>
                  </div>

                  <div className="space-y-0.5 text-[11px] border-b border-dashed border-[#94A3B8] pb-2">
                    <div className="flex justify-between">
                      <span className="text-[#475569]">Counter</span>
                      <span className="font-semibold">{selectedReport.terminalDisplayName}</span>
                    </div>
                    <div className="flex justify-between font-mono-num">
                      <span className="text-[#475569]">Opened</span>
                      <span>
                        {selectedReport.openedByUsername} ·{' '}
                        {formatDualDate(selectedReport.openedAt, selectedReport.storeSettings.calendarMode).primary}
                      </span>
                    </div>
                    {selectedReport.closedAt && (
                      <div className="flex justify-between font-mono-num">
                        <span className="text-[#475569]">Closed</span>
                        <span>
                          {selectedReport.closedByUsername} ·{' '}
                          {formatDualDate(selectedReport.closedAt, selectedReport.storeSettings.calendarMode).primary}
                        </span>
                      </div>
                    )}
                  </div>

                  <div className="space-y-1 font-mono-num text-[11px] border-b border-dashed border-[#94A3B8] pb-2">
                    <div className="flex justify-between">
                      <span>Opening Cash Float</span>
                      <span>{formatMoney(selectedReport.openingCashFloat, currency)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>(+) Net Cash Sales</span>
                      <span>{formatMoney(selectedReport.cashSalesTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>(+) Cash Khata Repayments</span>
                      <span>{formatMoney(selectedReport.creditRepaymentsCashTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>(-) Cash Sales Refunds</span>
                      <span>-{formatMoney(selectedReport.cashRefundsTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between font-bold pt-1 border-t border-[#CBD5E1]">
                      <span>EXPECTED NPR DRAWER CASH</span>
                      <span>{formatMoney(selectedReport.expectedCash, currency)}</span>
                    </div>
                    {selectedReport.countedCash != null && (
                      <>
                        <div className="flex justify-between">
                          <span>Actual Counted NPR Cash</span>
                          <span>{formatMoney(selectedReport.countedCash, currency)}</span>
                        </div>
                        <div className="flex justify-between font-bold">
                          <span>NPR Cash Variance</span>
                          <span>{formatMoney(selectedReport.cashVariance ?? 0, currency)}</span>
                        </div>
                      </>
                    )}
                    {((selectedReport.openingInrFloat ?? 0) > 0 ||
                      (selectedReport.inrCashReceivedTotal ?? 0) > 0 ||
                      (selectedReport.expectedInrCash ?? 0) > 0 ||
                      (selectedReport.countedInrCash ?? 0) > 0) && (
                      <div className="mt-2 pt-2 border-t border-dashed border-[#CBD5E1] space-y-0.5 text-[#0F766E]">
                        <div className="font-sans text-[10px] font-semibold uppercase">
                          INR Cross-Border Cash Drawer
                        </div>
                        <div className="flex justify-between">
                          <span>Opening INR Float</span>
                          <span>INR {(selectedReport.openingInrFloat ?? 0).toFixed(2)}</span>
                        </div>
                        <div className="flex justify-between">
                          <span>(+) INR Cash Collected</span>
                          <span>INR {(selectedReport.inrCashReceivedTotal ?? 0).toFixed(2)}</span>
                        </div>
                        {(selectedReport.inrChangeReturnedTotal ?? 0) > 0 && (
                          <div className="flex justify-between text-[#B91C1C]">
                            <span>(-) INR Change Returned</span>
                            <span>-INR {(selectedReport.inrChangeReturnedTotal ?? 0).toFixed(2)}</span>
                          </div>
                        )}
                        <div className="flex justify-between font-bold">
                          <span>EXPECTED INR DRAWER</span>
                          <span>INR {(selectedReport.expectedInrCash ?? 0).toFixed(2)}</span>
                        </div>
                        {selectedReport.countedInrCash != null && (
                          <>
                            <div className="flex justify-between">
                              <span>Counted INR Cash</span>
                              <span>INR {selectedReport.countedInrCash.toFixed(2)}</span>
                            </div>
                            <div className="flex justify-between font-bold">
                              <span>INR Variance</span>
                              <span>INR {(selectedReport.inrCashVariance ?? 0).toFixed(2)}</span>
                            </div>
                          </>
                        )}
                      </div>
                    )}
                  </div>

                  <div className="space-y-1 font-mono-num text-[11px]">
                    <div className="font-sans text-[10px] font-semibold uppercase text-[#64748B]">
                      Non-Cash Tender Breakdown
                    </div>
                    <div className="flex justify-between">
                      <span>QR / Digital Sales</span>
                      <span>{formatMoney(selectedReport.qrSalesTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Card POS Sales</span>
                      <span>{formatMoney(selectedReport.cardSalesTotal, currency)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Credit Account (Khata)</span>
                      <span>{formatMoney(selectedReport.creditSalesTotal, currency)}</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          ) : (
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
              <div className="lg:col-span-5 border border-[#E2E8F0] rounded-lg p-4 space-y-3 bg-[#F8FAFC]">
                {activeShift ? (
                  <form onSubmit={handleCloseShift} className="space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#ECFDF5] text-[#047857] border border-[#A7F3D0] font-semibold">
                        <CheckCircle2 className="w-3.5 h-3.5" />
                        Shift Open · {activeShift.shiftNumber}
                      </span>
                      <span className="font-mono-num text-[11px] text-[#475569]">
                        by {activeShift.openedByUsername}
                      </span>
                    </div>

                    <div className="bg-white border border-[#E2E8F0] rounded p-3 space-y-1 font-mono-num">
                      <div className="flex justify-between text-[#475569]">
                        <span>Opening Float</span>
                        <span>{formatMoney(activeShift.openingCashFloat, currency)}</span>
                      </div>
                      <div className="flex justify-between text-[#475569]">
                        <span>(+) Cash Sales</span>
                        <span>{formatMoney(activeShift.cashSalesTotal, currency)}</span>
                      </div>
                      <div className="flex justify-between text-[#475569]">
                        <span>(+) Khata Cash Collected</span>
                        <span>{formatMoney(activeShift.creditRepaymentsCashTotal, currency)}</span>
                      </div>
                      <div className="flex justify-between text-[#B91C1C]">
                        <span>(-) Cash Refunds</span>
                        <span>-{formatMoney(activeShift.cashRefundsTotal, currency)}</span>
                      </div>
                      <div className="flex justify-between pt-1.5 border-t border-[#E2E8F0] font-bold text-[#0F172A]">
                        <span>Expected NPR Cash</span>
                        <span>{formatMoney(activeShift.expectedCash, currency)}</span>
                      </div>
                      {((activeShift.openingInrFloat ?? 0) > 0 ||
                        (activeShift.expectedInrCash ?? 0) > 0 ||
                        (activeShift.inrCashReceivedTotal ?? 0) > 0 ||
                        secondaryCurrencyEnabled) && (
                        <div className="pt-1.5 mt-1 border-t border-dashed border-[#CBD5E1] text-[11px] space-y-0.5 text-[#0F766E]">
                          <div className="flex justify-between">
                            <span>INR Float / Collected</span>
                            <span>
                              INR {(activeShift.openingInrFloat ?? 0).toFixed(2)} / +
                              {(activeShift.inrCashReceivedTotal ?? 0).toFixed(2)}
                            </span>
                          </div>
                          <div className="flex justify-between font-bold">
                            <span>Expected INR Drawer</span>
                            <span>INR {(activeShift.expectedInrCash ?? 0).toFixed(2)}</span>
                          </div>
                        </div>
                      )}
                      <div className="flex justify-between text-[11px] text-[#64748B] pt-1">
                        <span>QR / Card / Credit</span>
                        <span>
                          {formatMoney(activeShift.qrSalesTotal, currency)} /{' '}
                          {formatMoney(activeShift.cardSalesTotal, currency)} /{' '}
                          {formatMoney(activeShift.creditSalesTotal, currency)}
                        </span>
                      </div>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                      <div>
                        <label className="block font-medium text-[#334155] mb-1">
                          Counted NPR Cash *
                        </label>
                        <input
                          type="number"
                          step="0.01"
                          min={0}
                          required
                          value={countedCash}
                          onChange={(e) => setCountedCash(e.target.value)}
                          className="w-full px-3 py-1.5 font-mono-num text-sm border border-[#CBD5E1] rounded bg-white"
                        />
                        <div
                          className={`mt-1 font-mono-num text-[11px] font-semibold ${
                            previewVariance === 0
                              ? 'text-[#047857]'
                              : previewVariance > 0
                                ? 'text-[#B45309]'
                                : 'text-[#B91C1C]'
                          }`}
                        >
                          Var: {previewVariance >= 0 ? '+' : ''}
                          {formatMoney(previewVariance, currency)}
                        </div>
                      </div>

                      {secondaryCurrencyEnabled && (
                        <div>
                          <label className="block font-medium text-[#334155] mb-1">
                            Counted INR Cash
                          </label>
                          <input
                            type="number"
                            step="0.01"
                            min={0}
                            value={countedInrCash}
                            onChange={(e) => setCountedInrCash(e.target.value)}
                            className="w-full px-3 py-1.5 font-mono-num text-sm border border-[#CBD5E1] rounded bg-white"
                          />
                          <div
                            className={`mt-1 font-mono-num text-[11px] font-semibold ${
                              previewInrVariance === 0
                                ? 'text-[#047857]'
                                : previewInrVariance > 0
                                  ? 'text-[#B45309]'
                                  : 'text-[#B91C1C]'
                            }`}
                          >
                            INR Var: {previewInrVariance >= 0 ? '+' : ''}INR{' '}
                            {previewInrVariance.toFixed(2)}
                          </div>
                        </div>
                      )}
                    </div>

                    <div>
                      <label className="block font-medium text-[#334155] mb-1">Closing Notes</label>
                      <input
                        type="text"
                        value={closeNotes}
                        onChange={(e) => setCloseNotes(e.target.value)}
                        placeholder="Handover / drawer verification notes"
                        className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded bg-white"
                      />
                    </div>

                    <button
                      type="submit"
                      disabled={busy}
                      className="w-full py-2 px-3 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer"
                    >
                      <Lock className="w-3.5 h-3.5" />
                      <span>{busy ? 'Closing...' : 'Close Shift & Print Z-Report'}</span>
                    </button>
                  </form>
                ) : (
                  <form onSubmit={handleOpenShift} className="space-y-3">
                    <div className="font-semibold text-[#0F172A]">Open Counter Cash Shift</div>
                    <p className="text-[11px] text-[#64748B]">
                      Record opening cash float for <strong>{status?.currentTerminal.displayName}</strong> before taking payments.
                    </p>
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                      <div>
                        <label className="block font-medium text-[#334155] mb-1">
                          Opening NPR Float ({currency}) *
                        </label>
                        <input
                          type="number"
                          step="0.01"
                          min={0}
                          required
                          value={openingFloat}
                          onChange={(e) => setOpeningFloat(e.target.value)}
                          className="w-full px-3 py-1.5 font-mono-num text-sm border border-[#CBD5E1] rounded bg-white"
                        />
                      </div>
                      {secondaryCurrencyEnabled && (
                        <div>
                          <label className="block font-medium text-[#334155] mb-1">
                            Opening INR Float (INR)
                          </label>
                          <input
                            type="number"
                            step="0.01"
                            min={0}
                            value={openingInrFloat}
                            onChange={(e) => setOpeningInrFloat(e.target.value)}
                            className="w-full px-3 py-1.5 font-mono-num text-sm border border-[#CBD5E1] rounded bg-white"
                          />
                        </div>
                      )}
                    </div>
                    <div>
                      <label className="block font-medium text-[#334155] mb-1">Shift Note</label>
                      <input
                        type="text"
                        value={openNotes}
                        onChange={(e) => setOpenNotes(e.target.value)}
                        placeholder="Morning drawer float"
                        className="w-full px-3 py-1.5 border border-[#CBD5E1] rounded bg-white"
                      />
                    </div>
                    <button
                      type="submit"
                      disabled={busy}
                      className="w-full py-2 px-3 rounded bg-[#0F766E] hover:bg-[#115E59] text-white font-semibold cursor-pointer"
                    >
                      {busy ? 'Opening...' : 'Open Drawer Shift'}
                    </button>
                  </form>
                )}
              </div>

              <div className="lg:col-span-7 border border-[#E2E8F0] rounded-lg overflow-hidden">
                <div className="px-3.5 py-2.5 bg-[#F8FAFC] border-b border-[#E2E8F0] font-semibold uppercase tracking-wider text-[11px] text-[#334155]">
                  Counter Shift History & Z-Reports ({shifts.length})
                </div>
                <div className="divide-y divide-[#E2E8F0] max-h-[380px] overflow-y-auto">
                  {shifts.length === 0 ? (
                    <div className="p-6 text-center text-[#64748B]">
                      No shifts opened yet on this pharmacy.
                    </div>
                  ) : (
                    shifts.map((sh) => (
                      <div key={sh.id} className="p-3 flex items-center justify-between gap-2">
                        <div>
                          <div className="flex items-center gap-2">
                            <span className="font-mono-num font-semibold text-[#0F172A]">
                              {sh.shiftNumber}
                            </span>
                            <span className="font-medium text-[#0F766E]">{sh.terminalDisplayName}</span>
                            <span
                              className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold ${
                                sh.status === 'OPEN'
                                  ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                  : 'bg-[#F8FAFC] text-[#475569] border-[#CBD5E1]'
                              }`}
                            >
                              {sh.status}
                            </span>
                          </div>
                          <div className="font-mono-num text-[11px] text-[#64748B] mt-0.5">
                            Float {formatMoney(sh.openingCashFloat, currency)} · Expected{' '}
                            {formatMoney(sh.expectedCash, currency)}
                            {sh.countedCash != null &&
                              ` · Counted ${formatMoney(sh.countedCash, currency)} (Var ${formatMoney(
                                sh.cashVariance ?? 0,
                                currency
                              )})`}
                            {((sh.expectedInrCash ?? 0) > 0 || (sh.inrCashReceivedTotal ?? 0) > 0) &&
                              ` · INR Drawer ${(sh.expectedInrCash ?? 0).toFixed(2)}`}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => setSelectedReport(sh)}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[11px] font-medium cursor-pointer"
                        >
                          <Printer className="w-3 h-3 text-[#0F766E]" />
                          <span>Z-Report</span>
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
