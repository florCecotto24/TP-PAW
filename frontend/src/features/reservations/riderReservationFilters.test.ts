import { describe, expect, it } from 'vitest';

import {
  hasActiveRiderReservationFilters,
  parseRiderReservationFilters,
  reservationStatusFilterOptions,
} from './riderReservationFilters';

const identity = (key: string) => key;

describe('riderReservationFilters', () => {
  it('testStatusOptionsLeaveOutGenericCancelled', () => {
    // 1.Arrange / 2.Act
    const keys = reservationStatusFilterOptions(identity).map((option) => option.key);

    // 3.Assert — the three cancellation variants, not the generic one
    expect(keys).toEqual([
      'pending',
      'accepted',
      'started',
      'cancelled_by_rider',
      'cancelled_by_owner',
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
