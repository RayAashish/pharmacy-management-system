import React, { useEffect, useState } from 'react';
import {
  CheckCircle2,
  Laptop,
  Network,
  Printer,
  RefreshCw,
  Server,
  Wifi,
  X,
} from 'lucide-react';
import {
  DesktopConnectionMode,
  DesktopRuntimeStatus,
  SystemPrinterInfo,
  fetchSystemPrinters,
  printRawEscPos,
  probeServerHealth,
  saveDefaultDesktopPrinter,
  switchDesktopConnectionMode,
} from '../platform/tauriBridge';

interface DesktopConnectionModalProps {
  status: DesktopRuntimeStatus;
  onStatusChanged: (next: DesktopRuntimeStatus) => void;
  onClose: () => void;
}

export const DesktopConnectionModal: React.FC<DesktopConnectionModalProps> = ({
  status,
  onStatusChanged,
  onClose,
}) => {
  const [selectedMode, setSelectedMode] = useState<DesktopConnectionMode>(status.mode);
  const [clientUrl, setClientUrl] = useState<string>(
    status.mode === 'CLIENT' ? status.serverUrl : 'http://192.168.1.10:8080'
  );
  const [printers, setPrinters] = useState<SystemPrinterInfo[]>([]);
  const [selectedPrinter, setSelectedPrinter] = useState<string>(status.defaultPrinter ?? '');
  const [testingHealth, setTestingHealth] = useState(false);
  const [applying, setApplying] = useState(false);
  const [printingTest, setPrintingTest] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'success' | 'error'; text: string } | null>(null);

  const loadPrinters = async () => {
    const list = await fetchSystemPrinters();
    setPrinters(list);
  };

  useEffect(() => {
    void loadPrinters();
  }, []);

  const handleTestClient = async () => {
    setTestingHealth(true);
    setFeedback(null);
    try {
      const body = await probeServerHealth(clientUrl.trim());
      setFeedback({ kind: 'success', text: `Server reachable: ${body}` });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Unable to connect to remote server',
      });
    } finally {
      setTestingHealth(false);
    }
  };

  const handleApplyConnection = async () => {
    setApplying(true);
    setFeedback(null);
    try {
      const next = await switchDesktopConnectionMode(
        selectedMode,
        selectedMode === 'CLIENT' ? clientUrl.trim() : undefined
      );
      const updatedPrinter = await saveDefaultDesktopPrinter(selectedPrinter || null);
      const finalStatus = updatedPrinter ?? next;
      if (finalStatus) {
        onStatusChanged(finalStatus);
      }
      setFeedback({
        kind: 'success',
        text:
          selectedMode === 'STANDALONE'
            ? 'Switched to Standalone Host Mode (starting local PostgreSQL + Java 25 server).'
            : `Switched to LAN Client Mode (${clientUrl.trim()}).`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Failed updating connection mode',
      });
    } finally {
      setApplying(false);
    }
  };

  const handleTestThermalPrint = async () => {
    setPrintingTest(true);
    setFeedback(null);
    try {
      await printRawEscPos(
        selectedPrinter || null,
        [
          'PHARMAFLOW THERMAL PRINT TEST',
          '--------------------------------',
          'macOS CUPS ESC/POS Raw Dispatch',
          'Width: 80MM · Status: OK',
          new Date().toISOString(),
        ].join('\n'),
        '80MM'
      );
      setFeedback({
        kind: 'success',
        text: `Sent ESC/POS test receipt to ${selectedPrinter || 'System Default Printer'}.`,
      });
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Thermal print command failed',
      });
    } finally {
      setPrintingTest(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#E2E8F0] rounded-lg w-full max-w-2xl overflow-hidden">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Server className="w-4 h-4 text-[#0F766E]" />
            <h3 className="text-sm font-semibold text-[#0F172A]">
              macOS Desktop Server & Thermal Printer Setup
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#475569] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-4 space-y-4 text-xs">
          {feedback && (
            <div
              className={`px-3 py-2 rounded border font-medium ${
                feedback.kind === 'error'
                  ? 'bg-[#FEF2F2] border-[#FECACA] text-[#B91C1C]'
                  : 'bg-[#ECFDF5] border-[#A7F3D0] text-[#047857]'
              }`}
            >
              {feedback.text}
            </div>
          )}

          {/* Mode Selector */}
          <div className="space-y-2">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-[#64748B]">
              Database & Server Operating Mode
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => setSelectedMode('STANDALONE')}
                className={`text-left p-3 rounded border cursor-pointer transition-colors ${
                  selectedMode === 'STANDALONE'
                    ? 'border-[#0F766E] bg-[#F0FDFA]'
                    : 'border-[#E2E8F0] bg-white hover:border-[#CBD5E1]'
                }`}
              >
                <div className="flex items-center gap-2 font-semibold text-[#0F172A] mb-1">
                  <Server className="w-4 h-4 text-[#0F766E]" />
                  <span>Mode A · Main Server Mac</span>
                </div>
                <p className="text-[11px] text-[#475569] leading-relaxed">
                  Runs bundled Java 25 server and self-contained PostgreSQL in Application Support automatically.
                </p>
              </button>

              <button
                type="button"
                onClick={() => setSelectedMode('CLIENT')}
                className={`text-left p-3 rounded border cursor-pointer transition-colors ${
                  selectedMode === 'CLIENT'
                    ? 'border-[#0F766E] bg-[#F0FDFA]'
                    : 'border-[#E2E8F0] bg-white hover:border-[#CBD5E1]'
                }`}
              >
                <div className="flex items-center gap-2 font-semibold text-[#0F172A] mb-1">
                  <Wifi className="w-4 h-4 text-[#0F766E]" />
                  <span>Mode B · Secondary LAN Counter</span>
                </div>
                <p className="text-[11px] text-[#475569] leading-relaxed">
                  Connects over Wi-Fi/LAN to a Main Server Mac without launching a local database or Java process.
                </p>
              </button>
            </div>
          </div>

          {selectedMode === 'STANDALONE' ? (
            <div className="p-3 rounded border border-[#E2E8F0] bg-[#F8FAFC] space-y-1.5 font-mono-num text-[11px]">
              <div className="flex justify-between gap-2">
                <span className="text-[#64748B]">Local API URL:</span>
                <span className="font-semibold text-[#0F172A]">{status.serverUrl}</span>
              </div>
              {status.localLanUrl && (
                <div className="flex justify-between gap-2">
                  <span className="text-[#64748B]">LAN URL for Secondary Counters:</span>
                  <span className="font-semibold text-[#0F766E]">{status.localLanUrl}</span>
                </div>
              )}
              <div className="flex justify-between gap-2">
                <span className="text-[#64748B]">PG Data Dir:</span>
                <span className="text-[#334155] truncate max-w-[380px]">{status.pgDataDir}</span>
              </div>
              <div className="flex justify-between gap-2">
                <span className="text-[#64748B]">Runtime Status:</span>
                <span className="font-semibold text-[#0F766E]">{status.state}</span>
              </div>
            </div>
          ) : (
            <div className="p-3 rounded border border-[#E2E8F0] bg-[#F8FAFC] space-y-2">
              <label className="block font-medium text-[#334155]">
                Main Pharmacy Server URL (LAN IP + Port)
              </label>
              <div className="flex gap-2">
                <div className="relative flex-1">
                  <Network className="w-3.5 h-3.5 text-[#94A3B8] absolute left-2.5 top-2.5" />
                  <input
                    type="url"
                    value={clientUrl}
                    onChange={(e) => setClientUrl(e.target.value)}
                    placeholder="http://192.168.1.10:18080"
                    className="w-full h-8 pl-8 pr-2.5 rounded border border-[#CBD5E1] bg-white font-mono-num text-xs"
                  />
                </div>
                <button
                  type="button"
                  disabled={testingHealth}
                  onClick={() => void handleTestClient()}
                  className="inline-flex items-center gap-1 px-3 h-8 rounded border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] font-medium cursor-pointer"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${testingHealth ? 'animate-spin' : ''}`} />
                  <span>Test Health</span>
                </button>
              </div>
            </div>
          )}

          {/* Direct Thermal Printer Setup */}
          <div className="pt-2 border-t border-[#E2E8F0] space-y-2">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-1.5 font-semibold text-[#0F172A]">
                <Printer className="w-3.5 h-3.5 text-[#0F766E]" />
                <span>macOS Direct ESC/POS Thermal Printer (lp -o raw)</span>
              </div>
              <button
                type="button"
                onClick={() => void loadPrinters()}
                className="text-[11px] text-[#0F766E] hover:underline cursor-pointer"
              >
                Refresh CUPS Printers
              </button>
            </div>
            <div className="flex flex-wrap gap-2">
              <select
                value={selectedPrinter}
                onChange={(e) => setSelectedPrinter(e.target.value)}
                className="flex-1 min-w-[240px] h-8 px-2.5 rounded border border-[#CBD5E1] bg-white text-xs"
              >
                <option value="">Native macOS Print Sheet (@page 80mm / 58mm / A4)</option>
                {printers.map((p) => (
                  <option key={p.name} value={p.name}>
                    {p.name} {p.isDefault ? '(Default)' : ''} · {p.status}
                  </option>
                ))}
              </select>
              <button
                type="button"
                disabled={printingTest}
                onClick={() => void handleTestThermalPrint()}
                className="inline-flex items-center gap-1 px-3 h-8 rounded border border-[#CBD5E1] bg-[#F8FAFC] hover:bg-[#F1F5F9] font-medium cursor-pointer"
              >
                <Laptop className="w-3.5 h-3.5" />
                <span>Test Raw Print</span>
              </button>
            </div>
          </div>
        </div>

        <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="px-3 py-1.5 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-xs font-medium text-[#475569] cursor-pointer"
          >
            Close
          </button>
          <button
            type="button"
            disabled={applying}
            onClick={() => void handleApplyConnection()}
            className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded bg-[#0F766E] hover:bg-[#115E59] disabled:opacity-50 text-white text-xs font-medium cursor-pointer"
          >
            <CheckCircle2 className="w-3.5 h-3.5" />
            <span>{applying ? 'Applying...' : 'Apply & Save Configuration'}</span>
          </button>
        </div>
      </div>
    </div>
  );
};
