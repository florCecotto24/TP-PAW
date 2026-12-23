/** The days a rider can move an unpaid reservation to. */

import { ymdPlusOne } from '../browse/detailReservationFormLogic';

/** Days from `from` to `to`, both included (YYYY-MM-DD). */
export interface DayRange {
  from: string;
  to: string;
}

/**
 * The bookable days of the car plus the reservation's own, which the API leaves out because they are taken.
 * Ranges that touch become one, so a stay fits when a single range covers it.
 */
export function editableDayRanges(bookable: readonly DayRange[], own: DayRange): DayRange[] {
  const sorted = [...bookable, own].sort((a, b) => a.from.localeCompare(b.from));
  const merged: DayRange[] = [];
  for (const { from, to } of sorted) {
    const last = merged[merged.length - 1];
    if (last && from <= ymdPlusOne(last.to)) {
      if (to > last.to) last.to = to;
    } else {
      merged.push({ from, to });
    }
  }
  return merged;
}

/** Whether every day from `start` to `end` can be picked. */
export function fitsEditableDays(start: string, end: string, ranges: readonly DayRange[]): boolean {
  return start <= end && ranges.some((range) => range.from <= start && end <= range.to);
}
