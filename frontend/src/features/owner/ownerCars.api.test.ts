import { describe, expect, it, vi } from 'vitest';

import { fetchOwnerCars } from './api';

const OWNER_URI = 'http://localhost/api/users/5';
const OWNER = encodeURIComponent(OWNER_URI);

/** Answers one page with the request as the server reads it: the link's parameters, then the ones added to it. */
function readByTheServer(path: string, query: Record<string, unknown>) {
  const url = new URL(path, 'http://localhost');
  return {
    owner: url.searchParams.get('owner'),
    status: [...url.searchParams.getAll('status'), ...((query.status as string[] | undefined) ?? [])],
    page: query.page,
    pageSize: query.pageSize,
  };
}

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    get: async (path: string, opts: { query: Record<string, unknown> }) =>
      ({ data: [readByTheServer(path, opts.query)], page: {}, status: 200 }),
  },
}));

describe('fetchOwnerCars', () => {
  it('testAsksForEveryStatusWhenTheFilterHasNone', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    const res = await fetchOwnerCars(link, { status: [] });

    // 3.Assert
    expect(res.data).toMatchObject([{ owner: OWNER_URI, status: ['all'] }]);
  });

  it('testLeavesThePageSizeToTheServer', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    const res = await fetchOwnerCars(link, { page: 2 });

    // 3.Assert
    expect(res.data).toMatchObject([{ page: 2, pageSize: undefined }]);
  });

  it('testTheChosenStatusesReplaceTheOneOfTheLink', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    const res = await fetchOwnerCars(link, { status: ['paused'] });

    // 3.Assert
    expect(res.data).toMatchObject([{ owner: OWNER_URI, status: ['paused'] }]);
  });
});
