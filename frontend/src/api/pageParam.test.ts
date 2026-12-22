import { describe, expect, it } from 'vitest';

import type { ApiResponse } from './client';
import { fetchPageKnowingTotal, pagelessUrl, pagingFromLinks, totalPagesOf } from './pageParam';

function response(status: number, data: string[] | undefined, total?: number): ApiResponse<string[] | undefined> {
  return { data, status, page: total == null ? {} : { total }, location: null, headers: new Headers() };
}

describe('pageParam', () => {
  it('testTotalPagesRoundsUp', () => {
    // 1.Arrange
    const total = 17;

    // 2.Act
    const pages = totalPagesOf(total, 8);

    // 3.Assert
    expect(pages).toBe(3);
  });

  it('testTotalPagesIsOneWhenEmpty', () => {
    // 1.Arrange
    const total = 0;

    // 2.Act
    const pages = totalPagesOf(total, 8);

    // 3.Assert
    expect(pages).toBe(1);
  });

  it('testPagingComesFromTheLastLink', () => {
    // 1.Arrange
    const last = 'http://localhost/api/cars?owner=http%3A%2F%2Flocalhost%2Fapi%2Fusers%2F5&page=4&pageSize=6';

    // 2.Act
    const paging = pagingFromLinks({ last, total: 20 });

    // 3.Assert
    expect(paging).toEqual({ totalPages: 4, pageSize: 6 });
  });

  it('testPagingWithoutLinksIsOnePage', () => {
    // 1.Arrange — a 204 with no links

    // 2.Act
    const paging = pagingFromLinks({});

    // 3.Assert
    expect(paging).toEqual({ totalPages: 1, pageSize: undefined });
  });

  it('testPagelessUrlKeepsTheOtherParams', () => {
    // 1.Arrange
    const params = new URLSearchParams('reviewsView=list&reviewPage=3&src=search');

    // 2.Act
    const url = pagelessUrl('/cars/4', params, 'reviewPage');

    // 3.Assert
    expect(url).toBe('/cars/4?reviewsView=list&src=search');
  });

  it('testPastTheLastPageAsksPageOneForTheTotal', async () => {
    // 1.Arrange
    const asked: number[] = [];
    const fetchPage = async (p: number) => {
      asked.push(p);
      return p === 1 ? response(200, ['a', 'b'], 22) : response(204, undefined);
    };

    // 2.Act
    const result = await fetchPageKnowingTotal(fetchPage, 100);

    // 3.Assert
    expect({ asked, result }).toEqual({ asked: [100, 1], result: { items: [], page: { total: 22 } } });
  });

  it('testPageInRangeIsFetchedOnce', async () => {
    // 1.Arrange
    const asked: number[] = [];
    const fetchPage = async (p: number) => {
      asked.push(p);
      return response(200, ['c'], 22);
    };

    // 2.Act
    const result = await fetchPageKnowingTotal(fetchPage, 3);

    // 3.Assert
    expect({ asked, result }).toEqual({ asked: [3], result: { items: ['c'], page: { total: 22 } } });
  });
});
