import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import type { AvailabilityDto, CarDto } from './types';
import {
  availabilityIdentity,
  fetchAvailability,
  fetchOfferedStretchesInRange,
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
  },
} as unknown as CarDto;

const projection: AvailabilityDto = {
  startDate: '2026-08-01',
  endDate: '2026-08-10',
  dayPrice: 100,
  startPointStreet: 'Calle, Palermo',
  checkInTime: '10:00',
  checkOutTime: '20:00',
  kind: 'offered',
  links: { availability: '/cars/7/availabilities/3', car: '/cars/7', neighborhood: '/neighborhoods/1' },
};

const persisted: AvailabilityDto = {
  ...projection,
  startDate: '2026-07-20',
  endDate: '2026-08-31',
  startPointStreet: 'Calle',
  startPointNumber: '1234',
  links: {
    self: '/cars/7/availabilities/3',
    car: '/cars/7',
    neighborhood: '/neighborhoods/1',
  },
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

  it('testAvailabilityIdentityUsesRangeWhenSelfMissing', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityIdentity(projection)).toBe('offered:2026-08-01:2026-08-10');
    expect(availabilityIdentity(persisted)).toBe('/cars/7/availabilities/3');
  });

  it('testWithdrawStretchDeletesOnlyItsDaysThroughTheCollection', async () => {
    // 1.Arrange / 2.Act
    await withdrawStretch(car, projection);
    // 3.Assert — the stretch's own range, never the whole period it comes from
    expect(httpOps).toEqual([
      {
        op: 'del',
        path: '/cars/7/availabilities',
        opts: {
          accept: MediaTypes.availability,
          query: { from: '2026-08-01', until: '2026-08-10' },
        },
      },
    ]);
  });

  it('testFetchAvailabilityFollowsTheStretchLinkToTheStoredPeriod', async () => {
    // 1.Arrange / 2.Act
    const result = await fetchAvailability(projection.links.availability as string);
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

  it('testUpdateOfAStretchWithoutSelfIsRefused', () => {
    // 1.Arrange
    const body = {
      startDate: '2026-08-01',
      endDate: '2026-08-10',
      dayPrice: 100,
      startPointStreet: 'Calle, Palermo',
      neighborhoodUri: '/neighborhoods/1',
      checkInTime: '10:00',
      checkOutTime: '20:00',
    };
    // 2.Act / 3.Assert — a month stretch is not a resource: patching it would overwrite the period
    expect(() => updateAvailability(projection, body)).toThrow('owner.availability.missingSelfLink');
    expect(httpOps).toEqual([]);
  });

  it('testOfferedStretchesInRangeAsksEveryMonthTheRangeTouches', async () => {
    // 1.Arrange
    const august = { ...projection, startDate: '2026-08-25', endDate: '2026-08-31' };
    const september = { ...projection, startDate: '2026-09-10', endDate: '2026-09-20' };
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      httpOps.push({ op: 'follow', path: String(path), opts });
      const month = (opts as { query: { month: string } }).query.month;
      return {
        data: month === '2026-08' ? [projection, august] : [september],
        status: 200, page: {}, location: null, headers: new Headers(),
      };
    });
    // 2.Act
    const covered = await fetchOfferedStretchesInRange(car, '2026-08-20', '2026-09-05');
    // 3.Assert — one request per month; only the stretches that share days with the range
    expect(httpOps.map((o) => (o.opts as { query: { month: string } }).query.month)).toEqual(['2026-08', '2026-09']);
    expect(covered).toEqual([august]);
  });
});
