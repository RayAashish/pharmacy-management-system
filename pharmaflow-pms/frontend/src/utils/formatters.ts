import { DosageForm, DrugSchedule, SellUnitMode, UnitType } from '../types';

export function round2(val: number): number {
  return Math.round((val + Number.EPSILON) * 100) / 100;
}

export function formatMoney(amount: number, currencySymbol = 'Rs'): string {
  return `${currencySymbol}${amount.toFixed(2)}`;
}

export function formatUnitLabel(unitType: UnitType, dosageForm: DosageForm, mode: SellUnitMode, qty = 1): string {
  if (mode === 'PACK') {
    const singular: Record<UnitType, string> = {
      STRIP: 'Strip',
      BOTTLE: 'Bottle',
      BOX: 'Box',
      PIECE: 'Piece',
    };
    const plural: Record<UnitType, string> = {
      STRIP: 'Strips',
      BOTTLE: 'Bottles',
      BOX: 'Boxes',
      PIECE: 'Pieces',
    };
    return qty === 1 ? singular[unitType] : plural[unitType];
  }
  if (dosageForm === 'TABLET') return qty === 1 ? 'Tab' : 'Tabs';
  if (dosageForm === 'CAPSULE') return qty === 1 ? 'Cap' : 'Caps';
  return qty === 1 ? 'Unit' : 'Units';
}

export function formatScheduleBadge(schedule: DrugSchedule): { label: string; tone: string } {
  switch (schedule) {
    case 'CONTROLLED_NARCOTIC':
      return { label: 'NARCOTIC', tone: 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]' };
    case 'CONTROLLED_PSYCHOTROPIC':
      return { label: 'PSYCHOTROPIC', tone: 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]' };
    default:
      return { label: 'GENERAL', tone: 'bg-[#F8FAFC] text-[#475569] border-[#E2E8F0]' };
  }
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
