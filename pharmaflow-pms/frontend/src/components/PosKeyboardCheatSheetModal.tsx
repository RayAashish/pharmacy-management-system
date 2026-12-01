import React, { useEffect } from 'react';
import { Keyboard, X } from 'lucide-react';

interface PosKeyboardCheatSheetModalProps {
  isOpen: boolean;
  onClose: () => void;
}

const SHORTCUT_GROUPS: Array<{
  title: string;
  items: Array<{ keys: string; desc: string }>;
}> = [
  {
    title: 'Search & Quick Lookup',
    items: [
      { keys: '/ or F2 or Cmd/Ctrl+F', desc: 'Focus barcode / medicine search & select text' },
      { keys: 'Up / Down -> Enter', desc: 'Move through dropdown matches & add item to cart' },
      { keys: 'Shift + Enter', desc: 'Add highlighted item & jump directly to Cart Qty' },
      { keys: 'Alt + S', desc: 'Open Generic Salt Substitutes for highlighted item / row' },
    ],
  },
  {
    title: 'Cart & Line Editing',
    items: [
      { keys: 'F5 or Alt + C', desc: 'Focus Cart table (Qty cell)' },
      { keys: 'Up / Down', desc: 'Move across Cart line items' },
      { keys: 'Left / Right or Tab', desc: 'Navigate Batch -> Strip/Pack -> Qty -> Days -> Disc% -> Remove' },
      { keys: 'Space', desc: 'Toggle Strip vs Pack unit selling mode' },
      { keys: '+ / -', desc: 'Increment or decrement active line quantity' },
      { keys: 'Delete / Backspace', desc: 'Remove highlighted item from cart' },
    ],
  },
  {
    title: 'Customer, Hold & Discounts',
    items: [
      { keys: 'F3', desc: 'Jump to Customer & Khata selector dropdown' },
      { keys: 'Alt + N', desc: 'Quick Register new Customer / Khata account inline' },
      { keys: 'F4 or Cmd/Ctrl + H', desc: 'Hold / Park active customer bill' },
      { keys: 'F9', desc: 'Open Held Bills Queue (Up/Down + Enter to resume)' },
      { keys: 'F6', desc: 'Jump to Bill Discount % input' },
    ],
  },
  {
    title: 'Multi-Currency & Payment',
    items: [
      { keys: 'F7', desc: 'Toggle Tender Currency (NPR <-> INR)' },
      { keys: 'F8', desc: 'Jump to Payment Split Amount input' },
      { keys: 'Alt + E', desc: 'Apply Exact Grand Total to single payment' },
      { keys: 'Alt + +', desc: 'Add additional split payment line (Cash + QR + INR + Khata)' },
      { keys: 'F12 or Cmd/Ctrl + Enter', desc: 'Complete & Finalize Checkout (auto-refocus Search after)' },
      { keys: 'Esc', desc: 'Close active popup / drawer cleanly' },
    ],
  },
];

export const PosKeyboardCheatSheetModal: React.FC<PosKeyboardCheatSheetModalProps> = ({
  isOpen,
  onClose,
}) => {
  useEffect(() => {
    if (!isOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 bg-[#0F172A]/50 flex items-center justify-center p-4">
      <div className="bg-white border border-[#CBD5E1] rounded-xl w-full max-w-2xl shadow-2xl overflow-hidden max-h-[88vh] flex flex-col">
        <div className="px-4 py-3 border-b border-[#E2E8F0] bg-[#0F172A] text-white flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Keyboard className="w-4 h-4 text-emerald-400" />
            <div>
              <h3 className="text-sm font-semibold">NepalPharma Zero-Mouse POS Keyboard Map</h3>
              <p className="text-[11px] text-slate-300">
                100% keyboard billing workflow · Press <kbd className="px-1 rounded bg-slate-800 border border-slate-600 font-mono-num">Esc</kbd> to close
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded hover:bg-slate-800 text-slate-300 hover:text-white cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-4 overflow-y-auto grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
          {SHORTCUT_GROUPS.map((grp) => (
            <div
              key={grp.title}
              className="rounded-lg border border-[#E2E8F0] bg-[#F8FAFC] p-3 space-y-2"
            >
              <div className="font-semibold text-[#0F766E] uppercase tracking-wider text-[11px]">
                {grp.title}
              </div>
              <div className="space-y-1.5">
                {grp.items.map((item) => (
                  <div key={item.keys} className="flex flex-col gap-0.5 border-b border-[#E2E8F0]/70 pb-1 last:border-b-0 last:pb-0">
                    <kbd className="inline-block w-fit px-1.5 py-0.5 rounded bg-white border border-[#CBD5E1] font-mono-num text-[10px] font-semibold text-[#0F172A]">
                      {item.keys}
                    </kbd>
                    <span className="text-[11px] text-[#475569]">{item.desc}</span>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
