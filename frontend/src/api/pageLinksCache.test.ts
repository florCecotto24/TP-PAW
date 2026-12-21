import { afterEach, describe, expect, it } from 'vitest';

import {
  clearPageLinksCache,
  pageSizeFromLinks,
  rememberPageLinks,
  resolvePageLink,
  totalPagesFromLinks,
} from './pageLinksCache';

describe('pageLinksCache', () => {
  afterEach(() => {
    clearPageLinksCache();
  });

  it('testStoresAndResolvesServerIssuedPageLinks', () => {
    // 1.Arrange / 2.Act
    rememberPageLinks('cars:recent', 2, {
      first: '/api/cars?sort=recent&page=1&pageSize=8',
      prev: '/api/cars?sort=recent&page=1&pageSize=8',
      next: '/api/cars?sort=recent&page=3&pageSize=8',
      last: '/api/cars?sort=recent&page=5&pageSize=8',
    });

    // 3.Assert
    expect(resolvePageLink('cars:recent', 1)).toBe('/api/cars?sort=recent&page=1&pageSize=8');
    expect(resolvePageLink('cars:recent', 3)).toBe('/api/cars?sort=recent&page=3&pageSize=8');
    expect(resolvePageLink('cars:recent', 5)).toBe('/api/cars?sort=recent&page=5&pageSize=8');
  });

  it('testReturnsNullForUnknownScopeOrPage', () => {
    // 1.Arrange
    rememberPageLinks('cars:recent', 1, { next: '/api/cars?sort=recent&page=2&pageSize=8' });

    // 2.Act / 3.Assert
    expect(resolvePageLink('cars:other', 2)).toBeNull();
    expect(resolvePageLink('cars:recent', 4)).toBeNull();
  });

  it('testTotalPagesFromLinksPrefersLastRelOverTotalCount', () => {
    // 1.Arrange / 2.Act
    const totalPages = totalPagesFromLinks(
      { last: '/api/cars?page=4&pageSize=8', total: 100 },
      8,
    );

    // 3.Assert
    expect(totalPages).toBe(4);
  });

  it('testTotalPagesFromLinksFallsBackToTotalCount', () => {
    // 1.Arrange / 2.Act
    const totalPages = totalPagesFromLinks({ total: 17 }, 8);

    // 3.Assert
    expect(totalPages).toBe(3);
  });

  it.each([
    [{ first: '/api/cars?page=1&pageSize=6' }, 8, 6],
    [{ next: '/api/cars?page=2&pageSize=12' }, 8, 12],
    [{ total: 10 }, 8, 8],
  ])('testPageSizeFromLinksReturnsServerSizeOrFallback', (page, fallback, expected) => {
    // 1.Arrange / 2.Act
    const size = pageSizeFromLinks(page, fallback);

    // 3.Assert
    expect(size).toBe(expected);
  });
});
