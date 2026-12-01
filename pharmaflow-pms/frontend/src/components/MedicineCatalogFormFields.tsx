import React, { useEffect, useRef, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { pharmaApi } from '../services/pharmaApi';
import type { DosageForm, DrugSchedule, SaltComponentDto, UnitType } from '../types';
import {
  HSN_CATEGORY_OPTIONS,
  isPresetHsnCode,
  suggestHsnForDosageForm,
} from '../utils/catalogHelpers';

export interface MedicineFormValues {
  sku: string;
  barcode: string;
  brandName: string;
  saltComponents: SaltComponentDto[];
  isSaltNotApplicable: boolean;
  defaultCourseDays: string;
  manufacturer: string;
  dosageForm: DosageForm;
  unitType: UnitType;
  unitsPerPack: number;
  hsnOrCategoryCode: string;
  taxRatePercent: number;
  drugSchedule: DrugSchedule;
  reorderLevelBaseUnits: number;
  active?: boolean;
}

interface MedicineCatalogFormFieldsProps {
  value: MedicineFormValues;
  onChange: React.Dispatch<React.SetStateAction<MedicineFormValues>>;
  knownSalts: SaltComponentDto[];
  isNewItem: boolean;
  showActiveToggle?: boolean;
  compact?: boolean;
  saltListId?: string;
}

export const MedicineCatalogFormFields: React.FC<MedicineCatalogFormFieldsProps> = ({
  value,
  onChange,
  knownSalts,
  isNewItem,
  showActiveToggle = false,
  compact = false,
  saltListId = 'known-salts-datalist',
}) => {
  const brandInputRef = useRef<HTMLInputElement | null>(null);
  const [skuManual, setSkuManual] = useState(!isNewItem);
  const [skuLoading, setSkuLoading] = useState(false);
  const [hsnManual, setHsnManual] = useState(!isNewItem);

  const selectedHsnOption = isPresetHsnCode(value.hsnOrCategoryCode)
    ? value.hsnOrCategoryCode.trim().toUpperCase()
    : 'CUSTOM';

  useEffect(() => {
    if (!isNewItem || skuManual) return;
    const trimmedBrand = value.brandName.trim();
    if (!trimmedBrand) return;

    let cancelled = false;
    const timer = window.setTimeout(() => {
      setSkuLoading(true);
      void pharmaApi
        .suggestMedicineSku(trimmedBrand)
        .then((res) => {
          if (!cancelled && res.sku) {
            onChange((prev) => ({ ...prev, sku: res.sku }));
          }
        })
        .catch(() => {})
        .finally(() => {
          if (!cancelled) setSkuLoading(false);
        });
    }, 220);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [value.brandName, isNewItem, skuManual, onChange]);

  const triggerAutoSku = () => {
    setSkuManual(false);
    setSkuLoading(true);
    void pharmaApi
      .suggestMedicineSku(value.brandName.trim() || 'MED')
      .then((res) => {
        if (res.sku) {
          onChange((prev) => ({ ...prev, sku: res.sku }));
        }
      })
      .catch(() => {})
      .finally(() => setSkuLoading(false));
  };

  const handleBarcodeKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      e.stopPropagation();
      brandInputRef.current?.focus();
    }
  };

  const handleDosageFormChange = (nextForm: DosageForm) => {
    onChange((prev) => ({
      ...prev,
      dosageForm: nextForm,
      hsnOrCategoryCode:
        isNewItem && !hsnManual ? suggestHsnForDosageForm(nextForm) : prev.hsnOrCategoryCode,
    }));
  };

  return (
    <div className={compact ? 'space-y-2.5 text-xs' : 'space-y-3 text-xs'}>
      {/* Barcode + Brand Name + Smart SKU */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div>
          <label className="block font-medium text-[#334155] mb-1">Barcode (Optional)</label>
          <input
            type="text"
            value={value.barcode}
            onChange={(e) => onChange((p) => ({ ...p, barcode: e.target.value }))}
            onKeyDown={handleBarcodeKeyDown}
            placeholder="Scan or leave blank if unprinted"
            className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
          />
          <p className="text-[10px] text-[#64748B] mt-0.5">
            Scan box with USB scanner or leave blank if unprinted (Enter jumps to Brand Name).
          </p>
        </div>

        <div>
          <div className="flex items-center justify-between mb-1">
            <label className="font-medium text-[#334155] flex items-center gap-1.5">
              <span>SKU (Auto or Custom)</span>
              {isNewItem && !skuManual && (
                <span className="px-1.5 py-0.2 rounded bg-[#CCFBF1] text-[#0F766E] border border-[#99F6E4] text-[10px] font-semibold">
                  Auto
                </span>
              )}
            </label>
            <button
              type="button"
              onClick={triggerAutoSku}
              className="inline-flex items-center gap-1 text-[10px] font-semibold text-[#0F766E] hover:underline cursor-pointer"
              title="Generate fresh unique PF SKU from Brand Name"
            >
              <RefreshCw className={`w-2.5 h-2.5 ${skuLoading ? 'animate-spin' : ''}`} />
              <span>Suggest</span>
            </button>
          </div>
          <input
            type="text"
            value={value.sku}
            onChange={(e) => {
              const raw = e.target.value;
              setSkuManual(raw.trim().length > 0);
              onChange((p) => ({ ...p, sku: raw.toUpperCase() }));
            }}
            placeholder="Auto-generated e.g. PF-AMOX-001"
            className="w-full px-2.5 py-1.5 font-mono-num uppercase border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
          />
        </div>
      </div>

      <div>
        <label className="block font-medium text-[#334155] mb-1">Brand Name *</label>
        <input
          ref={brandInputRef}
          type="text"
          required
          value={value.brandName}
          onChange={(e) => onChange((p) => ({ ...p, brandName: e.target.value }))}
          placeholder="e.g. Augmentin 625 Duo Tablet"
          className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded focus:outline-none focus:border-[#0F766E]"
        />
      </div>

      {/* Multi-Salt Active Composition */}
      <div className="border border-[#E2E8F0] rounded p-2.5 bg-[#F8FAFC] space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <label className="font-semibold text-[#0F172A]">
            Active Generic Salt / Composition {!value.isSaltNotApplicable && '*'}
          </label>
          <label className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#475569] cursor-pointer">
            <input
              type="checkbox"
              checked={value.isSaltNotApplicable}
              onChange={(e) => {
                const checked = e.target.checked;
                onChange((p) => ({
                  ...p,
                  isSaltNotApplicable: checked,
                  saltComponents: checked
                    ? []
                    : p.saltComponents.length > 0
                      ? p.saltComponents
                      : [{ saltName: '', strength: '' }],
                }));
              }}
              className="rounded border-[#CBD5E1]"
            />
            <span>Not Applicable (Surgical / Device / Cosmetic / N/A)</span>
          </label>
        </div>

        {!value.isSaltNotApplicable && (
          <>
            <datalist id={saltListId}>
              {knownSalts.map((ks, idx) => (
                <option key={`${ks.saltName}-${idx}`} value={ks.saltName} />
              ))}
            </datalist>
            <div className="space-y-1.5">
              {value.saltComponents.map((row, idx) => (
                <div key={idx} className="grid grid-cols-12 gap-1.5 items-center">
                  <input
                    type="text"
                    list={saltListId}
                    value={row.saltName}
                    onChange={(e) => {
                      const val = e.target.value;
                      onChange((p) => ({
                        ...p,
                        saltComponents: p.saltComponents.map((c, i) =>
                          i === idx ? { ...c, saltName: val } : c
                        ),
                      }));
                    }}
                    placeholder="Salt name (e.g. Amoxycillin)"
                    className="col-span-7 px-2 py-1 border border-[#CBD5E1] rounded bg-white"
                  />
                  <input
                    type="text"
                    value={row.strength}
                    onChange={(e) => {
                      const val = e.target.value;
                      onChange((p) => ({
                        ...p,
                        saltComponents: p.saltComponents.map((c, i) =>
                          i === idx ? { ...c, strength: val } : c
                        ),
                      }));
                    }}
                    placeholder="Strength (e.g. 500mg)"
                    className="col-span-4 px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
                  />
                  <button
                    type="button"
                    disabled={value.saltComponents.length <= 1}
                    onClick={() =>
                      onChange((p) => ({
                        ...p,
                        saltComponents: p.saltComponents.filter((_, i) => i !== idx),
                      }))
                    }
                    className="col-span-1 px-1.5 py-1 rounded border border-[#CBD5E1] bg-white hover:bg-[#FEE2E2] text-[#B91C1C] disabled:opacity-40 cursor-pointer"
                  >
                    ×
                  </button>
                </div>
              ))}
            </div>
            <button
              type="button"
              onClick={() =>
                onChange((p) => ({
                  ...p,
                  saltComponents: [...p.saltComponents, { saltName: '', strength: '' }],
                }))
              }
              className="px-2 py-1 rounded border border-[#99F6E4] bg-[#F0FDFA] text-[#0F766E] text-[11px] font-medium cursor-pointer"
            >
              + Add Salt Component
            </button>
          </>
        )}
      </div>

      {/* Manufacturer & Default Course Days */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div>
          <label className="block font-medium text-[#334155] mb-1">Manufacturer *</label>
          <input
            type="text"
            required
            value={value.manufacturer}
            onChange={(e) => onChange((p) => ({ ...p, manufacturer: e.target.value }))}
            placeholder="e.g. GSK / Cipla / Sun Pharma"
            className="w-full px-2.5 py-1.5 border border-[#CBD5E1] rounded"
          />
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1">Default Refill Course (Days)</label>
          <input
            type="number"
            min={1}
            value={value.defaultCourseDays}
            onChange={(e) => onChange((p) => ({ ...p, defaultCourseDays: e.target.value }))}
            placeholder="Optional (e.g. 30 for chronic)"
            className="w-full px-2.5 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
      </div>

      {/* Dosage Form, Unit Type, Units/Pack */}
      <div className="grid grid-cols-3 gap-3">
        <div>
          <label className="block font-medium text-[#334155] mb-1">Form</label>
          <select
            value={value.dosageForm}
            onChange={(e) => handleDosageFormChange(e.target.value as DosageForm)}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            <option value="TABLET">Tablet</option>
            <option value="CAPSULE">Capsule</option>
            <option value="SYRUP">Syrup</option>
            <option value="INJECTION">Injection</option>
            <option value="SURGICAL">Surgical</option>
            <option value="OTC">OTC</option>
          </select>
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1">Pack Unit</label>
          <select
            value={value.unitType}
            onChange={(e) => onChange((p) => ({ ...p, unitType: e.target.value as UnitType }))}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            <option value="STRIP">Strip</option>
            <option value="BOTTLE">Bottle</option>
            <option value="BOX">Box</option>
            <option value="PIECE">Piece</option>
          </select>
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1">Units / Pack *</label>
          <input
            type="number"
            min={1}
            required
            value={value.unitsPerPack}
            onChange={(e) =>
              onChange((p) => ({ ...p, unitsPerPack: Math.max(1, Number(e.target.value) || 1) }))
            }
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
      </div>

      {/* Plain-English HSN Category Dropdown + Schedule */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div>
          <label className="block font-medium text-[#334155] mb-1">
            GST / HSN Tax Category
          </label>
          <select
            value={selectedHsnOption}
            onChange={(e) => {
              const code = e.target.value;
              setHsnManual(true);
              if (code === 'CUSTOM') {
                onChange((p) => ({
                  ...p,
                  hsnOrCategoryCode: isPresetHsnCode(p.hsnOrCategoryCode) ? '' : p.hsnOrCategoryCode,
                }));
              } else {
                onChange((p) => ({ ...p, hsnOrCategoryCode: code }));
              }
            }}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            {HSN_CATEGORY_OPTIONS.map((opt) => (
              <option key={opt.code} value={opt.code}>
                {opt.label}
              </option>
            ))}
          </select>
          {selectedHsnOption === 'CUSTOM' && (
            <input
              type="text"
              value={value.hsnOrCategoryCode}
              onChange={(e) => {
                setHsnManual(true);
                onChange((p) => ({ ...p, hsnOrCategoryCode: e.target.value.toUpperCase() }));
              }}
              placeholder="Enter custom HSN / category code"
              className="mt-1.5 w-full px-2 py-1 font-mono-num border border-[#CBD5E1] rounded bg-white"
            />
          )}
        </div>

        <div>
          <label className="block font-medium text-[#334155] mb-1">Schedule Class</label>
          <select
            value={value.drugSchedule}
            onChange={(e) => onChange((p) => ({ ...p, drugSchedule: e.target.value as DrugSchedule }))}
            className="w-full px-2 py-1.5 border border-[#CBD5E1] rounded bg-white"
          >
            <option value="GENERAL">General / OTC</option>
            <option value="CONTROLLED_PSYCHOTROPIC">Controlled Psychotropic</option>
            <option value="CONTROLLED_NARCOTIC">Controlled Narcotic</option>
          </select>
        </div>
      </div>

      {/* Tax %, Reorder Level & Optional Active Toggle */}
      <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 items-end">
        <div>
          <label className="block font-medium text-[#334155] mb-1">Tax %</label>
          <input
            type="number"
            min={0}
            step="0.01"
            value={value.taxRatePercent}
            onChange={(e) =>
              onChange((p) => ({ ...p, taxRatePercent: Number(e.target.value) || 0 }))
            }
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
        <div>
          <label className="block font-medium text-[#334155] mb-1">Reorder Base Units</label>
          <input
            type="number"
            min={0}
            value={value.reorderLevelBaseUnits}
            onChange={(e) =>
              onChange((p) => ({ ...p, reorderLevelBaseUnits: Math.max(0, Number(e.target.value) || 0) }))
            }
            className="w-full px-2 py-1.5 font-mono-num border border-[#CBD5E1] rounded"
          />
        </div>
        {showActiveToggle && (
          <label className="flex items-center gap-2 pb-1.5 text-xs text-[#334155] font-medium cursor-pointer">
            <input
              type="checkbox"
              checked={value.active !== false}
              onChange={(e) => onChange((p) => ({ ...p, active: e.target.checked }))}
              className="rounded border-[#CBD5E1]"
            />
            <span>Active in POS &amp; Search</span>
          </label>
        )}
      </div>
    </div>
  );
};
