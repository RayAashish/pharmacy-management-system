import React, { useMemo } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { SaltComponentDto } from '../types';

interface MultiSaltInputProps {
  saltComponents: SaltComponentDto[];
  isNotApplicable: boolean;
  suggestions: SaltComponentDto[];
  onChange: (nextComponents: SaltComponentDto[], nextNotApplicable: boolean) => void;
}

export const MultiSaltInput: React.FC<MultiSaltInputProps> = ({
  saltComponents,
  isNotApplicable,
  suggestions,
  onChange,
}) => {
  const uniqueNames = useMemo(() => {
    const set = new Set<string>();
    for (const s of suggestions) {
      if (s.saltName.trim()) set.add(s.saltName.trim());
    }
    return Array.from(set).sort((a, b) => a.localeCompare(b));
  }, [suggestions]);

  const canonicalPreview = isNotApplicable
    ? 'N/A (Non-Drug / Surgical / OTC)'
    : saltComponents
        .filter((s) => s.saltName.trim().length > 0)
        .map((s) => (s.strength.trim() ? `${s.saltName.trim()} ${s.strength.trim()}` : s.saltName.trim()))
        .join(' + ') || 'Add at least one active salt';

  const updateRow = (idx: number, patch: Partial<SaltComponentDto>) => {
    const next = saltComponents.map((row, i) => (i === idx ? { ...row, ...patch } : row));
    onChange(next, false);
  };

  const addRow = () => {
    onChange([...saltComponents, { saltName: '', strength: '' }], false);
  };

  const removeRow = (idx: number) => {
    const remaining = saltComponents.filter((_, i) => i !== idx);
    onChange(remaining.length > 0 ? remaining : [{ saltName: '', strength: '' }], false);
  };

  const applySuggestion = (sug: SaltComponentDto) => {
    if (isNotApplicable) return;
    const exists = saltComponents.some(
      (c) =>
        c.saltName.trim().toLowerCase() === sug.saltName.trim().toLowerCase() &&
        c.strength.trim().toLowerCase() === sug.strength.trim().toLowerCase()
    );
    if (exists) return;
    const emptyIdx = saltComponents.findIndex((c) => !c.saltName.trim());
    if (emptyIdx >= 0) {
      updateRow(emptyIdx, { saltName: sug.saltName, strength: sug.strength });
    } else {
      onChange([...saltComponents, { saltName: sug.saltName, strength: sug.strength }], false);
    }
  };

  return (
    <div className="space-y-2 rounded-md border border-[#E2E8F0] bg-[#F8FAFC] p-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-[11px] font-semibold text-[#334155]">
          Active Generic Salt Combination *
        </span>
        <label className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#475569] cursor-pointer">
          <input
            type="checkbox"
            checked={isNotApplicable}
            onChange={(e) => {
              const checked = e.target.checked;
              onChange(
                checked
                  ? []
                  : saltComponents.length > 0
                    ? saltComponents
                    : [{ saltName: '', strength: '' }],
                checked
              );
            }}
            className="rounded border-[#CBD5E1] text-[#0F766E] focus:ring-[#0F766E]"
          />
          <span>Not Applicable (N/A — Surgical / Non-Drug Item)</span>
        </label>
      </div>

      {!isNotApplicable && (
        <div className="space-y-1.5">
          {saltComponents.map((row, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-1.5 items-center">
              <div className="col-span-7">
                <input
                  type="text"
                  list="catalog-salt-suggestions"
                  required={idx === 0}
                  value={row.saltName}
                  onChange={(e) => updateRow(idx, { saltName: e.target.value })}
                  placeholder={`Active Salt ${idx + 1} (e.g. Amoxicillin)`}
                  className="w-full px-2 py-1 text-xs border border-[#CBD5E1] rounded bg-white"
                />
              </div>
              <div className="col-span-4">
                <input
                  type="text"
                  value={row.strength}
                  onChange={(e) => updateRow(idx, { strength: e.target.value })}
                  placeholder="Strength (e.g. 500mg)"
                  className="w-full px-2 py-1 text-xs font-mono-num border border-[#CBD5E1] rounded bg-white"
                />
              </div>
              <div className="col-span-1 flex justify-end">
                <button
                  type="button"
                  onClick={() => removeRow(idx)}
                  title="Remove salt"
                  className="p-1 text-[#94A3B8] hover:text-[#B91C1C] cursor-pointer"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}

          <datalist id="catalog-salt-suggestions">
            {uniqueNames.map((name) => (
              <option key={name} value={name} />
            ))}
          </datalist>

          <div className="flex flex-wrap items-center justify-between gap-2 pt-0.5">
            <button
              type="button"
              onClick={addRow}
              className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[#99F6E4] bg-[#F0FDFA] hover:bg-[#CCFBF1] text-[#0F766E] text-[11px] font-medium cursor-pointer"
            >
              <Plus className="w-3 h-3" />
              <span>Add Another Salt</span>
            </button>
            <span className="text-[10px] font-mono-num text-[#64748B] truncate max-w-[300px]">
              Saved as: <strong className="text-[#0F172A]">{canonicalPreview}</strong>
            </span>
          </div>

          {suggestions.length > 0 && (
            <div className="flex flex-wrap items-center gap-1 pt-1 border-t border-[#E2E8F0]">
              <span className="text-[10px] text-[#64748B] mr-1">Catalog salts:</span>
              {suggestions.slice(0, 10).map((s, i) => (
                <button
                  key={`${s.saltName}-${s.strength}-${i}`}
                  type="button"
                  onClick={() => applySuggestion(s)}
                  className="px-1.5 py-0.5 rounded bg-white border border-[#CBD5E1] hover:border-[#0F766E] hover:text-[#0F766E] text-[10px] font-mono-num cursor-pointer"
                >
                  {s.saltName}
                  {s.strength ? ` ${s.strength}` : ''}
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
