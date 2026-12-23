import { isDeepStrictEqual } from 'node:util';

import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MediaTypes } from '../../api/mediaTypes';
import { queryClient } from '../../queryClient';
import { sessionClient } from '../../session/sessionStore';
import type { AvailabilityDto, CarDto, OfferedStretchDto } from './types';
import {
  fetchAvailability,
  fetchOfferedStretches,
  stretchesInRange,
  stretchIdentity,
  updateAvailability,
  withdrawStretch,
} from './api';

function answer<T>(data: T, status: number) {
  return { data, status, page: {}, location: null, headers: new Headers() };
}

/** Answers `data` to the request the API documents and rejects any other. */
function only<T>(expected: unknown[], data: T, status = 200) {
  return async (...request: unknown[]) => {
    if (!isDeepStrictEqual(request, expected)) throw new Error(`unexpected request ${JSON.stringify(request)}`);
    return answer(data, status);
  };
}

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    del: vi.fn(),
    patch: vi.fn(),
    request: vi.fn(),
    follow: vi.fn(),
    get: vi.fn(),
    post: vi.fn(),
  },
}));

const car = {
  links: {
    self: '/cars/7',
    availabilities: '/cars/7/availabilities',
    'bookable-segments': '/cars/7/bookable-segments',
  },
} as unknown as CarDto;

const stretch: OfferedStretchDto = {
  from: '2026-08-01',
  to: '2026-08-10',
  dayPrice: 100,
  location: 'Calle, Palermo',
  checkInTime: '10:00',
  checkOutTime: '20:00',
  links: { availability: '/cars/7/availabilities/3', car: '/cars/7', neighborhood: '/neighborhoods/1' },
};

const persisted: AvailabilityDto = {
  startDate: '2026-07-20',
  endDate: '2026-08-31',
  dayPrice: 100,
  startPointStreet: 'Calle',
  startPointNumber: '1234',
  checkInTime: '10:00',
  checkOutTime: '20:00',
  kind: 'offered',
  links: { self: '/cars/7/availabilities/3', car: '/cars/7', neighborhood: '/neighborhoods/1' },
};

describe('owner availability hypermedia', () => {
  beforeEach(() => {
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.request).mockReset();
    vi.mocked(sessionClient.request).mockImplementation(async () => answer(persisted, 201) as never);
    vi.mocked(sessionClient.follow).mockReset();
  });

  it('testAStretchIsIdentifiedByItsDays', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(stretchIdentity(stretch)).toBe('2026-08-01:2026-08-10');
  });

  it('testAnOwnerWriteMakesTheCachedPublicViewsStale', async () => {
    // 1.Arrange
    queryClient.setQueryData(['browse', 'car', '/cars/7'], { description: 'Before' });
    // 2.Act
    await withdrawStretch(car, stretch);
    // 3.Assert
    expect(queryClient.getQueryState(['browse', 'car', '/cars/7'])?.isInvalidated).toBe(true);
  });

  it('testWithdrawStretchCreatesAWithdrawalOfOnlyItsDays', async () => {
    // 1.Arrange — the stretch's own range, never the whole period it comes from
    vi.mocked(sessionClient.request).mockImplementation(only(['/cars/7/availabilities', {
      method: 'POST',
      accept: MediaTypes.availabilityPrivate,
      contentType: MediaTypes.availability,
      body: { kind: 'withdrawn', startDate: '2026-08-01', endDate: '2026-08-10' },
    }], persisted, 201) as never);

    // 2.Act
    const result = await withdrawStretch(car, stretch);

    // 3.Assert
    expect(result.status).toBe(201);
  });

  it('testFetchAvailabilityFollowsTheStretchLinkToTheStoredPeriod', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockImplementation(
      only(['/cars/7/availabilities/3', { accept: MediaTypes.availabilityPrivate }], persisted) as never,
    );

    // 2.Act
    const result = await fetchAvailability(stretch.links.availability as string);

    // 3.Assert — the owner's copy of the stored period, with its street number and full dates
    expect(result.data).toEqual(persisted);
  });

  it('testUpdatePatchesThePeriodSelf', async () => {
    // 1.Arrange
    const body = {
      startDate: '2026-07-20',
      endDate: '2026-08-31',
      dayPrice: 110,
      startPointStreet: 'Calle',
      startPointNumber: '1234',
      neighborhoodUri: '/neighborhoods/1',
      checkInTime: '10:00',
      checkOutTime: '20:00',
    };
    vi.mocked(sessionClient.patch).mockImplementation(only(['/cars/7/availabilities/3', body, {
      accept: MediaTypes.availabilityPrivate,
      contentType: MediaTypes.availability,
    }], persisted) as never);

    // 2.Act
    const result = await updateAvailability(persisted, body);

    // 3.Assert
    expect(result.data).toEqual(persisted);
  });

  it('testTheOfferedStretchesOfEveryMonthComeInOneAnswer', async () => {
    // 1.Arrange
    const offeredStretch = { from: '2026-08-01', to: '2026-08-20' } as OfferedStretchDto;
    vi.mocked(sessionClient.follow).mockImplementation(only(
      ['/cars/7/bookable-segments', { accept: MediaTypes.bookableSegmentList, query: { offered: true } }],
      [offeredStretch],
    ) as never);

    // 2.Act
    const offered = await fetchOfferedStretches(car);

    // 3.Assert
    expect(offered).toEqual([offeredStretch]);
  });

  it('testACarThatOffersNoDayGivesAnEmptyList', async () => {
    // 1.Arrange — a 204 has no body
    vi.mocked(sessionClient.follow).mockResolvedValue(
      { data: undefined, status: 204, page: {}, location: null, headers: new Headers() },
    );
    // 2.Act
    const offered = await fetchOfferedStretches(car);
    // 3.Assert
    expect(offered).toEqual([]);
  });

  it.each([
    ['ends on the first day', '2026-07-20', '2026-08-01', true],
    ['starts on the last day', '2026-08-31', '2026-09-10', true],
    ['goes past both ends', '2026-07-01', '2026-09-30', true],
    ['ends the day before', '2026-07-01', '2026-07-31', false],
    ['starts the day after', '2026-09-01', '2026-09-30', false],
  ])('testAStretchIsInTheRangeWhenItSharesADay_%s', (_case, from, to, inside) => {
    // 1.Arrange
    const stretch = { from, to } as OfferedStretchDto;
    // 2.Act / 3.Assert
    expect(stretchesInRange([stretch], '2026-08-01', '2026-08-31')).toEqual(inside ? [stretch] : []);
  });
});
