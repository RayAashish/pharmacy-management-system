import type { DosageForm } from '../types';

export interface HsnCategoryOption {
  code: string;
  label: string;
  taxHint: string;
}

export const HSN_CATEGORY_OPTIONS: HsnCategoryOption[] = [
  {
    code: 'HSN-3004',
    label: 'Allopathic Medicines & Formulations (Tablets / Syrups / Injections)',
    taxHint: '5% or 12% GST',
  },
  {
    code: 'HSN-3002',
    label: 'Vaccines, Sera, Insulin & Immunologicals',
    taxHint: '5% GST',
  },
  {
    code: 'HSN-3005',
    label: 'Surgical Dressings, Bandages, Gauze & Medicated Tapes',
    taxHint: '12% GST',
  },
  {
    code: 'HSN-9018',
    label: 'Medical Devices, Syringes, Thermometers & BP Monitors',
    taxHint: '12% GST',
  },
  {
    code: 'HSN-3304',
    label: 'Cosmeceuticals, Medicated Soaps & Skincare',
    taxHint: '18% GST',
  },
  {
    code: 'HSN-2106',
    label: 'Nutraceuticals, Protein Supplements & Vitamins',
    taxHint: '18% GST',
  },
  {
    code: 'CUSTOM',
    label: 'Custom / Other HSN Code…',
    taxHint: 'Enter custom HSN',
  },
];

export function isPresetHsnCode(hsn: string): boolean {
  const normalized = hsn.trim().toUpperCase();
  return HSN_CATEGORY_OPTIONS.some((opt) => opt.code !== 'CUSTOM' && opt.code === normalized);
}

export function suggestHsnForDosageForm(dosageForm: DosageForm): string {
  switch (dosageForm) {
    case 'SURGICAL':
      return 'HSN-3005';
    case 'TABLET':
    case 'CAPSULE':
    case 'SYRUP':
    case 'INJECTION':
    case 'OTC':
    default:
      return 'HSN-3004';
  }
}

export function buildClientSkuPreview(brandName: string): string {
  const cleaned = brandName.toUpperCase().replace(/[^A-Z0-9]/g, '');
  const prefix = cleaned ? cleaned.slice(0, 4) : 'MED';
  return `PF-${prefix}-001`;
}
