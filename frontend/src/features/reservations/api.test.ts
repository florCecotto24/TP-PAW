import { beforeEach, describe, expect, it, vi } from 'vitest';

import { getCollectionPath } from '../../api/apiDiscovery';
import { getLinkCollectionPage } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { lastUnseenReceived, listReservations, postReview } from './api';
import type { MessageDto } from './types';

type LinkPageCall = {
  path: string;
  opts: {
    collectionAccept?: string;
    itemAccept?: string;
    query?: Record<string, unknown>;
  };
};

type PostCall = {
  path: string;
  body: unknown;
  opts: { accept?: string; contentType?: string };
};

const linkPageCalls: LinkPageCall[] = [];
const followCalls: { path: string; opts: { accept?: string; query?: Record<string, unknown> } }[] = [];
const collectionPathCalls: string[] = [];
const postCalls: PostCall[] = [];

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    post: vi.fn(),
    get: vi.fn(),
    follow: vi.fn(),
  },
}));

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return {
    ...actual,
    getLinkCollectionPage: vi.fn(),
  };
});

vi.mock('../../api/apiDiscovery', () => ({
  getCollectionPath: vi.fn((name: string) => {
    collectionPathCalls.push(name);
    return `/${name}`;
  }),
}));

describe('reservations api hypermedia', () => {
  beforeEach(() => {
    linkPageCalls.length = 0;
    followCalls.length = 0;
    vi.mocked(sessionClient.follow).mockReset();
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      followCalls.push({ path: String(path), opts: (opts ?? {}) as (typeof followCalls)[number]['opts'] });
      return {
        data: undefined,
        status: 204,
        page: { total: 0 },
        location: null,
        headers: new Headers(),
      };
    });
    collectionPathCalls.length = 0;
    postCalls.length = 0;
    vi.mocked(sessionClient.post).mockReset();
    vi.mocked(getLinkCollectionPage).mockReset();
    vi.mocked(getCollectionPath).mockClear();
    vi.mocked(getLinkCollectionPage).mockImplementation(async (_client, path, opts) => {
      linkPageCalls.push({ path: String(path), opts: opts ?? {} });
      return {
        data: [],
        status: 200,
        page: { total: 0 },
        location: null,
        headers: new Headers(),
      };
    });
    vi.mocked(sessionClient.post).mockImplementation(async (path, body, opts) => {
      postCalls.push({ path: String(path), body, opts: opts ?? {} });
      return {
        data: { rating: 5, comment: 'ok', links: { self: '/reviews/1' } },
        status: 201,
        page: {},
        location: '/reviews/1',
        headers: new Headers(),
      };
    });
  });

  it('testListReservationsRejectsBlankLink', async () => {
    // 1.Arrange / 2.Act / 3.Assert — the thrown error is the observable contract
    await expect(listReservations({ page: 1 }, '   ')).rejects.toThrow(
      'reservations.list.missingLink',
    );
  });

  it('testListReservationsUsesProvidedUserLinkNotGlobalCollection', async () => {
    // 1.Arrange
    const userLink = '/users/5/reservations';
    // 2.Act
    await listReservations(
      {
        riderId: 5,
        carId: 7,
        status: ['accepted'],
        page: 1,
        pageSize: 10,
      },
      userLink,
    );
    // 3.Assert — follow user link, never invent global /reservations
    expect(collectionPathCalls).toEqual([]);
    expect(followCalls).toHaveLength(1);
    expect(followCalls[0].path).toBe(userLink);
    expect(followCalls[0].opts.query).toMatchObject({
      carId: 7,
      status: ['accepted'],
      page: 1,
      pageSize: 10,
    });
    expect(followCalls[0].opts.query?.riderId).toBeUndefined();
    expect(followCalls[0].opts.query?.ownerId).toBeUndefined();
  });

  it('testListReservationsRequestsSummariesInOneCall', async () => {
    // 1.Arrange
    const userLink = '/users/5/reservations';
    // 2.Act
    await listReservations({ page: 1 }, userLink);
    // 3.Assert — the collection already carries content: no per-item follow
    expect(followCalls).toHaveLength(1);
    expect(followCalls[0].opts.accept).toBe(MediaTypes.reservationSummary);
    expect(linkPageCalls).toEqual([]);
  });

  it('testListReservationsReturnsEmptyListOnNoContent', async () => {
    // 1.Arrange
    const userLink = '/users/5/reservations';
    // 2.Act
    const res = await listReservations({ page: 1 }, userLink);
    // 3.Assert
    expect(res.data).toEqual([]);
  });

  it('testPostReviewPostsToDiscoveredReviewsCollection', async () => {
    // 1.Arrange
    const reservationUri = '/reservations/42';
    // 2.Act
    await postReview(reservationUri, { rating: 4, comment: 'bien' });
    // 3.Assert
    expect(collectionPathCalls).toEqual(['reviews']);
    expect(postCalls).toHaveLength(1);
    expect(postCalls[0].path).toBe('/reviews');
    expect(postCalls[0].body).toBeInstanceOf(Uint8Array);
    expect(postCalls[0].opts.accept).toBe(MediaTypes.review);
    expect(postCalls[0].opts.contentType).toMatch(/^multipart\/form-data; boundary=/);
  });

  it('testLastUnseenReceivedPicksTheNewestMessageFromTheCounterparty', () => {
    // 1.Arrange
    const msg = (self: string, sender: string, seen: boolean) =>
      ({ seen, links: { self, sender } }) as unknown as MessageDto;
    const messages = [msg('/m/1', '/users/7', false), msg('/m/2', '/users/7', false), msg('/m/3', '/users/5', false)];
    // 2.Act
    const target = lastUnseenReceived(messages, '5');
    // 3.Assert
    expect(target?.links.self).toBe('/m/2');
  });

  it('testLastUnseenReceivedIsNullWhenEverythingReceivedWasSeen', () => {
    // 1.Arrange
    const msg = (self: string, sender: string, seen: boolean) =>
      ({ seen, links: { self, sender } }) as unknown as MessageDto;
    // 2.Act
    const target = lastUnseenReceived([msg('/m/1', '/users/7', true), msg('/m/2', '/users/5', false)], '5');
    // 3.Assert
    expect(target).toBeNull();
  });
});
