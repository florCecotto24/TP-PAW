import { describe, expect, it } from 'vitest';

import { ownerCarFilterOptions, parseOwnerReservationFilters } from './ownerReservationFilters';

const identity = (key: string) => key;

describe('ownerReservationFilters', () => {
  it('testStatusOptionsLeaveOutGenericCancelled', () => {
    // 1.Arrange / 2.Act
    const keys = ownerCarFilterOptions(identity).status.map((option) => option.key);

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
    const params = new URLSearchParams('ownerStatus=cancelled&ownerStatus=cancelled_by_rider');

    // 2.Act
    const filters = parseOwnerReservationFilters(params);

    // 3.Assert
    expect(filters.ownerStatus).toEqual(['cancelled_by_rider']);
  });
});
