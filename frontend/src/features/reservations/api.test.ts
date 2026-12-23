import { isDeepStrictEqual } from 'node:util';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { getCollectionPath } from '../../api/apiDiscovery';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import {
  getUserContact,
  lastUnseenReceived,
  listMessagesLatestPage,
  listReservations,
  pollMessagesAfter,
  postReview,
} from './api';
import type { MessageDto, ReservationSummaryDto } from './types';

const SUMMARY = { links: { self: '/reservations/9' } } as unknown as ReservationSummaryDto;
const USER_LINK = '/users/5/reservations';

function ok<T>(data: T, status = 200) {
  return { data, status, page: { total: 1 }, location: null, headers: new Headers() };
}

// Answers only the literal request it is given; anything else is a loud failure.
function answersOnlyTo(path: string, accept: string, query: Record<string, unknown> | undefined, data: unknown) {
  return async (asked: unknown, opts?: { accept?: string; query?: Record<string, unknown> }) => {
    const askedQuery = opts?.query && JSON.parse(JSON.stringify(opts.query));
    if (asked === path && opts?.accept === accept && isDeepStrictEqual(askedQuery, query)) {
      return ok(data);
    }
    throw new Error(`unexpected follow of ${String(asked)}`);
  };
}

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    post: vi.fn(),
    get: vi.fn(),
    follow: vi.fn(),
  },
}));

vi.mock('../../api/apiDiscovery', () => ({
  getCollectionPath: vi.fn(),
}));

