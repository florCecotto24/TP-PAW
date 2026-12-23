import { describe, expect, it } from 'vitest';
import { followAllPages, type ApiResponse, type RequestOptions } from './client';

describe('followAllPages', () => {
  it('testTheQueryGoesOnlyWithTheFirstPage', async () => {
    // 1.Arrange — the next link already carries the filter
    const next = '/brands/1/models?validated=false&page=2';
    const follow = async (url: string, opts?: RequestOptions) => ({
      data: [`${url} ${JSON.stringify(opts?.query ?? null)}`],
      status: 200,
      page: url === next ? {} : { next },
      location: null,
      headers: new Headers(),
    });

    // 2.Act
    const { data } = await followAllPages<string>(
      { follow: follow as <T>(url: string, opts?: RequestOptions) => Promise<ApiResponse<T>> as never },
      '/brands/1/models',
      { query: { validated: false } },
    );

    // 3.Assert
    expect(data).toEqual(['/brands/1/models {"validated":false}', `${next} null`]);
  });
});
