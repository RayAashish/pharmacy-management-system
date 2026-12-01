import React, { useState } from 'react';
import { CheckCircle2, Globe, RefreshCw, Server, X } from 'lucide-react';
import { STORAGE_KEYS } from '../platform/contracts';
import { platformRuntime } from '../platform/runtime';
import { storageAdapter } from '../platform/storage';

interface PlatformEndpointPopoverProps {
  onEndpointChanged?: (nextUrl: string) => void;
  variant?: 'dark' | 'light';
}

export function normalizeControlEndpoint(raw: string): string {
  const trimmed = raw.trim().replace(/\/+$/, '');
  if (!trimmed) return '';
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  return `http://${trimmed}`;
}

export const PlatformEndpointPopover: React.FC<PlatformEndpointPopoverProps> = ({
  onEndpointChanged,
  variant = 'dark',
}) => {
  const [open, setOpen] = useState(false);
  const currentResolved = platformRuntime.networkResolver.resolveBaseUrl();
  const [urlInput, setUrlInput] = useState<string>(
    storageAdapter.getItem(STORAGE_KEYS.API_BASE_URL) ?? currentResolved ?? 'http://localhost:8080'
  );
  const [testing, setTesting] = useState(false);
  const [statusMsg, setStatusMsg] = useState<{ ok: boolean; text: string } | null>(null);

  const displayLabel = currentResolved || 'Same Origin (/api)';

  const handleTest = async (candidateRaw?: string) => {
    const clean = normalizeControlEndpoint(candidateRaw ?? urlInput);
    setTesting(true);
    setStatusMsg(null);
    try {
      const target = `${clean}/api/v1/health`;
      const res = await fetch(target, { method: 'GET', cache: 'no-store' });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const data = (await res.json()) as { status?: string; database?: string };
      setStatusMsg({
        ok: true,
        text: `Connected (${data.status ?? 'UP'} · DB ${data.database ?? 'OK'})`,
      });
    } catch (err) {
      setStatusMsg({
        ok: false,
        text: err instanceof Error ? `Unreachable: ${err.message}` : 'Server unreachable',
      });
    } finally {
      setTesting(false);
    }
  };

  const handleSave = (e: React.FormEvent) => {
    e.preventDefault();
    const clean = normalizeControlEndpoint(urlInput);
    if (clean) {
      storageAdapter.setItem(STORAGE_KEYS.API_BASE_URL, clean);
    } else {
      storageAdapter.removeItem(STORAGE_KEYS.API_BASE_URL);
    }
    setStatusMsg({ ok: true, text: `Saved endpoint: ${clean || 'Same Origin (/api)'}` });
    onEndpointChanged?.(clean);
    setOpen(false);
  };

  const handleUsePreset = (presetUrl: string) => {
    setUrlInput(presetUrl);
    void handleTest(presetUrl);
  };

  const buttonClasses =
    variant === 'dark'
      ? 'inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border border-emerald-500/30 bg-slate-900/80 hover:bg-slate-800 text-emerald-300 text-[11px] font-mono-num cursor-pointer'
      : 'inline-flex items-center gap-1.5 px-2.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#F8FAFC] text-[#0F172A] text-[11px] font-mono-num cursor-pointer';

  return (
    <div className="relative">
      <button
        type="button"
        onClick={() => {
          setUrlInput(
            storageAdapter.getItem(STORAGE_KEYS.API_BASE_URL) ??
              platformRuntime.networkResolver.resolveBaseUrl() ??
              ''
          );
          setStatusMsg(null);
          setOpen((v) => !v);
        }}
        className={buttonClasses}
        title="Configure central NepalPharma Control API endpoint"
      >
        <Globe className="w-3.5 h-3.5 text-emerald-500 shrink-0" />
        <span className="truncate max-w-[180px] sm:max-w-[230px]">{displayLabel}</span>
      </button>

      {open && (
        <div className="fixed sm:absolute inset-x-3 sm:inset-x-auto sm:right-0 top-14 sm:top-full sm:mt-2 z-50 sm:w-[360px] rounded-lg border border-[#334155] bg-[#0F172A] text-slate-100 shadow-2xl p-4 space-y-3 text-xs">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-1.5 font-semibold text-white">
              <Server className="w-3.5 h-3.5 text-emerald-400" />
              <span>Central Control API Endpoint</span>
            </div>
            <button
              type="button"
              onClick={() => setOpen(false)}
              className="text-slate-400 hover:text-white cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <p className="text-[11px] text-slate-400">
            Point NepalPharma Control to a local Spring Boot server or live cloud HTTPS endpoint.
          </p>

          <div className="flex flex-wrap gap-1.5">
            {[
              { label: 'Local :8080', val: 'http://localhost:8080' },
              { label: 'Desktop :18080', val: 'http://localhost:18080' },
              { label: 'Cloud Prod', val: 'https://api.pharmaflow.io' },
              { label: 'Same Origin', val: '' },
            ].map((p) => (
              <button
                key={p.label}
                type="button"
                onClick={() => handleUsePreset(p.val)}
                className="px-2 py-1 rounded border border-slate-700 bg-slate-800 hover:border-emerald-500/50 text-[10px] text-slate-200 cursor-pointer"
              >
                {p.label}
              </button>
            ))}
          </div>

          <form onSubmit={handleSave} className="space-y-2.5">
            <input
              type="text"
              value={urlInput}
              onChange={(e) => setUrlInput(e.target.value)}
              placeholder="https://api.pharmaflow.io (leave blank for same-origin)"
              className="w-full px-2.5 py-2 rounded bg-slate-900 border border-slate-700 text-slate-100 font-mono-num text-xs focus:outline-none focus:border-emerald-500"
            />

            {statusMsg && (
              <div
                className={`px-2.5 py-1.5 rounded border text-[11px] flex items-center gap-1.5 ${
                  statusMsg.ok
                    ? 'bg-emerald-950/60 border-emerald-700 text-emerald-300'
                    : 'bg-red-950/60 border-red-800 text-red-300'
                }`}
              >
                {statusMsg.ok && <CheckCircle2 className="w-3.5 h-3.5 shrink-0" />}
                <span>{statusMsg.text}</span>
              </div>
            )}

            <div className="flex items-center justify-between gap-2 pt-1">
              <button
                type="button"
                disabled={testing}
                onClick={() => void handleTest()}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded border border-slate-700 bg-slate-800 hover:bg-slate-700 text-slate-200 cursor-pointer"
              >
                <RefreshCw className={`w-3 h-3 ${testing ? 'animate-spin' : ''}`} />
                <span>{testing ? 'Probing...' : 'Test /health'}</span>
              </button>
              <button
                type="submit"
                className="px-3 py-1.5 rounded bg-emerald-600 hover:bg-emerald-500 text-white font-semibold cursor-pointer"
              >
                Save Endpoint
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
