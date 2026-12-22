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

type HttpOp =
  | { op: 'del'; path: string; opts: unknown }
  | { op: 'patch'; path: string; body: unknown; opts: unknown }
  | { op: 'request'; path: string; opts: unknown }
  | { op: 'follow'; path: string; opts: unknown };

const httpOps: HttpOp[] = [];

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
    httpOps.length = 0;
    vi.mocked(sessionClient.del).mockReset();
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.request).mockReset();
    vi.mocked(sessionClient.del).mockImplementation(async (path, opts) => {
      httpOps.push({ op: 'del', path: String(path), opts });
      return { data: undefined, status: 204, page: {}, location: null, headers: new Headers() };
    });
    vi.mocked(sessionClient.patch).mockImplementation(async (path, body, opts) => {
      httpOps.push({ op: 'patch', path: String(path), body, opts });
      return { data: persisted, status: 200, page: {}, location: null, headers: new Headers() };
    });
    vi.mocked(sessionClient.request).mockImplementation(async (path, opts) => {
      httpOps.push({ op: 'request', path: String(path), opts });
      return { data: persisted, status: 201, page: {}, location: null, headers: new Headers() };
    });
    vi.mocked(sessionClient.follow).mockReset();
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      httpOps.push({ op: 'follow', path: String(path), opts });
      return { data: persisted, status: 200, page: {}, location: null, headers: new Headers() };
    });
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
    // 1.Arrange / 2.Act
    await withdrawStretch(car, stretch);
    // 3.Assert — the stretch's own range, never the whole period it comes from
    expect(httpOps).toEqual([
      {
        op: 'request',
        path: '/cars/7/availabilities',
        opts: {
          method: 'POST',
          accept: MediaTypes.availabilityPrivate,
          contentType: MediaTypes.availability,
          body: { kind: 'withdrawn', startDate: '2026-08-01', endDate: '2026-08-10' },
        },
      },
    ]);
  });

  it('testFetchAvailabilityFollowsTheStretchLinkToTheStoredPeriod', async () => {
    // 1.Arrange / 2.Act
    const result = await fetchAvailability(stretch.links.availability as string);
    // 3.Assert — the owner's copy of the stored period, with its street number and full dates
    expect(result.data).toEqual(persisted);
    expect(httpOps).toEqual([
      { op: 'follow', path: '/cars/7/availabilities/3', opts: { accept: MediaTypes.availabilityPrivate } },
    ]);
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
    // 2.Act
    const result = await updateAvailability(persisted, body);
    // 3.Assert — one PATCH: the server applies the edit in a single transaction
    expect(result.data).toEqual(persisted);
    expect(httpOps).toEqual([
      {
        op: 'patch',
        path: '/cars/7/availabilities/3',
        body,
        opts: {
          accept: MediaTypes.availabilityPrivate,
          contentType: MediaTypes.availability,
        },
      },
    ]);
  });

  it('testTheOfferedStretchesOfEveryMonthAreOneGet', async () => {
    // 1.Arrange
    const stretch = { from: '2026-08-01', to: '2026-08-20' } as OfferedStretchDto;
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      httpOps.push({ op: 'follow', path, opts });
      return { data: [stretch], status: 200, page: {}, location: null, headers: new Headers() };
    });
    // 2.Act
    const offered = await fetchOfferedStretches(car);
    // 3.Assert
    expect(offered).toEqual([stretch]);
    expect(httpOps).toEqual([
      {
        op: 'follow',
        path: '/cars/7/bookable-segments',
        opts: { accept: MediaTypes.bookableSegmentList, query: { offered: true } },
      },
    ]);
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
