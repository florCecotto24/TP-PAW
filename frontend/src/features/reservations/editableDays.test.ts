import { describe, expect, it } from 'vitest';
import { editableDayRanges, fitsEditableDays } from './editableDays';

const OWN = { from: '2026-05-06', to: '2026-05-09' };

describe('editableDays', () => {
  it('testTheDaysOfTheReservationJoinTheBookableOnesAroundThem', () => {
    // 1.Arrange
    const bookable = [
      { from: '2026-05-10', to: '2026-05-12' },
      { from: '2026-05-01', to: '2026-05-05' },
    ];

    // 2.Act
    const ranges = editableDayRanges(bookable, OWN);

    // 3.Assert
    expect(ranges).toEqual([{ from: '2026-05-01', to: '2026-05-12' }]);
  });

  it('testDaysThatAreNotNextToEachOtherStayApart', () => {
    // 1.Arrange
    const bookable = [{ from: '2026-05-01', to: '2026-05-04' }];

    // 2.Act
    const ranges = editableDayRanges(bookable, OWN);

    // 3.Assert
    expect(ranges).toEqual([bookable[0], OWN]);
  });

  it('testACarWithoutBookableDaysLeavesTheDaysOfTheReservation', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(editableDayRanges([], OWN)).toEqual([OWN]);
  });

  it.each([
    { start: '2026-05-06', end: '2026-05-09', fits: true },
    { start: '2026-05-04', end: '2026-05-06', fits: false },
    { start: '2026-05-09', end: '2026-05-06', fits: false },
    { start: '2026-05-08', end: '2026-05-10', fits: false },
  ])('testMovingFrom $start To $end Fits $fits', ({ start, end, fits }) => {
    // 1.Arrange
    const ranges = [{ from: '2026-05-01', to: '2026-05-04' }, OWN];

    // 2.Act / 3.Assert
    expect(fitsEditableDays(start, end, ranges)).toBe(fits);
  });
});
