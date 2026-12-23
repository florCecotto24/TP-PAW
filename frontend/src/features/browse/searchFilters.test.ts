import { describe, expect, it } from 'vitest';

import {
  filtersToApiParams,
  filtersToSearchParams,
  isEmptyFilters,
  parseFilters,
} from './searchFilters';
import type { NeighborhoodDto } from './types';

describe('searchFilters multi-select', () => {
  it('testParseFiltersReadsRepeatedPowertrainParams', () => {
    // 1.Arrange
    const params = new URLSearchParams(
      'powertrain=gasoline&powertrain=diesel&powertrain=hybrid&powertrain=electric&powertrain=cng',
    );
    // 2.Act
    const filters = parseFilters(params);
    // 3.Assert
    expect(filters.powertrain).toEqual(['gasoline', 'diesel', 'hybrid', 'electric', 'cng']);
  });

  it('testFiltersToApiParamsEmitsRepeatedPowertrainKeys', () => {
    // 1.Arrange
    const filters = {
      powertrain: ['gasoline', 'diesel', 'hybrid'] as const,
    };
    // 2.Act
    const api = filtersToApiParams({ ...filters, powertrain: [...filters.powertrain] });
    // 3.Assert
    expect(api.powertrain).toEqual(['gasoline', 'diesel', 'hybrid']);
  });

  it('testRoundTripPreservesMultiCategoryAndNeighborhoods', () => {
    // 1.Arrange
    const original = {
      category: ['sedan', 'suv'] as const,
      neighborhoodIds: [1, 3],
      rating: ['4', '5'],
      priceMarket: ['below_market', 'at_market'] as const,
    };
    // 2.Act
    const params = filtersToSearchParams({
      category: [...original.category],
      neighborhoodIds: original.neighborhoodIds,
      rating: original.rating,
      priceMarket: [...original.priceMarket],
    });
    const parsed = parseFilters(params);
    // 3.Assert
    expect(parsed.category).toEqual(['sedan', 'suv']);
    expect(parsed.neighborhoodIds).toEqual([1, 3]);
    expect(parsed.rating).toEqual(['4', '5']);
    expect(parsed.priceMarket).toEqual(['below_market', 'at_market']);
  });

  it('testIsEmptyFiltersTreatsEmptyArraysAsEmpty', () => {
    // 2.Act / 3.Assert
    expect(isEmptyFilters({ powertrain: [] })).toBe(true);
  });

  it('testIsEmptyFiltersIsFalseWithAChosenValue', () => {
    // 2.Act / 3.Assert
    expect(isEmptyFilters({ powertrain: ['gasoline'] })).toBe(false);
  });
});

describe('searchFilters neighborhoods', () => {
  const catalog: NeighborhoodDto[] = [
    { name: 'Palermo', links: { self: 'http://localhost/webapp/api/neighborhoods/3' } },
    { name: 'Belgrano', links: { self: 'http://localhost/webapp/api/neighborhoods/8' } },
  ];

  it('testTheApiGetsTheNeighborhoodUrnsNotTheirIds', () => {
    // 1.Arrange
    const filters = parseFilters(new URLSearchParams('neighborhoodId=3&neighborhoodId=8'));

    // 2.Act
    const params = filtersToApiParams(filters, catalog);

    // 3.Assert
    expect(params.neighborhood).toEqual([
      'http://localhost/webapp/api/neighborhoods/3',
      'http://localhost/webapp/api/neighborhoods/8',
    ]);
    expect(params).not.toHaveProperty('neighborhoodId');
  });

  it('testUnknownNeighborhoodIdsAreOmittedInsteadOfFabricated', () => {
    // 1.Arrange
    const filters = parseFilters(new URLSearchParams('neighborhoodId=3&neighborhoodId=99'));

    // 2.Act
    const params = filtersToApiParams(filters, catalog);

    // 3.Assert
    expect(params.neighborhood).toEqual(['http://localhost/webapp/api/neighborhoods/3']);
  });
});
