import { describe, expect, it } from 'vitest';

import { filtersToMyCarsSearchParams, parseMyCarsFilters } from './myCarsFilters';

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

  it('testMyCarsFiltersSurviveTheUrl', () => {
    // 1.Arrange
    const filters = parseMyCarsFilters(
      new URLSearchParams('q=fiat&listingStatus=paused&category=suv&priceMin=100&priceMax=900&rating=4&sort=price,asc'),
    );

    // 2.Act
    const again = parseMyCarsFilters(filtersToMyCarsSearchParams(filters));

    // 3.Assert — what the page writes to the URL reads back the same
    expect(again).toEqual(filters);
  });
});
