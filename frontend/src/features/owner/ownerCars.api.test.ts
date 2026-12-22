import { beforeEach, describe, expect, it, vi } from 'vitest';

import { fetchOwnerCars } from './api';

const OWNER = encodeURIComponent('http://localhost/api/users/5');
const requested: { path: string; query: Record<string, unknown> }[] = [];

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    get: async (path: string, opts: { query: Record<string, unknown> }) => {
      requested.push({ path, query: opts.query });
      return { data: [], page: {}, status: 200 };
    },
  },
}));

describe('fetchOwnerCars', () => {
  beforeEach(() => {
    requested.length = 0;
  });

  it('testAsksForEveryStatusWhenTheFilterHasNone', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    await fetchOwnerCars(link, { status: [] });

    // 3.Assert
    expect(requested[0]).toMatchObject({ path: link, query: { status: undefined } });
  });

  it('testLeavesThePageSizeToTheServer', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    await fetchOwnerCars(link, { page: 2 });

    // 3.Assert
    expect(requested[0].query).toMatchObject({ page: 2 });
    expect(requested[0].query).not.toHaveProperty('pageSize');
  });

  it('testTheChosenStatusesReplaceTheOneOfTheLink', async () => {
    // 1.Arrange
    const link = `/cars?owner=${OWNER}&status=all`;

    // 2.Act
    await fetchOwnerCars(link, { status: ['paused'] });

    // 3.Assert
    expect(requested[0]).toMatchObject({ path: `/cars?owner=${OWNER}`, query: { status: ['paused'] } });
  });
});
