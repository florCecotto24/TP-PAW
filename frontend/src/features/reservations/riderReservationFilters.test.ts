import { describe, expect, it } from 'vitest';

import {
  filtersToRiderSearchParams,
  hasActiveRiderReservationFilters,
  parseRiderReservationFilters,
  reservationStatusFilterOptions,
  riderPageIndex,
  showRiderFilterClear,
} from './riderReservationFilters';

describe('parseRiderReservationFilters', () => {
  it('testUnknownStatusesAreDropped', () => {
    // 1.Arrange
    const params = new URLSearchParams('riderStatus=pending&riderStatus=lost&riderStatus=finished');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.riderStatus).toEqual(['pending', 'finished']);
  });

  it('testAnInvertedPriceRangeIsDropped', () => {
    // 1.Arrange
    const params = new URLSearchParams('priceMin=500&priceMax=100');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect([filters.priceMin, filters.priceMax]).toEqual([undefined, undefined]);
  });

  it.each<{ value: string }>([{ value: '-5' }, { value: 'cheap' }])('testThePrice $value is ignored', ({ value }) => {
    // 1.Arrange
    const params = new URLSearchParams({ priceMin: value });

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.priceMin).toBeUndefined();
  });

  it('testAnUnknownSortIsIgnored', () => {
    // 1.Arrange
    const params = new URLSearchParams('sort=plate,asc');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.sort).toBeUndefined();
  });

  it('testOnlyRatingsThreeToFiveAreKept', () => {
    // 1.Arrange
    const params = new URLSearchParams('rating=2&rating=4');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.rating).toEqual(['4']);
  });
});

describe('filtersToRiderSearchParams', () => {
  it('testTheFiltersSurviveARoundTripThroughTheUrl', () => {
    // 1.Arrange
    const params = new URLSearchParams(
      'q=corolla&riderStatus=accepted&category=suv&priceMin=10&priceMax=90&rating=5&sort=price,asc',
    );

    // 2.Act
    const roundTrip = filtersToRiderSearchParams(parseRiderReservationFilters(params));

    // 3.Assert
    expect(parseRiderReservationFilters(roundTrip)).toEqual(parseRiderReservationFilters(params));
  });
});

describe('riderPageIndex', () => {
  it.each<{ value: string; expected: number }>([
    { value: '2', expected: 2 },
    { value: '-3', expected: 0 },
    { value: 'abc', expected: 0 },
    { value: '1.7', expected: 1 },
  ])('testThePage $value reads as $expected', ({ value, expected }) => {
    // 1.Arrange
    const params = new URLSearchParams({ riderPage: value });

    // 2.Act
    const page = riderPageIndex(params);

    // 3.Assert
    expect(page).toBe(expected);
  });
});

describe('showRiderFilterClear', () => {
  it.each<{ query: string; expected: boolean }>([
    { query: '', expected: false },
    { query: 'sort=date,desc', expected: false },
    { query: 'sort=price,asc', expected: true },
    { query: 'q=fiat', expected: true },
  ])('testClearShowsFor "$query" is $expected', ({ query, expected }) => {
    // 1.Arrange
    const params = new URLSearchParams(query);

    // 2.Act
    const shown = showRiderFilterClear(params);

    // 3.Assert
    expect(shown).toBe(expected);
  });
});

const identity = (key: string) => key;

describe('riderReservationFilters', () => {
  it('testStatusOptionsLeaveOutGenericCancelled', () => {
    // 1.Arrange / 2.Act
    const keys = reservationStatusFilterOptions(identity).map((option) => option.key);

    // 3.Assert — the cancellation variants, not the generic one
    expect(keys).toEqual([
      'pending',
      'accepted',
      'started',
      'cancelled_by_rider',
      'cancelled_by_owner',
      'cancelled_by_admin',
      'cancelled_due_to_missing_payment_proof',
      'finished',
    ]);
  });

  it('testParseDropsGenericCancelled', () => {
    // 1.Arrange
    const params = new URLSearchParams('riderStatus=cancelled&riderStatus=cancelled_by_owner');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.riderStatus).toEqual(['cancelled_by_owner']);
  });

  it('testInvalidValuesAreNotActiveFilters', () => {
    // 1.Arrange
    const params = new URLSearchParams('riderStatus=cancelled&rating=9&priceMin=abc&q=%20');

    // 2.Act / 3.Assert
    expect(hasActiveRiderReservationFilters(params)).toBe(false);
  });

  it('testReversedPriceRangeIsNotAnActiveFilter', () => {
    // 1.Arrange
    const params = new URLSearchParams('priceMin=900&priceMax=100');

    // 2.Act / 3.Assert
    expect(hasActiveRiderReservationFilters(params)).toBe(false);
  });

  it('testAValidStatusIsAnActiveFilter', () => {
    // 1.Arrange
    const params = new URLSearchParams('riderStatus=pending');

    // 2.Act / 3.Assert
    expect(hasActiveRiderReservationFilters(params)).toBe(true);
  });
});
