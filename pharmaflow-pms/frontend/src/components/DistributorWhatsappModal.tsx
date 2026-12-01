import React, { useEffect, useMemo, useState } from 'react';
import { Check, Copy, MessageCircle, X } from 'lucide-react';
import { pharmaApi } from '../services/pharmaApi';
import { SupplierDto } from '../types';
import { openExternalUrl } from '../utils/openExternalUrl';

export interface WhatsappOrderLine {
  itemId: number;
  brandName: string;
  genericSalt?: string;
  currentStockLabel: string;
  reasonTag: 'LOW_STOCK' | 'NEAR_EXPIRY' | 'LOW_AND_EXPIRING' | 'REORDER';
  suggestedPacks: number;
  unitsPerPack: number;
  included: boolean;
}

interface DistributorWhatsappModalProps {
  open: boolean;
  onClose: () => void;
  pharmacyName: string;
  initialLines: WhatsappOrderLine[];
  subtitle?: string;
}

function sanitizeWhatsappDigits(rawPhone: string): string {
  const digits = rawPhone.replace(/\D/g, '');
  if (!digits) return '';
  if (digits.startsWith('00')) return digits.slice(2);
  // Normalize bare 10-digit local numbers to +977 (default primary pharmacy locale) if no CC
  if (digits.length === 10 && digits.startsWith('9')) {
    return `977${digits}`;
  }
  return digits;
}

function reasonBadge(tag: WhatsappOrderLine['reasonTag']): { label: string; cls: string } {
  switch (tag) {
    case 'LOW_AND_EXPIRING':
      return {
        label: 'Low + Expiring',
        cls: 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]',
      };
    case 'NEAR_EXPIRY':
      return {
        label: 'Expiring Stock',
        cls: 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]',
      };
    case 'LOW_STOCK':
      return {
        label: 'Low Stock',
        cls: 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]',
      };
    default:
      return {
        label: 'Smart Reorder',
        cls: 'bg-[#F0FDFA] text-[#0F766E] border-[#CCFBF1]',
      };
  }
}

