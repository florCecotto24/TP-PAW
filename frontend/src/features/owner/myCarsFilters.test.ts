import { describe, expect, it } from 'vitest';

import { MY_CARS_SORT_OPTIONS, parseMyCarsFilters } from './myCarsFilters';

describe('myCarsFilters', () => {
  it('testMyCarsSortOptionsOmitOldest', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(MY_CARS_SORT_OPTIONS).not.toContain('date,asc');
  });

  it('testMyCarsParseDropsOldestSort', () => {
    // 1.Arrange
    const params = new URLSearchParams('sort=date,asc');

    // 2.Act
    const filters = parseMyCarsFilters(params);

    // 3.Assert
    expect(filters.sort).toBeUndefined();
  });

  it('testMyCarsParseKeepsSupportedSort', () => {
    // 1.Arrange
    const params = new URLSearchParams('sort=rating,desc');

    // 2.Act
    const filters = parseMyCarsFilters(params);

    // 3.Assert
    expect(filters.sort).toBe('rating,desc');
  });
});
