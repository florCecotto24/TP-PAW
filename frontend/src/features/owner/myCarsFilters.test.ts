import { describe, expect, it } from 'vitest';

import { parseMyCarsFilters } from './myCarsFilters';

describe('myCarsFilters', () => {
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
