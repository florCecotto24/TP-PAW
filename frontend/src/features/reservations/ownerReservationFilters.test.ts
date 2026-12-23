import { describe, expect, it } from 'vitest';

import {
  filtersToOwnerSearchParams,
  hasActiveOwnerReservationFilters,
  ownerCarFilterOptions,
  ownerReservationsBasePath,
  parseOwnerReservationFilters,
} from './ownerReservationFilters';

describe('parseOwnerReservationFilters', () => {
  it('testUnknownStatusesAreDropped', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerStatus=started&ownerStatus=archived');

    // 2.Act
    const filters = parseOwnerReservationFilters(params);

    // 3.Assert
    expect(filters.ownerStatus).toEqual(['started']);
  });

  it('testAnInvertedPriceRangeIsDropped', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerPriceMin=300&ownerPriceMax=20');

    // 2.Act
    const filters = parseOwnerReservationFilters(params);

    // 3.Assert
    expect([filters.ownerPriceMin, filters.ownerPriceMax]).toEqual([undefined, undefined]);
  });
});

describe('filtersToOwnerSearchParams', () => {
  it('testTheFiltersSurviveARoundTripThroughTheUrl', () => {
    // 1.Arrange
    const params = new URLSearchParams(
      'ownerQ=van&ownerStatus=pending&ownerTransmission=automatic&ownerPriceMax=80&ownerSort=date,asc',
    );

    // 2.Act
    const roundTrip = filtersToOwnerSearchParams(parseOwnerReservationFilters(params));

    // 3.Assert
    expect(parseOwnerReservationFilters(roundTrip)).toEqual(parseOwnerReservationFilters(params));
  });
});

describe('hasActiveOwnerReservationFilters', () => {
  it.each<{ scopedToCar: boolean; expected: boolean }>([
    { scopedToCar: false, expected: true },
    { scopedToCar: true, expected: false },
  ])('testACarFilterCountsWhenScopedToCar $scopedToCar is $expected', ({ scopedToCar, expected }) => {
    // 1.Arrange — one car's list has no car filters to clear
    const params = new URLSearchParams('ownerCategory=suv');

    // 2.Act
    const active = hasActiveOwnerReservationFilters(params, scopedToCar);

    // 3.Assert
    expect(active).toBe(expected);
  });
});

describe('ownerReservationsBasePath', () => {
  it('testThePageAndSortAreLeftOutOfTheBasePath', () => {
    // 1.Arrange
    const params = new URLSearchParams('page=3&ownerSort=price,asc&ownerStatus=pending');

    // 2.Act
    const path = ownerReservationsBasePath(params);

    // 3.Assert
    expect(path.endsWith('?ownerStatus=pending')).toBe(true);
  });
});

const identity = (key: string) => key;

describe('ownerReservationFilters', () => {
  it('testStatusOptionsLeaveOutGenericCancelled', () => {
    // 1.Arrange / 2.Act
    const keys = ownerCarFilterOptions(identity).status.map((option) => option.key);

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
    const params = new URLSearchParams('ownerStatus=cancelled&ownerStatus=cancelled_by_rider');

    // 2.Act
    const filters = parseOwnerReservationFilters(params);

    // 3.Assert
    expect(filters.ownerStatus).toEqual(['cancelled_by_rider']);
  });

  it('testInvalidValuesAreNotActiveFilters', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerStatus=cancelled&ownerRating=9&ownerPriceMin=abc');

    // 2.Act / 3.Assert
    expect(hasActiveOwnerReservationFilters(params, false)).toBe(false);
  });

  it('testReversedPriceRangeIsNotAnActiveFilter', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerPriceMin=900&ownerPriceMax=100');

    // 2.Act / 3.Assert
    expect(hasActiveOwnerReservationFilters(params, false)).toBe(false);
  });

  it('testCategoryDoesNotCountWhenScopedToACar', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerCategory=suv');

    // 2.Act
    const active = [hasActiveOwnerReservationFilters(params, false), hasActiveOwnerReservationFilters(params, true)];

    // 3.Assert
    expect(active).toEqual([true, false]);
  });
});