export const DistributorWhatsappModal: React.FC<DistributorWhatsappModalProps> = ({
  open,
  onClose,
  pharmacyName,
  initialLines,
  subtitle,
}) => {
  const [suppliers, setSuppliers] = useState<SupplierDto[]>([]);
  const [selectedSupplierId, setSelectedSupplierId] = useState<string>('');
  const [distributorName, setDistributorName] = useState('');
  const [distributorPhone, setDistributorPhone] = useState('');
  const [lines, setLines] = useState<WhatsappOrderLine[]>([]);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!open) return;
    setLines(initialLines.map((line) => ({ ...line })));
    setCopied(false);
    void pharmaApi
      .listSuppliers()
      .then((list) => {
        const active = list.filter((s) => s.active);
        setSuppliers(active);
        if (active.length > 0) {
          const firstWithPhone = active.find((s) => Boolean(s.phone && s.phone.trim())) ?? active[0];
          setSelectedSupplierId(String(firstWithPhone.id));
          setDistributorName(firstWithPhone.name);
          setDistributorPhone(firstWithPhone.phone || '');
        } else {
          setSelectedSupplierId('');
          setDistributorName('');
          setDistributorPhone('');
        }
      })
      .catch(() => {
        setSuppliers([]);
      });
  }, [open, initialLines]);

  const handleSupplierChange = (supplierId: string) => {
    setSelectedSupplierId(supplierId);
    const found = suppliers.find((s) => String(s.id) === supplierId);
    if (found) {
      setDistributorName(found.name);
      setDistributorPhone(found.phone || '');
    } else {
      setDistributorName('');
    }
  };

  const selectedLines = useMemo(() => lines.filter((l) => l.included && l.suggestedPacks > 0), [lines]);

  const formattedMessage = useMemo(() => {
    const today = new Date().toISOString().slice(0, 10);
    const header = [
      `*PURCHASE ORDER REQUEST*`,
      `Pharmacy: ${pharmacyName || 'NepalPharma Pharmacy'}`,
      `Distributor: ${distributorName.trim() || 'Wholesale Partner'}`,
      `Date: ${today}`,
      ``,
    ];

    if (selectedLines.length === 0) {
      return [...header, `(No medicines selected yet)`].join('\n');
    }

    const body = selectedLines.map((line, idx) => {
      const saltPart = line.genericSalt ? ` (${line.genericSalt})` : '';
      const packInfo = line.unitsPerPack > 1 ? ` [${line.unitsPerPack}/pk]` : '';
      const tagText =
        line.reasonTag === 'NEAR_EXPIRY'
          ? 'Fresh batch needed — current expiring'
          : line.reasonTag === 'LOW_AND_EXPIRING'
            ? 'Low + expiring'
            : `Stock: ${line.currentStockLabel}`;
      return `${idx + 1}. *${line.brandName}*${saltPart} — Qty: *${line.suggestedPacks} packs*${packInfo} (${tagText})`;
    });

    return [
      ...header,
      ...body,
      ``,
      `Please confirm availability, fresh batch expiry dates & net wholesale rate.`,
      `Thank you!`,
    ].join('\n');
  }, [pharmacyName, distributorName, selectedLines]);

  if (!open) return null;

  const waDigits = sanitizeWhatsappDigits(distributorPhone);
  const waHref = waDigits
    ? `https://wa.me/${waDigits}?text=${encodeURIComponent(formattedMessage)}`
    : `https://wa.me/?text=${encodeURIComponent(formattedMessage)}`;

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(formattedMessage);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // Ignore clipboard failures on locked contexts
    }
  };

  return (
    <div className="fixed inset-0 bg-slate-900/50 z-50 flex items-center justify-center p-4">
      <div className="bg-white rounded-lg border border-[#E2E8F0] w-full max-w-3xl max-h-[90vh] flex flex-col overflow-hidden text-xs shadow-lg">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#F8FAFC] flex items-center justify-between">
          <div className="flex items-center gap-2">
            <MessageCircle className="w-4 h-4 text-[#15803D]" />
            <div>
              <h3 className="text-sm font-semibold text-[#0F172A]">
                1-Click WhatsApp Distributor Order Generator
              </h3>
              <p className="text-[11px] text-[#64748B]">
                {subtitle || 'Review low-stock & expiring items, set pack quantities, and send directly on WhatsApp.'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 text-[#64748B] hover:text-[#0F172A] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-4 overflow-y-auto space-y-3 flex-1">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div>
              <label className="block font-medium text-[#334155] mb-1">Wholesale Supplier / Distributor</label>
              <select
                value={selectedSupplierId}
                onChange={(e) => handleSupplierChange(e.target.value)}
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded bg-white text-xs focus:outline-none focus:border-[#0F766E]"
              >
                <option value="">Custom / Manual Distributor</option>
                {suppliers.map((sup) => (
                  <option key={sup.id} value={String(sup.id)}>
                    {sup.name} {sup.phone ? `(${sup.phone})` : ''}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="block font-medium text-[#334155] mb-1">
                Distributor WhatsApp Number (incl. Country Code e.g. +977 / +91)
              </label>
              <input
                type="text"
                value={distributorPhone}
                onChange={(e) => setDistributorPhone(e.target.value)}
                placeholder="e.g. +9779801234567 or leave blank to pick in WhatsApp"
                className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded font-mono-num text-xs focus:outline-none focus:border-[#0F766E]"
              />
            </div>
          </div>

          <div className="border border-[#E2E8F0] rounded-lg overflow-hidden">
            <div className="px-3 py-2 bg-[#F8FAFC] border-b border-[#E2E8F0] flex items-center justify-between">
              <span className="font-semibold text-[#0F172A]">
                Reorder Lines ({selectedLines.length} / {lines.length} selected)
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setLines((prev) => prev.map((l) => ({ ...l, included: true })))}
                  className="text-[11px] font-medium text-[#0F766E] hover:underline cursor-pointer"
                >
                  Select All
                </button>
                <button
                  type="button"
                  onClick={() => setLines((prev) => prev.map((l) => ({ ...l, included: false })))}
                  className="text-[11px] font-medium text-[#64748B] hover:underline cursor-pointer"
                >
                  Clear
                </button>
              </div>
            </div>

            <div className="max-h-[210px] overflow-y-auto divide-y divide-[#E2E8F0]">
              {lines.length === 0 ? (
                <div className="p-6 text-center text-[#64748B]">
                  No low-stock or expiring items need ordering right now.
                </div>
              ) : (
                lines.map((line, index) => {
                  const badge = reasonBadge(line.reasonTag);
                  return (
                    <div
                      key={`${line.itemId}-${index}`}
                      className="px-3 py-2 flex items-center justify-between gap-2 hover:bg-[#F8FAFC]"
                    >
                      <label className="flex items-start gap-2.5 flex-1 min-w-0 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={line.included}
                          onChange={(e) => {
                            const checked = e.target.checked;
                            setLines((prev) =>
                              prev.map((row) =>
                                row.itemId === line.itemId ? { ...row, included: checked } : row
                              )
                            );
                          }}
                          className="mt-0.5 rounded border-[#CBD5E1] text-[#0F766E] focus:ring-[#0F766E]"
                        />
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="font-semibold text-[#0F172A] truncate">
                              {line.brandName}
                            </span>
                            <span
                              className={`text-[10px] font-semibold px-1.5 py-0.5 rounded border ${badge.cls}`}
                            >
                              {badge.label}
                            </span>
                          </div>
                          <div className="text-[11px] text-[#64748B] truncate">
                            {line.genericSalt ? `${line.genericSalt} · ` : ''}
                            Current: {line.currentStockLabel}
                          </div>
                        </div>
                      </label>

                      <div className="flex items-center gap-1.5 shrink-0">
                        <span className="text-[11px] text-[#64748B]">Order</span>
                        <input
                          type="number"
                          min={1}
                          max={9999}
                          value={line.suggestedPacks}
                          onChange={(e) => {
                            const nextPacks = Math.max(1, Number.parseInt(e.target.value, 10) || 1);
                            setLines((prev) =>
                              prev.map((row) =>
                                row.itemId === line.itemId ? { ...row, suggestedPacks: nextPacks } : row
                              )
                            );
                          }}
                          className="w-16 px-2 py-1 border border-[#CBD5E1] rounded font-mono-num text-right text-xs focus:outline-none focus:border-[#0F766E]"
                        />
                        <span className="text-[11px] text-[#64748B]">packs</span>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>

          <div>
            <label className="block font-medium text-[#334155] mb-1">
              WhatsApp Order Preview
            </label>
            <pre className="p-2.5 bg-[#F8FAFC] border border-[#E2E8F0] rounded font-sans text-[11px] text-[#334155] whitespace-pre-wrap max-h-[150px] overflow-y-auto">
              {formattedMessage}
            </pre>
          </div>
        </div>

        <div className="px-4 py-3 border-t border-[#E2E8F0] bg-[#F8FAFC] flex flex-wrap items-center justify-between gap-2">
          <button
            type="button"
            onClick={onClose}
            className="px-3 py-1.5 border border-[#CBD5E1] bg-white rounded text-[#334155] hover:bg-[#F1F5F9] cursor-pointer"
          >
            Close
          </button>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => void handleCopy()}
              disabled={selectedLines.length === 0}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 border border-[#CBD5E1] bg-white hover:bg-[#F1F5F9] disabled:opacity-50 rounded text-[#0F172A] font-medium cursor-pointer"
            >
              {copied ? <Check className="w-3.5 h-3.5 text-[#15803D]" /> : <Copy className="w-3.5 h-3.5" />}
              <span>{copied ? 'Copied' : 'Copy Order'}</span>
            </button>

            <button
              type="button"
              disabled={selectedLines.length === 0}
              onClick={() => void openExternalUrl(waHref, 'Opening WhatsApp...')}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded bg-[#15803D] hover:bg-[#166534] disabled:opacity-50 text-white font-semibold cursor-pointer"
            >
              <MessageCircle className="w-3.5 h-3.5" />
              <span>Send on WhatsApp ({selectedLines.length})</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