describe('reservations api hypermedia', () => {
  beforeEach(() => {
    vi.mocked(sessionClient.follow).mockReset();
    vi.mocked(sessionClient.follow).mockImplementation(async () => ok(undefined, 204));
    vi.mocked(sessionClient.post).mockReset();
    vi.mocked(getCollectionPath).mockReset();
    vi.mocked(getCollectionPath).mockImplementation((name: string) => {
      throw new Error(`unexpected collection ${name}`);
    });
  });

  it('testListReservationsRejectsBlankLink', async () => {
    // 1.Arrange / 2.Act / 3.Assert — the thrown error is the observable contract
    await expect(listReservations({ page: 1 }, '   ')).rejects.toThrow(
      'reservations.list.missingLink',
    );
  });

  it('testListReservationsFollowsTheProvidedUserLinkWithOnlyTheOtherFilters', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockImplementation(
      answersOnlyTo(USER_LINK, MediaTypes.reservationSummaryList, {
        car: '/cars/7',
        status: ['accepted'],
        page: 1,
        pageSize: 10,
      }, [SUMMARY]) as never,
    );

    // 2.Act
    const res = await listReservations(
      { car: '/cars/7', status: ['accepted'], page: 1, pageSize: 10 },
      USER_LINK,
    );

    // 3.Assert — the global /reservations collection is not discovered (the stub throws on it)
    expect(res.data).toEqual([SUMMARY]);
  });

  it('testListReservationsRequestsSummariesInOneCall', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockImplementation(
      answersOnlyTo(USER_LINK, MediaTypes.reservationSummaryList, { page: 1 }, [SUMMARY]) as never,
    );

    // 2.Act
    const res = await listReservations({ page: 1 }, USER_LINK);

    // 3.Assert — the collection already carries content: no per-item follow
    expect(res.data).toEqual([SUMMARY]);
  });

  it('testListReservationsReturnsEmptyListOnNoContent', async () => {
    // 1.Arrange / 2.Act
    const res = await listReservations({ page: 1 }, USER_LINK);

    // 3.Assert
    expect(res.data).toEqual([]);
  });

  it('testUserContactAsksTheUserUrnForTheContactRepresentation', async () => {
    // 1.Arrange
    const contact = { forename: 'Ada' };
    vi.mocked(sessionClient.follow).mockImplementation(
      answersOnlyTo('/users/7', MediaTypes.userContact, undefined, contact) as never,
    );

    // 2.Act
    const res = await getUserContact('/users/7');

    // 3.Assert
    expect(res.data).toEqual(contact);
  });

  it('testPostReviewPostsToDiscoveredReviewsCollection', async () => {
    // 1.Arrange
    const review = { rating: 4, comment: 'bien', links: { self: '/reviews/1' } };
    vi.mocked(getCollectionPath).mockImplementation((name: string) => {
      if (name !== 'reviews') throw new Error(`unexpected collection ${name}`);
      return '/reviews';
    });
    vi.mocked(sessionClient.post).mockImplementation((async (
      path: string,
      body: unknown,
      opts: { accept?: string; contentType?: string },
    ) => {
      const multipart = /^multipart\/form-data; boundary=/.test(opts.contentType ?? '');
      if (path === '/reviews' && body instanceof Uint8Array && opts.accept === MediaTypes.review && multipart) {
        return ok(review, 201);
      }
      throw new Error(`unexpected post to ${path}`);
    }) as never);

    // 2.Act
    const res = await postReview('/reservations/42', { rating: 4, comment: 'bien' });

    // 3.Assert
    expect(res.data).toEqual(review);
  });

  it('testLastUnseenReceivedPicksTheNewestMessageFromTheCounterparty', () => {
    // 1.Arrange
    const msg = (self: string, sender: string, seen: boolean) =>
      ({ seen, links: { self, sender } }) as unknown as MessageDto;
    const messages = [msg('/m/1', '/users/7', false), msg('/m/2', '/users/7', false), msg('/m/3', '/users/5', false)];
    // 2.Act
    const target = lastUnseenReceived(messages, '/users/5');
    // 3.Assert
    expect(target?.links.self).toBe('/m/2');
  });

  it('testLastUnseenReceivedIsNullWhenEverythingReceivedWasSeen', () => {
    // 1.Arrange
    const msg = (self: string, sender: string, seen: boolean) =>
      ({ seen, links: { self, sender } }) as unknown as MessageDto;
    // 2.Act
    const target = lastUnseenReceived([msg('/m/1', '/users/7', true), msg('/m/2', '/users/5', false)], '/users/5');
    // 3.Assert
    expect(target).toBeNull();
  });

  it('testLatestPageOfAShortChatIsTheFirstAnswer', async () => {
    // 1.Arrange — one page: its last link is the page just read, and following it is a loud failure
    const messages = [{ links: { self: '/m/1' } }] as unknown as MessageDto[];
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: messages,
      status: 200,
      page: { last: '/messages?page=1', total: 1 },
      location: null,
      headers: new Headers(),
    });
    vi.mocked(sessionClient.follow).mockRejectedValue(new Error('unexpected second request'));

    // 2.Act
    const res = await listMessagesLatestPage('/messages');

    // 3.Assert
    expect(res.data).toEqual(messages);
  });

  it('testLatestPageOfALongChatFollowsTheLastLink', async () => {
    // 1.Arrange
    const newest = [{ links: { self: '/m/13' } }] as unknown as MessageDto[];
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: [{ links: { self: '/m/1' } }],
      status: 200,
      page: { next: '/messages?page=2', last: '/messages?page=2', total: 13 },
      location: null,
      headers: new Headers(),
    });
    vi.mocked(sessionClient.follow).mockImplementation(
      answersOnlyTo('/messages?page=2', MediaTypes.messageList, undefined, newest) as never,
    );

    // 2.Act
    const res = await listMessagesLatestPage('/messages');

    // 3.Assert
    expect(res.data).toEqual(newest);
  });

  it('testAShortLatestPageComesWithTheOneBeforeIt', async () => {
    // 1.Arrange — 25 messages in pages of 12: the last page holds only one
    const msg = (self: string) => ({ links: { self } }) as unknown as MessageDto;
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: [msg('/m/1')],
      status: 200,
      page: { next: '/messages?page=2', last: '/messages?page=3', total: 25 },
      location: null,
      headers: new Headers(),
    });
    const pages: Record<string, { data: MessageDto[]; page: Record<string, string> }> = {
      '/messages?page=3': { data: [msg('/m/25')], page: { prev: '/messages?page=2' } },
      '/messages?page=2': { data: [msg('/m/24')], page: { prev: '/messages?page=1', next: '/messages?page=3' } },
    };
    vi.mocked(sessionClient.follow).mockImplementation((async (link: string) => ({
      ...pages[link], status: 200, location: null, headers: new Headers(),
    })) as never);

    // 2.Act
    const res = await listMessagesLatestPage('/messages');

    // 3.Assert — both pages in order, and older messages are read from before them
    expect([res.data?.map((m) => m.links.self), res.page.prev, res.page.next])
      .toEqual([['/m/24', '/m/25'], '/messages?page=1', undefined]);
  });

  it('testAShortSecondPageIsJoinedToTheFirstOneAlreadyRead', async () => {
    // 1.Arrange — 13 messages in pages of 12: the only page left to follow is the second one
    const msg = (id: number) => ({ links: { self: `/m/${id}` } }) as unknown as MessageDto;
    const firstPage = Array.from({ length: 12 }, (_, i) => msg(i + 1));
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: firstPage,
      status: 200,
      page: { next: '/messages?page=2', last: '/messages?page=2', total: 13 },
      location: null,
      headers: new Headers(),
    });
    vi.mocked(sessionClient.follow).mockImplementation(((link: string) =>
      link === '/messages?page=2'
        ? Promise.resolve({
            data: [msg(13)], status: 200, page: { prev: '/messages?page=1' }, location: null, headers: new Headers(),
          })
        : Promise.reject(new Error(`Unexpected request to ${link}`))) as never);

    // 2.Act
    const res = await listMessagesLatestPage('/messages');

    // 3.Assert — the whole chat, with nothing older to ask for
    expect([res.data, res.page.prev]).toEqual([[...firstPage, msg(13)], undefined]);
  });

  it('testLatestPageOfAnEmptyChatIsAnEmptyList', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: undefined,
      status: 204,
      page: {},
      location: null,
      headers: new Headers(),
    });

    // 2.Act
    const res = await listMessagesLatestPage('/messages');

    // 3.Assert
    expect(res.data).toEqual([]);
  });

  it('testPollMessagesAfterFollowsTheNextLinkOfAFullBatch', async () => {
    // 1.Arrange — a full batch with a next link, then the last one
    const msg = (self: string) => ({ links: { self } }) as unknown as MessageDto;
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: [msg('/m/2'), msg('/m/3')],
      status: 200,
      page: { next: '/messages?after=/m/3' },
      location: null,
      headers: new Headers(),
    });
    vi.mocked(sessionClient.follow).mockResolvedValueOnce({
      data: [msg('/m/4')],
      status: 200,
      page: {},
      location: null,
      headers: new Headers(),
    });

    // 2.Act
    const fresh = await pollMessagesAfter('/messages', '/m/1');

    // 3.Assert
    expect(fresh.map((m) => m.links.self)).toEqual(['/m/2', '/m/3', '/m/4']);
  });

  it('testPollMessagesAfterIsEmptyWithNothingNew', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.get).mockResolvedValueOnce({
      data: undefined,
      status: 204,
      page: {},
      location: null,
      headers: new Headers(),
    });

    // 2.Act
    const fresh = await pollMessagesAfter('/messages', '/m/1');

    // 3.Assert
    expect(fresh).toEqual([]);
  });
});
