import { describe, expect, it } from 'vitest';

import { parseOwnerReservationFilters } from './ownerReservationFilters';
import { urlReservationSortToApi } from './reservationListSort';
import { parseRiderReservationFilters } from './riderReservationFilters';

describe('reservation list sorts', () => {
  it('testRiderSortDropsUnsupportedRating', () => {
    // 1.Arrange
    const params = new URLSearchParams('sort=rating,desc');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.sort).toBeUndefined();
  });

  it('testOwnerSortDropsUnsupportedRating', () => {
    // 1.Arrange
    const params = new URLSearchParams('ownerSort=rating,desc');

    // 2.Act
    const filters = parseOwnerReservationFilters(params);

    // 3.Assert
    expect(filters.ownerSort).toBeUndefined();
  });

  it('testRiderSortKeepsOldestFirst', () => {
    // 1.Arrange
    const params = new URLSearchParams('sort=date,asc');

    // 2.Act
    const filters = parseRiderReservationFilters(params);

    // 3.Assert
    expect(filters.sort).toBe('date,asc');
  });

  it('testOldestFirstAsksTheApiForTheOldest', () => {
    // 1.Arrange / 2.Act
    const sort = urlReservationSortToApi('date,asc');

    // 3.Assert
    expect(sort).toBe('oldest');
  });
});
