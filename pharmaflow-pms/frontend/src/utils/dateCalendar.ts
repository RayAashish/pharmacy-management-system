import { CalendarMode } from '../types';

/**
 * Bikram Sambat (BS) month lengths starting from 2077 BS (2020-04-13 AD).
 */
const BS_MONTH_DAYS: Record<number, number[]> = {
  2077: [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31],
  2078: [31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30],
  2079: [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
  2080: [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30],
  2081: [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31],
  2082: [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
  2083: [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
  2084: [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31],
  2085: [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 30],
  2086: [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
  2087: [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
  2088: [30, 31, 32, 32, 30, 31, 30, 29, 30, 29, 30, 30],
};

const BS_EPOCH_UTC_MS = Date.UTC(2020, 3, 13); // 2020-04-13 AD == 2077-01-01 BS
const BS_MONTH_NAMES = [
  'Baisakh', 'Jestha', 'Ashadh', 'Shrawan', 'Bhadra', 'Ashwin',
  'Kartik', 'Mangsir', 'Poush', 'Magh', 'Falgun', 'Chaitra',
];

export function adToBsString(dateInput: Date | string): string | null {
  const d = typeof dateInput === 'string' ? new Date(dateInput) : dateInput;
  if (Number.isNaN(d.getTime())) return null;

  const targetUtc = Date.UTC(d.getFullYear(), d.getMonth(), d.getDate());
  let diffDays = Math.floor((targetUtc - BS_EPOCH_UTC_MS) / 86_400_000);
  if (diffDays < 0) return null;

  for (let year = 2077; year <= 2088; year++) {
    const months = BS_MONTH_DAYS[year];
    for (let m = 0; m < 12; m++) {
      const daysInMonth = months[m];
      if (diffDays < daysInMonth) {
        const day = diffDays + 1;
        const mm = String(m + 1).padStart(2, '0');
        const dd = String(day).padStart(2, '0');
        return `${year}-${mm}-${dd} BS (${BS_MONTH_NAMES[m]} ${day})`;
      }
      diffDays -= daysInMonth;
    }
  }
  return null;
}

export function formatDualDate(isoDateTime: string | Date, mode: CalendarMode): { primary: string; bs: string | null } {
  const d = typeof isoDateTime === 'string' ? new Date(isoDateTime) : isoDateTime;
  const yyyy = d.getFullYear();
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const min = String(d.getMinutes()).padStart(2, '0');
  const adFormatted = `${yyyy}-${mm}-${dd} ${hh}:${min}`;
  const bs = mode === 'BS_AND_AD' ? adToBsString(d) : null;
  return { primary: adFormatted, bs };
}
